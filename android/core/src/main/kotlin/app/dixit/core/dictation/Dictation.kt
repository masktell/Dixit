package app.dixit.core.dictation

import app.dixit.core.card.TextPrep
import app.dixit.core.speech.Hesitations
import app.dixit.core.speech.Sound
import app.dixit.core.speech.Sound.MIN_VOICE_BYTES
import app.dixit.core.speech.Sound.VOICE_LEVEL
import app.dixit.core.speech.Sound.level
import app.dixit.core.speech.SpeechConfig
import app.dixit.core.speech.SpeechEvent
import app.dixit.core.speech.SpeechModel
import app.dixit.core.speech.SpeechProblem
import app.dixit.core.speech.SpeechSession
import app.dixit.core.speech.Transcriber
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream

sealed interface DictationProblem {
    data class Speech(val problem: SpeechProblem) : DictationProblem
    data object MicrophoneBusy : DictationProblem
}

/**
 * [heard] : texte de la dictée en cours. [level] : force de la voix, de 0 à 1.
 * [unheardText] : texte provisoire resté sans version définitive.
 */
data class DictationState(
    val listening: Boolean = false,
    val finishing: Boolean = false,
    val heard: String = "",
    val level: Float = 0f,
    val tooShort: Boolean = false,
    val problem: DictationProblem? = null,
    val unheardText: String? = null,
)

/**
 * Du doigt posé au texte définitif. [onText] reçoit du texte prêt à taper, dans l'ordre des dictées.
 * À utiliser depuis une seule tâche : celle de [scope].
 */
