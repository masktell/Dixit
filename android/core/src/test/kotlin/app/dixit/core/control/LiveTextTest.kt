package app.dixit.core.control

import app.dixit.core.card.Key
import app.dixit.core.card.Keys
import kotlin.test.Test
import kotlin.test.assertEquals

class LiveTextTest {
    private val back = Keys.press(Key.BACKSPACE)
    private fun check(before: String, after: String, codes: String) = assertEquals(codes, LiveText.changes(before, after))

    @Test fun `lettres ajoutées`() {
        check("", "é", "é")
        check("ab", "abcd", "cd")
        check("ab", "ab\n", "\n")
        check("ab", "ab", "")
    }

    @Test fun `lettres effacées ou remplacées`() {
        check("abc", "ab", back)
        check("abc", "", back.repeat(3))
        check("abc", "abd", back + "d")
        check("^", "ê", back + "ê")
    }

    @Test fun `seuls les caractères qu'un clavier peut taper sont gardés`() {
        assertEquals("Ça va ? 3 € « œ » … ’", LiveText.typable("Ça va ? 3 € « œ » … ’"))
        assertEquals("ok ", LiveText.typable("ok 😀👍🏽❤️"))
        assertEquals("a b", LiveText.typable("aпривет αβγb"))
        assertEquals("a\n", LiveText.typable("a\n"))
    }
}
