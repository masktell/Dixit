package app.dixit

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import app.dixit.core.card.CardSettings
import app.dixit.core.card.CardWriter
import app.dixit.core.card.LinkLostException
import app.dixit.core.card.LinkState
import app.dixit.core.card.PointerSender
import app.dixit.core.card.TextPrep
import app.dixit.core.control.RemoteControl
import app.dixit.core.dictation.Dictation
import app.dixit.core.screen.ScreenState
import app.dixit.core.screen.screenState
import app.dixit.core.snippet.Snippet
import app.dixit.core.speech.LocalEngineException
import app.dixit.core.speech.LocalTranscriber
import app.dixit.core.speech.SpeechConfig
import app.dixit.core.speech.SpeechModel
import app.dixit.core.speech.SpeechProblem
import app.dixit.core.speech.SpeechSession
import app.dixit.core.speech.Transcriber
import app.dixit.whisper.WhisperEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileNotFoundException
import java.security.SecureRandom
import java.time.LocalDate

/** Relie le micro, la transcription, la carte et les réglages. Vit aussi longtemps que l'application. */
class DixitController(context: Context) {
    private val scope: CoroutineScope = MainScope()
    private val random = SecureRandom()
    private val online = ScribeTranscriber()

    val store = SettingsStore(context)
    val snippets = SnippetStore(File(context.filesDir, "raccourcis.txt"))
    val update = UpdateChecker(
        installed = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
        remembered = store.publishedVersion,
        remember = { store.publishedVersion = it },
    )
    val link = BleCardLink(context, store, scope)
    private val writer = CardWriter(link, scope) { random.nextInt(1, Int.MAX_VALUE).toLong() }

    /** Faux tant qu'un texte attend d'être tapé ou qu'une décision est attendue. */
    val writerIdle: StateFlow<Boolean> = writer.dictationIdle

    val remote = RemoteControl(writer, PointerSender(link, scope), link, scope, { store.settings.value.feel })
    val air = AirSensors(context)

    private val files = ModelFiles(context.contentResolver)
    private val activities = context.getSystemService(ActivityManager::class.java)
    private val engine = WhisperEngine(::freeMemory) { files.open(store.settings.value.localModel ?: throw FileNotFoundException()) }
    private val local = LocalTranscriber(engine, scope)
    private val transcriber = object : Transcriber {
        override fun open(config: SpeechConfig): SpeechSession = (if (config.model == SpeechModel.LOCAL) local else online).open(config)
    }
    private val dictation = Dictation(AndroidMicrophone(), transcriber, scope, ::speechConfig, ::type)

    private val _modelPresent = MutableStateFlow(true)

    /** Faux si le fichier du modèle local a été déplacé ou effacé, ou si sa carte SD a été retirée. */
    val modelPresent: StateFlow<Boolean> = _modelPresent.asStateFlow()

    private val visible = MutableStateFlow(false)

    /** Une dictée se termine encore alors que la liaison a été fermée. */
    private var late = false

    private val _cardSettings = MutableStateFlow<CardSettings?>(null)

    /** Réglages lus sur la carte, null hors connexion. */
    val cardSettings: StateFlow<CardSettings?> = _cardSettings.asStateFlow()

    val screen: StateFlow<ScreenState> = combine(
        combine(store.settings, modelPresent) { settings, present -> settings.missingSpeech(present) },
        link.state, dictation.state, writer.unwritten, combine(writer.dictationIdle, writer.stopped, ::Pair),
    ) { missing, card, speech, unwritten, (idle, stopped) ->
        screenState(missing, card, speech, unwritten, idle, stopped)
    }.stateIn(
        scope, SharingStarted.Eagerly,
        screenState(store.settings.value.missingSpeech(true), link.state.value, dictation.state.value, null, true),
    )

    /** Vrai tant que [stopWriting] a quelque chose à arrêter : un texte qui s'écrit, ou une dictée encore à transcrire. */
    val writing: StateFlow<Boolean> = combine(writer.writing, dictation.state) { typing, speech -> typing || speech.finishing }
        .stateIn(scope, SharingStarted.Eagerly, false)

    private var leaving: Job? = null
    private var updating: Job? = null

    init {
        scope.launch {
            link.state.collect { state ->
                _cardSettings.value = null
                if (state == LinkState.CONNECTED) onCard { _cardSettings.value = link.readSettings() }
            }
        }
        scope.launch { dictation.state.collect { if (!it.finishing) late = false } }
        scope.launch {
            // Le modèle occupe près d'un gigaoctet : il n'est gardé que s'il peut servir, et jamais retiré pendant une dictée.
            combine(store.settings, visible, dictation.state) { settings, seen, speech ->
                val wanted = seen && settings.mode == SpeechMode.LOCAL && settings.localModel != null
                if (speech.listening || speech.finishing) null else wanted
            }.distinctUntilChanged().collect { wanted ->
                if (wanted == true) loadModel() else if (wanted == false) engine.release()
            }
        }
    }

    private fun speechConfig() = store.settings.value.let {
        if (it.mode == SpeechMode.LOCAL) SpeechConfig("", SpeechModel.LOCAL, it.french, it.clean)
        else SpeechConfig(it.apiKey.orEmpty(), it.model, it.french, it.clean)
    }

    private fun freeMemory() = ActivityManager.MemoryInfo().also(activities::getMemoryInfo).availMem

