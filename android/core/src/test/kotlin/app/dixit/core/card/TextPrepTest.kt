package app.dixit.core.card

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TextPrepTest {
    @Test
    fun `nettoyage, accents réunis et espace finale`() =
        assertEquals("Bonjour à tous. ", TextPrep.prepare("  Bonjour\na\u0300 tous. "))

    @Test
    fun `rien à écrire`() = assertNull(TextPrep.prepare(" \n "))

    @Test
    fun `découpage sans couper un caractère ni rien perdre`() {
        val texts = listOf("a", "a".repeat(500), "é".repeat(300), "😀".repeat(100), "a".repeat(235) + "é", "où est-il ? ".repeat(80))
        for (text in texts) for (max in listOf(12, 236)) {
            val parts = TextPrep.split(text, max)
            assertEquals(text, parts.joinToString(""))
            assertTrue(parts.all { it.encodeToByteArray().size in 1..max && '\uFFFD' !in it.encodeToByteArray().decodeToString() })
        }
    }

    @Test
    fun `découpage de préférence après une espace`() =
        assertEquals(listOf("un deux ", "trois"), TextPrep.split("un deux trois", 10))
}
