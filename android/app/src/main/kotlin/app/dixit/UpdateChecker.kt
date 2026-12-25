package app.dixit

import app.dixit.core.update.Release
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Version publiée sur GitHub, plus récente que celle installée. Elle est retenue sur le téléphone : elle reste
 * signalée à chaque ouverture, même sans réseau, jusqu'à son installation.
 */
class UpdateChecker(
    private val installed: String,
    remembered: String?,
    private val remember: (String) -> Unit,
    private val client: OkHttpClient = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build(),
) {
    private val _version = MutableStateFlow(remembered?.takeIf { Release.isNewer(it, installed) })

    /** Nom de la nouvelle version, ou null. */
    val version: StateFlow<String?> = _version.asStateFlow()

    /** Sans réponse lisible, la version retenue reste signalée. */
    suspend fun check() {
        val request = Request.Builder().url(Release.LATEST_ADDRESS).build()
        val published = withContext(Dispatchers.IO) {
            try { client.newCall(request).execute().use { Release.parse(it.body.string()) } } catch (_: IOException) { null }
        } ?: return
        remember(published)
        _version.value = published.takeIf { Release.isNewer(it, installed) }
    }
}
