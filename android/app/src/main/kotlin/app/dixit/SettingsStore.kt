package app.dixit

import android.content.Context
import androidx.core.content.edit
import app.dixit.core.control.PointerFeel
import app.dixit.core.screen.Missing
import app.dixit.core.speech.ModelCatalog
import app.dixit.core.speech.SpeechModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Où la voix devient du texte : chez ElevenLabs ou sur le téléphone. */
enum class SpeechMode { ONLINE, LOCAL }

data class AppSettings(
    val mode: SpeechMode = SpeechMode.ONLINE,
    val apiKey: String? = null,
    val model: SpeechModel = SpeechModel.V3_LIVE,
    val catalog: ModelCatalog = ModelCatalog.DEFAULT,
    val localModel: LocalModel? = null,
    val french: Boolean = true,
    /** Retirer les hésitations du texte. */
    val clean: Boolean = true,
    /** Fond sombre, sinon clair. */
    val dark: Boolean = true,
    /** Souris en bougeant le téléphone, sinon en glissant le doigt. */
    val airMouse: Boolean = false,
    val feel: PointerFeel = PointerFeel(),
    val cardAddress: String? = null,
    /** La phrase d'essai s'est écrite correctement sur l'ordinateur. */
    val keyboardChecked: Boolean = false,
) {
    /** Ce qui manque pour transcrire dans le mode choisi, ou null. [modelPresent] : le fichier du modèle local est lisible. */
    fun missingSpeech(modelPresent: Boolean): Missing? = when (mode) {
        SpeechMode.ONLINE -> Missing.KEY.takeIf { apiKey == null }
        SpeechMode.LOCAL -> Missing.LOCAL_MODEL.takeIf { localModel == null || !modelPresent }
    }

    /** Sans la clé, pour qu'elle n'arrive jamais dans un journal. */
    override fun toString() = "AppSettings(mode=$mode, model=$model, french=$french)"
}

/** Réglages du téléphone. La clé est chiffrée ; une clé devenue illisible compte comme absente. */
class SettingsStore(context: Context, name: String = "settings", secret: String = "dixit.apiKey") {
    private val preferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val secrets = SecretBox(secret)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        val catalog = preferences.getString(CATALOG, null)?.let(ModelCatalog::decode) ?: ModelCatalog.DEFAULT
        return AppSettings(
            mode = if (preferences.getBoolean(LOCAL, false)) SpeechMode.LOCAL else SpeechMode.ONLINE,
            apiKey = preferences.getString(KEY, null)?.let { runCatching { secrets.decrypt(it) }.getOrNull() },
            model = catalog.choose(preferences.getString(MODEL, null)),
            catalog = catalog,
            localModel = preferences.getString(LOCAL_URI, null)?.let {
                LocalModel(it, preferences.getString(LOCAL_NAME, null).orEmpty(), preferences.getLong(LOCAL_BYTES, 0))
            },
            french = preferences.getBoolean(FRENCH, true),
            clean = preferences.getBoolean(CLEAN, true),
            dark = preferences.getBoolean(DARK, true),
            airMouse = preferences.getBoolean(AIR, false),
            feel = PointerFeel(speed(PAD_SPEED), speed(AIR_SPEED), speed(SCROLL_SPEED), preferences.getBoolean(NATURAL, true)),
            cardAddress = preferences.getString(CARD, null),
            keyboardChecked = preferences.getBoolean(KEYBOARD, false),
        )
    }

    private fun speed(name: String) = preferences.getInt(name, PointerFeel.USUAL)

    fun setApiKey(key: String?) {
        val sealed = key?.let(secrets::encrypt)
        if (key == null) secrets.delete()
        preferences.edit { putString(KEY, sealed) }
        _settings.value = _settings.value.copy(apiKey = key)
    }

    fun setMode(mode: SpeechMode) {
        preferences.edit { putBoolean(LOCAL, mode == SpeechMode.LOCAL) }
        _settings.value = _settings.value.copy(mode = mode)
    }

    fun setLocalModel(model: LocalModel?) {
        preferences.edit {
            putString(LOCAL_URI, model?.uri).putString(LOCAL_NAME, model?.name).putLong(LOCAL_BYTES, model?.bytes ?: 0)
        }
        _settings.value = _settings.value.copy(localModel = model)
    }

    fun setModel(model: SpeechModel) {
        preferences.edit { putString(MODEL, model.id) }
        _settings.value = _settings.value.copy(model = model)
    }

    /** Jour (AAAA-MM-JJ) du dernier relevé des modèles. */
    val catalogChecked: String? get() = preferences.getString(CHECKED, null)

    /** Un modèle choisi qui n'existe plus est remplacé. */
    fun setCatalog(catalog: ModelCatalog, today: String) {
        preferences.edit { putString(CATALOG, catalog.encode()).putString(CHECKED, today) }
        _settings.value = _settings.value.let { it.copy(catalog = catalog, model = catalog.choose(it.model.id)) }
    }

    fun setFrench(french: Boolean) {
        preferences.edit { putBoolean(FRENCH, french) }
        _settings.value = _settings.value.copy(french = french)
    }

    fun setClean(clean: Boolean) {
        preferences.edit { putBoolean(CLEAN, clean) }
        _settings.value = _settings.value.copy(clean = clean)
    }

    fun setDark(dark: Boolean) {
        preferences.edit { putBoolean(DARK, dark) }
        _settings.value = _settings.value.copy(dark = dark)
    }

    fun setAirMouse(air: Boolean) {
        preferences.edit { putBoolean(AIR, air) }
        _settings.value = _settings.value.copy(airMouse = air)
    }

    fun setFeel(feel: PointerFeel) {
        preferences.edit {
            putInt(PAD_SPEED, feel.pad).putInt(AIR_SPEED, feel.air).putInt(SCROLL_SPEED, feel.scroll).putBoolean(NATURAL, feel.natural)
        }
        _settings.value = _settings.value.copy(feel = feel)
    }

    fun setCardAddress(address: String?) {
        preferences.edit { putString(CARD, address) }
        _settings.value = _settings.value.copy(cardAddress = address)
    }

    fun setKeyboardChecked() {
        preferences.edit { putBoolean(KEYBOARD, true) }
        _settings.value = _settings.value.copy(keyboardChecked = true)
    }

    /** Dernière version de l'application vue sur GitHub. */
    var publishedVersion: String?
        get() = preferences.getString(PUBLISHED, null)
        set(version) = preferences.edit { putString(PUBLISHED, version) }

    private companion object {
        const val KEY = "apiKey"
        const val MODEL = "model"
        const val LOCAL = "local"
        const val LOCAL_URI = "localModelUri"
        const val LOCAL_NAME = "localModelName"
        const val LOCAL_BYTES = "localModelBytes"
        const val CATALOG = "catalog"
        const val CHECKED = "catalogChecked"
        const val FRENCH = "french"
        const val CLEAN = "clean"
        const val DARK = "dark"
        const val AIR = "airMouse"
        const val PAD_SPEED = "padSpeedLevel"
        const val AIR_SPEED = "airSpeedLevel"
        const val SCROLL_SPEED = "scrollSpeedLevel"
        const val NATURAL = "naturalScroll"
        const val CARD = "cardAddress"
        const val KEYBOARD = "keyboardChecked"
        const val PUBLISHED = "publishedVersion"
    }
}