class Dictation(
    private val mic: Microphone,
    private val transcriber: Transcriber,
    private val scope: CoroutineScope,
    private val config: () -> SpeechConfig,
    private val onText: (String) -> Unit,
) {
    /** [config] : réglages au moment de l'appui, gardés jusqu'à la fin de la dictée. */
    private class Take(val config: SpeechConfig) {
        val sound = Channel<ByteArray>(Channel.UNLIMITED)
        var cancelled = false
        var recorder: Job? = null
        var threshold: Job? = null
        var accepted = false     // tenue assez longtemps pour être transcrite
        var voicedBytes = 0      // depuis le dernier texte définitif
        var requests = 0         // textes définitifs demandés et pas encore reçus
        var cutText = ""         // dernier texte, si ElevenLabs l'a figé sans demande
        var written = ""
        var partial = ""         // texte provisoire pas encore écrit
        var early = ""           // phrases écrites avant le texte définitif qui les contient
        var repeated = false     // [partial] reçu au moins deux fois de suite
        var aged = false         // [partial] inchangé depuis [STABLE_MS]
        var ageing: Job? = null
    }

    private sealed interface Signal {
        data class Event(val event: SpeechEvent) : Signal
        data object SoundSent : Signal
        data object Closed : Signal
    }

    private val _state = MutableStateFlow(DictationState())
    val state: StateFlow<DictationState> = _state.asStateFlow()

    private val takes = Channel<Take>(Channel.UNLIMITED)
    private val unfinished = mutableSetOf<Take>()
    private var recording: Take? = null
    private var hint: Job? = null
    private var transcribing: Job? = null

    init {
        scope.launch {
            for (take in takes) {
                if (take.cancelled) continue
                val job = scope.launch { transcribe(take) }
                transcribing = job
                job.join()
                unfinished -= take
                refresh()
            }
        }
    }

    fun press() {
        if (recording != null || _state.value.problem != null) return
        val take = Take(config())
        recording = take
        hint?.cancel()
        _state.update { it.copy(heard = "", level = 0f, tooShort = false) }
        take.recorder = scope.launch { record(take) }
        take.threshold = scope.launch {
            delay(MIN_HOLD_MS)
            take.accepted = true
            unfinished += take
            takes.trySend(take)
        }
        refresh()
    }

    fun release() {
        val take = recording ?: return
        stopRecording(take)
        if (!take.accepted) {
            _state.update { it.copy(tooShort = true) }
            hint = scope.launch {
                delay(HINT_MS)
                _state.update { it.copy(tooShort = false) }
            }
        }
    }

    /** Abandonne toutes les dictées en cours : plus rien n'en sera écrit. */
    fun cancel() {
        recording?.let { it.cancelled = true; stopRecording(it) }
        unfinished.forEach { it.cancelled = true }
        unfinished.clear()
        transcribing?.cancel()
        refresh()
    }

    fun dismissProblem() = _state.update { it.copy(problem = null, unheardText = null) }

    private fun stopRecording(take: Take) {
        take.threshold?.cancel()
        take.recorder?.cancel()
        take.sound.close()
        if (recording === take) recording = null
        refresh()
    }

    private fun refresh() = _state.update {
        it.copy(
            listening = recording != null,
            finishing = unfinished.any { take -> take !== recording },
            level = if (recording == null) 0f else it.level,
        )
    }

    private suspend fun record(take: Take) {
        try {
            mic.open().collect { block ->
                take.sound.trySend(block)
                val level = level(block)
                if (level >= VOICE_LEVEL) take.voicedBytes += block.size
                if (recording === take) _state.update { it.copy(level = level) }
            }
        } catch (_: MicrophoneBusyException) {
            if (recording !== take) return
            fail(DictationProblem.MicrophoneBusy, "")
            stopRecording(take)
        }
    }

    private fun fail(problem: DictationProblem, unheard: String) = _state.update {
        val text = listOfNotNull(it.unheardText, unheard.trim().ifEmpty { null }).joinToString(" ")
        it.copy(problem = problem, unheardText = text.ifEmpty { null })
    }

    private suspend fun transcribe(take: Take) = coroutineScope {
        val config = take.config
        val local = config.model == SpeechModel.LOCAL
        val finishMs = if (local) LOCAL_MS else if (config.model.live) FINISH_MS else RECORDING_MS
        val session = transcriber.open(config)
        val signals = Channel<Signal>(Channel.UNLIMITED)
        val reader = launch {
            session.events.collect { signals.send(Signal.Event(it)) }
            signals.send(Signal.Closed)
        }
        var sender: Job? = null
        try {
            val problem = follow(take, signals, finishMs, if (local) 0 else SETTLE_MS) {
                sender = launch {
                    if (local) sendPieces(take, session) else sendSound(take, session, config.model.live)
                    signals.send(Signal.SoundSent)
                }
            }
            if (problem != null) {
                stopRecording(take)
                fail(DictationProblem.Speech(if (local) SpeechProblem.LOCAL_FAILED else problem), readable(take, take.partial))
            }
        } finally {
            take.ageing?.cancel()
            sender?.cancel()
            reader.cancel()
            session.close()
        }
    }

    /**
     * Suit une session jusqu'à sa fin. Renvoie ce qui l'a interrompue, ou null.
     * [finishMs] : attente de chaque réponse après la fin du son. [settleMs] : attente d'un autre texte après la dernière.
     */
    private suspend fun follow(take: Take, signals: Channel<Signal>, finishMs: Long, settleMs: Long, onReady: () -> Unit): SpeechProblem? {
        var ready = false
        var soundSent = false
        var settling = false  // un texte définitif est arrivé après la fin du son
        while (true) {
            val limit = when {
                !ready -> CONNECT_MS
                settling -> settleMs
                soundSent -> finishMs
                else -> Long.MAX_VALUE
            }
            val signal = withTimeoutOrNull(limit) { signals.receive() }
            if (signal == null || signal == Signal.Closed) {
                val complete = when {
                    settling -> true
                    !soundSent || take.partial.isNotBlank() -> false
                    // Sans aucun texte, un silence est normal ; une voix restée sans réponse ne l'est pas.
                    else -> take.written.isNotEmpty() || take.voicedBytes < MIN_VOICE_BYTES
                }
                return if (complete) null else SpeechProblem.NOT_RESPONDING
            }
            if (signal == Signal.SoundSent) {
                soundSent = true
                continue
            }
            when (val event = (signal as Signal.Event).event) {
                SpeechEvent.Ready -> if (!ready) { ready = true; onReady() }
                is SpeechEvent.Partial -> {
                    // Après la dernière réponse, un texte provisoire en retard n'annonce rien.
                    if (!settling) hear(take, unwritten(take, event.text))
                    showHeard(take)
                }
                is SpeechEvent.Final -> {
                    val text = unwritten(take, event.text)
                    take.ageing?.cancel()
                    take.partial = ""
                    take.early = ""
                    take.voicedBytes = 0
                    if (take.requests > 0) { take.requests--; take.cutText = "" } else take.cutText = event.text
                    settling = soundSent && take.requests == 0
                    write(take, text)
                    showHeard(take)
                }
                SpeechEvent.NothingLeft -> {
                    if (take.requests > 0) take.requests--
                    if (soundSent && take.requests == 0) {
                        val lost = readable(take, take.partial).isNotBlank() && take.voicedBytes >= MIN_VOICE_BYTES
                        return if (lost) SpeechProblem.NOT_RESPONDING else null
                    }
                }
                is SpeechEvent.Failed -> return if (settling) null else event.problem
            }
        }
    }

    /** Texte à montrer ou à écrire. Ailleurs, le texte reste brut : son alignement en dépend. */
    private fun readable(take: Take, text: String) = if (take.config.clean) Hesitations.remove(text) else text

    private fun write(take: Take, text: String) {
        if (take.cancelled) return
        TextPrep.prepare(readable(take, text))?.let { take.written += it; onText(it) }
    }

    private fun unwritten(take: Take, text: String) = afterWritten(take.early, withoutRepeat(take.cutText, text))

    private fun hear(take: Take, text: String) {
        val previous = take.partial
        take.partial = text
        take.repeated = text == previous
        if (!take.repeated) {
            take.aged = false
            take.ageing?.cancel()
            take.ageing = scope.launch {
                delay(STABLE_MS)
                take.aged = true
                writeStable(take, "")
                showHeard(take)
            }
        }
        writeStable(take, previous)
    }

    /**
     * Écrit les phrases qui ne changeront plus : celles que d'autres mots suivent, identiques dans
     * [previous], et la dernière si elle est restée la même assez longtemps.
     */
    private fun writeStable(take: Take, previous: String) {
        val text = take.partial
        val stable = if (take.aged && take.repeated && sentenceEnd.containsMatchIn(text)) text
        else followedSentence.findAll(text).map { text.substring(0, it.range.last + 1) }
            .lastOrNull { previous.startsWith("$it ") } ?: return
        take.partial = text.removePrefix(stable).trim()
        take.early = "${take.early} $stable".trim()
        take.repeated = false
        write(take, stable)
    }

    private fun showHeard(take: Take) {
        if (recording === take) _state.update { it.copy(heard = take.written + readable(take, take.partial)) }
    }

    /**
     * Envoie le son par morceaux de 0,1 à 1 seconde. Le texte définitif est demandé à la fin et,
     * dans une longue dictée [live], après une phrase finie suivie d'un silence : ElevenLabs
     * coupe de lui-même vers 36 secondes, parfois en pleine phrase.
     */
    private suspend fun sendSound(take: Take, session: SpeechSession, live: Boolean) {
        val buffer = ByteArrayOutputStream()
        var sinceRequest = 0
        var silence = 0
        fun add(block: ByteArray) {
            buffer.write(block)
            sinceRequest += block.size
            silence = if (level(block) < VOICE_LEVEL) silence + block.size else 0
        }
        for (block in take.sound) {
            add(block)
            while (buffer.size() < MAX_CHUNK) add(take.sound.tryReceive().getOrNull() ?: break)
            if (buffer.size() >= MIN_CHUNK) {
                val commit = live && sinceRequest >= LONG_BYTES && silence >= PAUSE_BYTES && atSentenceEnd(take)
                if (commit) { take.requests++; sinceRequest = 0 }
                session.send(buffer.toByteArray(), commit)
                buffer.reset()
            }
        }
        take.requests++
        session.send(buffer.toByteArray(), commit = true)
    }

    /**
     * Envoie le son au modèle du téléphone, en morceaux de moins de trente secondes coupés dans un silence.
     * Plus un morceau est long, plus un court silence suffit.
     */
    private suspend fun sendPieces(take: Take, session: SpeechSession) {
        var length = 0
        var silence = 0
        for (block in take.sound) {
            length += block.size
            silence = if (level(block) < VOICE_LEVEL) silence + block.size else 0
            val commit = length >= PIECE_BYTES - block.size || pauses.any { (from, pause) -> length >= from && silence >= pause }
            if (commit) { take.requests++; length = 0; silence = 0 }
            session.send(block, commit)
        }
        take.requests++
        session.send(ByteArray(0), commit = true)
    }

    private fun atSentenceEnd(take: Take) =
        if (take.partial.isBlank()) take.early.isNotEmpty() else sentenceEnd.containsMatchIn(take.partial)

    private fun words(text: String) = text.trim().split(blanks).filter { it.isNotEmpty() }
    private fun bare(word: String) = word.lowercase().filter { it.isLetterOrDigit() }

    /**
     * Suite de [text] après [written], dont les mots ont pu être légèrement corrigés depuis :
     * coupe là où le début de [text] ressemble le plus à [written].
     */
    private fun afterWritten(written: String, text: String): String {
        val before = words(written).map(::bare)
        val after = words(text)
        var distances = IntArray(after.size + 1) { it }
        for ((i, word) in before.withIndex()) {
            val next = IntArray(after.size + 1)
            next[0] = i + 1
            for (j in after.indices) next[j + 1] = minOf(
                distances[j] + if (word == bare(after[j])) 0 else 1, distances[j + 1] + 1, next[j] + 1,
            )
            distances = next
        }
        val cut = distances.indices.reversed().minBy { distances[it] }
        return after.drop(cut).joinToString(" ")
    }

    /** [text] sans ses premiers mots s'ils répètent la fin de [previous], deux mots au moins. */
    private fun withoutRepeat(previous: String, text: String): String {
        val before = words(previous).map(::bare)
        val after = words(text)
        val repeated = (minOf(before.size, after.size) downTo 2)
            .firstOrNull { before.takeLast(it) == after.take(it).map(::bare) } ?: 0
        return after.drop(repeated).joinToString(" ")
    }

    private companion object {
        const val MIN_HOLD_MS = 300L
        const val HINT_MS = 2_000L
        const val CONNECT_MS = 10_000L
        const val FINISH_MS = 5_000L
        const val RECORDING_MS = 60_000L
        /** Chargement du modèle, puis quatre fois la durée du plus long morceau : ne sert qu'en cas de blocage. */
        const val LOCAL_MS = 180_000L
        const val SETTLE_MS = 1_500L
        const val MIN_CHUNK = 3_200
        const val MAX_CHUNK = 32_000
        const val LONG_BYTES = 640_000     // 20 secondes
        const val PAUSE_BYTES = 32_000     // 1 seconde
        const val STABLE_MS = 1_500L
        const val PIECE_BYTES = 29 * Sound.BYTES_PER_SECOND
        /**
         * Longueur du morceau à partir de laquelle un silence suffit, et ce silence, en octets.
         * Un morceau demande autant de calcul court que long : trop courts, ils prendraient du retard sur la parole.
         */
        val pauses = listOf(20 to 0.6, 24 to 0.3, 27 to 0.1).map { (from, pause) -> from * Sound.BYTES_PER_SECOND to (pause * Sound.BYTES_PER_SECOND).toInt() }
        val blanks = Regex("\\s+")
        val sentenceEnd = Regex("(?<!\\.)[.!?]\\s*$")  // sauf « ... », une hésitation
        val followedSentence = Regex("(?<!\\.)[.!?](?= \\S)")
    }
}