    private fun type(text: String) = if (late) writer.hold(text) else writer.enqueue(text)

    /** Prépare le modèle sans attendre ; un échec sera dit à la prochaine dictée. */
    private fun loadModel() {
        scope.launch { try { engine.load() } catch (_: LocalEngineException) { } }
    }

    /** Vrai si la dictée est possible, vérifié à l'instant pour un modèle local. */
    private fun checkModel(): Boolean {
        val settings = store.settings.value
        _modelPresent.value = settings.mode != SpeechMode.LOCAL || settings.localModel?.let(files::present) != false
        return settings.missingSpeech(_modelPresent.value) == null
    }

    fun shown() {
        leaving?.cancel()
        checkModel()
        visible.value = true
        link.start()
        updateModels()
        scope.launch { update.check() }
    }

    /** Relève les modèles et les prix d'ElevenLabs, une fois par jour au plus. */
    private fun updateModels() {
        if (store.settings.value.mode == SpeechMode.LOCAL) return
        val key = store.settings.value.apiKey ?: return
        val today = LocalDate.now().toString()
        if (updating?.isActive == true || store.catalogChecked == today) return
        updating = scope.launch {
            online.update(store.settings.value.catalog, key, today)?.let { store.setCatalog(it, today) }
        }
    }

    /** Micro coupé aussitôt ; la liaison reste ouverte le temps d'écrire la dernière dictée. */
    fun hidden() {
        dictation.release()
        remote.leave()
        air.stop()
        visible.value = false
        leaving?.cancel()
        leaving = scope.launch {
            withTimeoutOrNull(LEAVE_MS) {
                combine(dictation.state, writer.idle) { speech, idle -> idle && !speech.finishing }.first { it }
            }
            late = dictation.state.value.finishing
            link.stop()
        }
    }

    fun press() {
        if (checkModel()) dictation.press()
    }

    fun release() = dictation.release()

    /** Doigts posés sur une commande qui laisse le curseur suivre le téléphone. */
    private var steering = 0

    fun startAir() {
        steering = 0
        air.start { if (steering > 0) remote.air(it) }
    }

    fun stopAir() = air.stop()

    fun steer(on: Boolean) {
        steering = (steering + if (on) 1 else -1).coerceAtLeast(0)
        if (on) air.freeze()
    }

    /** Une touche, pas un texte dicté : l'écran ne change pas, et elle est abandonnée si la carte est coupée. */
    fun enter() = writer.enqueueKeys("\n")

    /** Envoie un raccourci, sauf si un autre texte est en route : un double appui l'écrirait deux fois. */
    fun send(snippet: Snippet) {
        if (link.state.value == LinkState.CONNECTED && writerIdle.value && dictation.state.value.problem == null) writer.enqueue(snippet.text)
    }

    /** Arrête tout ce qui s'écrit ou allait s'écrire, d'où que vienne le texte. */
    fun stopWriting() {
        dictation.cancel()
        writer.stop()
    }

    /** Écrit le texte de l'écran orange. */
    fun write() {
        val speech = dictation.state.value
        if (speech.problem == null) return writer.rewrite()
        val text = speech.unheardText?.let(TextPrep::prepare)
        dictation.dismissProblem()
        text?.let(writer::enqueue)
    }

    /** Oublie le texte de l'écran orange. */
    fun discard() = if (dictation.state.value.problem != null) dictation.dismissProblem() else writer.discard()

    /** Vérifie la clé et la garde si elle est valable. Renvoie ce qui l'empêche d'être utilisée. */
    suspend fun saveKey(key: String): SpeechProblem? {
        val live = store.settings.value.let { if (it.model.live) it.model else it.catalog.models.first { model -> model.live } }
        val problem = online.checkKey(SpeechConfig(key, live, store.settings.value.french))
        if (problem == null || problem == SpeechProblem.NO_CREDIT) {
            store.setApiKey(key)
            updateModels()
        }
        return problem
    }

    fun setMode(mode: SpeechMode) {
        store.setMode(mode)
        checkModel()
        updateModels()
    }

    /** Utilise le modèle du fichier [uri]. Renvoie la raison d'un refus, ou null. */
    suspend fun chooseModel(uri: Uri): String? {
        val model = try {
            files.read(uri)?.also(files::keep) ?: return "Ce fichier n'est pas Whisper large v3"
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            return "Ce fichier est illisible"
        }
        replaceModel(model)
        return null
    }

    fun forgetModel() = replaceModel(null)

    private fun replaceModel(model: LocalModel?) {
        val previous = store.settings.value.localModel
        store.setLocalModel(model)
        if (previous != null && previous.uri != model?.uri) files.forget(previous)
        checkModel()
        engine.release()
        if (model != null && store.settings.value.mode == SpeechMode.LOCAL) loadModel()
    }

    fun changeCard(settings: CardSettings) {
        scope.launch { onCard { _cardSettings.value = link.writeSettings(settings) } }
    }

    fun typeTestPhrase() {
        scope.launch { onCard { link.typeTestPhrase() } }
    }

    // Une coupure se voit déjà à l'état de la liaison.
    private suspend fun onCard(action: suspend () -> Unit) {
        try { action() } catch (_: LinkLostException) { }
    }

    private companion object {
        const val LEAVE_MS = 10_000L
    }
}
