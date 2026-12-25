package app.dixit

import android.content.Context
import androidx.core.content.edit
import app.dixit.core.speech.ModelCatalog
import app.dixit.core.speech.SpeechModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    val apiKey: String? = null,
    val model: SpeechModel = SpeechModel.V3_LIVE,
    val catalog: ModelCatalog = ModelCatalog.DEFAULT,
    val french: Boolean = true,
    val cardAddress: String? = null,
    /** La phrase d'essai s'est écrite correctement sur l'ordinateur. */
    val keyboardChecked: Boolean = false,
) {
    /** Sans la clé, pour qu'elle n'arrive jamais dans un journal. */
    override fun toString() = "AppSettings(model=$model, french=$french)"
}

/** Réglages du téléphone. La clé est chiffrée ; une clé devenue illisible compte comme absente. */
class SettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val secrets = SecretBox("dixit.apiKey")
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        val catalog = preferences.getString(CATALOG, null)?.let(ModelCatalog::decode) ?: ModelCatalog.DEFAULT
        return AppSettings(
            apiKey = preferences.getString(KEY, null)?.let { runCatching { secrets.decrypt(it) }.getOrNull() },
            model = catalog.choose(preferences.getString(MODEL, null)),
            catalog = catalog,
            french = preferences.getBoolean(FRENCH, true),
            cardAddress = preferences.getString(CARD, null),
            keyboardChecked = preferences.getBoolean(KEYBOARD, false),
        )
    }

    fun setApiKey(key: String?) {
        val sealed = key?.let(secrets::encrypt)
        if (key == null) secrets.delete()
        preferences.edit { putString(KEY, sealed) }
        _settings.value = _settings.value.copy(apiKey = key)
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
        const val CATALOG = "catalog"
        const val CHECKED = "catalogChecked"
        const val FRENCH = "french"
        const val CARD = "cardAddress"
        const val KEYBOARD = "keyboardChecked"
        const val PUBLISHED = "publishedVersion"
    }
}
