package app.dixit

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import app.dixit.core.speech.WHISPER_HEADER_BYTES
import app.dixit.core.speech.isWhisperLargeV3
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.util.Locale

/** Fichier de Whisper choisi sur le téléphone ou sa carte SD, lu là où il se trouve. */
data class LocalModel(val uri: String, val name: String, val bytes: Long) {
    val size: String get() =
        if (bytes < 1_000_000_000) "${bytes / 1_000_000} Mo" else "%.1f Go".format(Locale.FRANCE, bytes / 1e9)
}

/** Accès aux fichiers choisis avec le sélecteur d'Android. */
class ModelFiles(private val resolver: ContentResolver) {
    /** Le modèle contenu dans [uri], ou null si ce n'est pas Whisper large v3. Lève une exception si le fichier est illisible. */
    suspend fun read(uri: Uri): LocalModel? = withContext(Dispatchers.IO) {
        open(uri).use { file ->
            val head = ByteArray(WHISPER_HEADER_BYTES)
            val input = FileInputStream(file.fileDescriptor)
            var length = 0
            while (length < head.size) length += input.read(head, length, head.size - length).takeIf { it > 0 } ?: break
            if (isWhisperLargeV3(head.copyOf(length))) LocalModel(uri.toString(), name(uri), file.statSize) else null
        }
    }

    fun open(model: LocalModel) = open(Uri.parse(model.uri))

    fun present(model: LocalModel) = runCatching { open(model).close() }.isSuccess

    /** Garde le droit de relire [model] après un redémarrage. */
    fun keep(model: LocalModel) = resolver.takePersistableUriPermission(Uri.parse(model.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)

    /** Rend ce droit, qui a pu disparaître avec le fichier. */
    fun forget(model: LocalModel) {
        runCatching { resolver.releasePersistableUriPermission(Uri.parse(model.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    private fun open(uri: Uri): ParcelFileDescriptor = resolver.openFileDescriptor(uri, "r") ?: throw FileNotFoundException()

    private fun name(uri: Uri) = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment.orEmpty()
}
