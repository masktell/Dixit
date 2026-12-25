package app.dixit

import android.content.Context
import app.dixit.core.card.CardSettings
import app.dixit.core.card.CardWriter
import app.dixit.core.card.LinkLostException
import app.dixit.core.card.LinkState
import app.dixit.core.card.TextPrep
import app.dixit.core.dictation.Dictation
import app.dixit.core.screen.ScreenState
import app.dixit.core.screen.screenState
import app.dixit.core.speech.SpeechConfig
import app.dixit.core.speech.SpeechProblem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.security.SecureRandom
import java.time.LocalDate

/** Relie le micro, la transcription, la carte et les réglages. Vit aussi longtemps que l'application. */
class DixitController(context: Context) {
    private val scope: CoroutineScope = MainScope()
    private val random = SecureRandom()
    private val transcriber = ScribeTranscriber()

    val store = SettingsStore(context)
    val update = UpdateChecker(
        installed = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
        remembered = store.publishedVersion,
        remember = { store.publishedVersion = it },
    )
    val link = BleCardLink(context, store, scope)
    private val writer = CardWriter(link, scope) { random.nextInt(1, Int.MAX_VALUE).toLong() }
    private val dictation = Dictation(AndroidMicrophone(), transcriber, scope, ::speechConfig, writer::enqueue)

    private val _cardSettings = MutableStateFlow<CardSettings?>(null)

    /** Réglages lus sur la carte, null hors connexion. */
    val cardSettings: StateFlow<CardSettings?> = _cardSettings.asStateFlow()

    val screen: StateFlow<ScreenState> = combine(
        store.settings, link.state, dictation.state, writer.unwritten, writer.idle,
    ) { settings, card, speech, unwritten, idle ->
        screenState(settings.apiKey != null, card, speech, unwritten, idle)
    }.stateIn(
        scope, SharingStarted.Eagerly,
        screenState(store.settings.value.apiKey != null, link.state.value, dictation.state.value, null, true),
    )

    private var leaving: Job? = null
    private var updating: Job? = null

    init {
        scope.launch {
            link.state.collect { state ->
                _cardSettings.value = null
                if (state == LinkState.CONNECTED) onCard { _cardSettings.value = link.readSettings() }
            }
        }
    }

    private fun speechConfig() = store.settings.value.let { SpeechConfig(it.apiKey.orEmpty(), it.model, it.french) }

    fun shown() {
        leaving?.cancel()
        link.start()
        updateModels()
        scope.launch { update.check() }
    }

    /** Relève les modèles et les prix d'ElevenLabs, une fois par jour au plus. */
    private fun updateModels() {
        val key = store.settings.value.apiKey ?: return
        val today = LocalDate.now().toString()
        if (updating?.isActive == true || store.catalogChecked == today) return
        updating = scope.launch {
            transcriber.update(store.settings.value.catalog, key, today)?.let { store.setCatalog(it, today) }
        }
    }

    /** Micro coupé aussitôt ; la liaison reste ouverte le temps d'écrire la dernière dictée. */
    fun hidden() {
        dictation.release()
        leaving?.cancel()
        leaving = scope.launch {
            withTimeoutOrNull(LEAVE_MS) {
                combine(dictation.state, writer.idle) { speech, idle -> idle && !speech.finishing }.first { it }
            }
            link.stop()
        }
    }

    fun press() = dictation.press()
    fun release() = dictation.release()
    fun enter() = writer.enqueue("\n")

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
        val problem = transcriber.checkKey(speechConfig().copy(apiKey = key, model = live))
        if (problem == null || problem == SpeechProblem.NO_CREDIT) {
            store.setApiKey(key)
            updateModels()
        }
        return problem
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
