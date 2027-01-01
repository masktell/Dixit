package app.dixit

import android.content.ContentResolver
import android.net.Uri
import android.util.AtomicFile
import app.dixit.core.snippet.Snippet
import app.dixit.core.snippet.SnippetFile
import app.dixit.core.snippet.replacing
import app.dixit.core.snippet.with
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/** Raccourcis gardés sur le téléphone, dans le même format que le fichier exporté. */
class SnippetStore(file: File) {
    private val file = AtomicFile(file)
    private val _snippets = MutableStateFlow(load())
    val snippets: StateFlow<List<Snippet>> = _snippets.asStateFlow()

    private fun load() = try {
        SnippetFile.decode(file.readFully().decodeToString())
    } catch (_: FileNotFoundException) {
        emptyList()
    }

    /** Ajoute [new] si [old] est null, supprime [old] si [new] est null. Renvoie ce qui l'a empêché, ou null. */
    fun change(old: Snippet?, new: Snippet?): String? {
        val now = _snippets.value
        return save(if (old == null) now.with(listOfNotNull(new)) else now.replacing(old, new))
    }

    private fun save(snippets: List<Snippet>): String? {
        try {
            val output = file.startWrite()
            try {
                output.write(SnippetFile.encode(snippets).encodeToByteArray())
                file.finishWrite(output)
            } catch (e: IOException) {
                file.failWrite(output)
                throw e
            }
        } catch (_: IOException) {
            return "Enregistrement impossible : le téléphone manque peut-être de place"
        }
        _snippets.value = snippets
        return null
    }

    /** Ajoute les raccourcis du fichier [uri]. Renvoie le résultat à afficher. */
    suspend fun import(resolver: ContentResolver, uri: Uri): String {
        val found = attempt {
            val bytes = resolver.openInputStream(uri)?.use { it.readNBytes(MAX_BYTES + 1) } ?: throw FileNotFoundException()
            if (bytes.size > MAX_BYTES) emptyList() else SnippetFile.read(bytes)
        } ?: return "Ce fichier est illisible"
        if (found.isEmpty()) return "Aucun raccourci dans ce fichier"
        val before = _snippets.value
        val after = before.with(found)
        save(after)?.let { return it }
        val added = after.size - before.size
        val known = found.distinct().size - added
        return when {
            added == 0 -> "Ces raccourcis sont déjà dans la liste"
            known == 0 -> count(added, "ajouté")
            else -> "${count(added, "ajouté")}, $known déjà dans la liste"
        }
    }

    /** Écrit tous les raccourcis dans le fichier [uri]. Renvoie le résultat à afficher. */
    suspend fun export(resolver: ContentResolver, uri: Uri): String {
        val all = _snippets.value
        attempt {
            // « wt » : un fichier existant plus long est vidé d'abord.
            resolver.openOutputStream(uri, "wt")?.use { it.write(SnippetFile.encode(all).encodeToByteArray()) } ?: throw FileNotFoundException()
        } ?: return "L'export a échoué"
        return count(all.size, "exporté")
    }

    private suspend fun <T : Any> attempt(action: () -> T): T? = try {
        withContext(Dispatchers.IO) { action() }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        null
    }

    private fun count(number: Int, done: String) = if (number == 1) "1 raccourci $done" else "$number raccourcis ${done}s"

    private companion object {
        const val MAX_BYTES = 20_000_000
    }
}
