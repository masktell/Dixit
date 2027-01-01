package app.dixit

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import app.dixit.core.snippet.Snippet
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** Fichiers d'essai : les raccourcis du téléphone ne sont jamais touchés. */
class SnippetStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val kept = File(context.cacheDir, "essai-raccourcis.txt")
    private val shared = File(context.cacheDir, "essai-export.txt")
    private val one = checkNotNull(Snippet.of("Un", "Texte\n\nun"))
    private val two = checkNotNull(Snippet.of("Deux", "Texte deux"))

    @After fun clean() { kept.delete(); shared.delete() }

    @Test fun ajouter_modifier_supprimer_et_relire() {
        val store = SnippetStore(kept)
        assertNull(store.change(null, one))
        assertNull(store.change(null, two))
        assertEquals(listOf(two, one), SnippetStore(kept).snippets.value)
        assertNull(store.change(one, null))
        assertEquals(listOf(two), SnippetStore(kept).snippets.value)
    }

    @Test fun exporter_puis_importer() = runBlocking {
        val resolver = context.contentResolver
        shared.writeText("x".repeat(5_000))
        val store = SnippetStore(kept).apply { change(null, one); change(null, two) }
        assertEquals("2 raccourcis exportés", store.export(resolver, Uri.fromFile(shared)))
        store.change(one, null)
        assertEquals("1 raccourci ajouté, 1 déjà dans la liste", store.import(resolver, Uri.fromFile(shared)))
        assertEquals(listOf(two, one), store.snippets.value)
        assertEquals("Ces raccourcis sont déjà dans la liste", store.import(resolver, Uri.fromFile(shared)))
        shared.writeText("rien")
        assertEquals("Aucun raccourci dans ce fichier", store.import(resolver, Uri.fromFile(shared)))
        shared.delete()
        assertEquals("Ce fichier est illisible", store.import(resolver, Uri.fromFile(shared)))
    }
}
