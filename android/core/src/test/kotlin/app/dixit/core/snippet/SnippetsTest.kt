package app.dixit.core.snippet

import app.dixit.core.card.Key
import app.dixit.core.card.Keys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SnippetsTest {
    private fun snippet(name: String, text: String) = checkNotNull(Snippet.of(name, text))
    private val ecg = snippet("ECG normal", "Rythme sinusal.\n\nAxe normal.")
    private val heart = snippet("Examen cœur", "B1 B2 réguliers.")

    @Test
    fun `nom sur une ligne, texte gardé tel quel sauf les lignes vides du bord`() {
        val made = snippet("  ECG \n normal ", "\r\n \r\n  Retrait\tet  espaces \r\nfin : \n\n")
        assertEquals("ECG normal", made.name)
        assertEquals("  Retrait\tet  espaces \nfin : ", made.text)
    }

    @Test
    fun `accents réunis et touches retirées`() =
        assertEquals("à la", snippet("a", "a\u0300${Keys.press(Key.ENTER)} la").text)

    @Test
    fun `ni nom vide ni texte vide`() {
        assertNull(Snippet.of(" \n", "texte"))
        assertNull(Snippet.of("nom", " \n\t\n"))
    }

    @Test
    fun `aller-retour par le fichier`() {
        val tricky = listOf(
            ecg, heart, snippet("a === b ===", "x"), snippet("===", "=== faux titre ===\n\\=== déjà protégé ===\n==="),
            snippet("Fin", "avec espace "), snippet("Fin", "autre texte"),
        )
        assertEquals(tricky, SnippetFile.decode(SnippetFile.encode(tricky)))
        assertEquals(emptyList(), SnippetFile.decode(SnippetFile.encode(emptyList())))
    }

    @Test
    fun `fichier lisible`() =
        assertEquals("=== ECG normal ===\nRythme sinusal.\n\nAxe normal.\n\n=== Examen cœur ===\nB1 B2 réguliers.\n", SnippetFile.encode(listOf(ecg, heart)))

    @Test
    fun `fichier préparé sur l'ordinateur`() {
        val text = "Mes textes\r\n\r\n===  ECG normal ===  \r\n\r\nRythme sinusal.\r\n\r\nAxe normal.\r\n\r\n\r\n=== Vide ===\r\n=== Examen cœur ===\r\nB1 B2 réguliers."
        val expected = listOf(ecg, heart)
        assertEquals(expected, SnippetFile.decode(text))
        for (charset in listOf(Charsets.UTF_8, charset("windows-1252"))) assertEquals(expected, SnippetFile.read(text.toByteArray(charset)))
        for (charset in listOf(Charsets.UTF_8, Charsets.UTF_16LE, Charsets.UTF_16BE)) assertEquals(expected, SnippetFile.read("\uFEFF$text".toByteArray(charset)))
    }

    @Test
    fun `fichier sans raccourci`() = assertEquals(emptyList(), SnippetFile.read("juste du texte".toByteArray()))

    @Test
    fun `import sans perte ni doublon`() {
        val other = snippet("ECG normal", "Autre texte")
        assertEquals(listOf(ecg, other, heart), listOf(ecg).with(listOf(ecg, other, heart, heart)))
    }

    @Test
    fun `ordre alphabétique sans tenir compte des accents ni des majuscules`() =
        assertEquals(
            listOf("abdomen", "ECG", "écho", "Été", "zona"),
            emptyList<Snippet>().with(listOf("zona", "Été", "écho", "ECG", "abdomen").map { snippet(it, "x") }).map { it.name },
        )

    @Test
    fun `modifier et supprimer`() {
        val changed = snippet("Coeur", "autre")
        assertEquals(listOf(changed, ecg), listOf(ecg, heart).replacing(heart, changed))
        assertEquals(listOf(ecg), listOf(ecg, heart).replacing(heart, ecg))
        assertEquals(listOf(ecg), listOf(ecg, heart).replacing(heart, null))
    }

    @Test
    fun `recherche dans le nom et le texte`() {
        val all = listOf(ecg, heart)
        assertEquals(all, all.matching(" "))
        assertEquals(listOf(heart), all.matching("REGULIERS"))
        assertEquals(listOf(heart), all.matching("coeur"))
        assertEquals(listOf(ecg), all.matching("normal ecg"))
        assertEquals(emptyList(), all.matching("ecg absent"))
    }
}
