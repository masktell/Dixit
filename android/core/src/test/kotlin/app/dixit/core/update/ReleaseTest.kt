package app.dixit.core.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReleaseTest {
    @Test fun `version lue dans la réponse de GitHub`() {
        assertEquals("1.10", Release.parse("""{"id":1,"tag_name":"v1.10","assets":[]}"""))
        for (answer in listOf("", "<html>", "[]", "{}", """{"tag_name":null}""", """{"tag_name":"beta"}""", """{"tag_name":"v1.1-essai"}"""))
            assertNull(Release.parse(answer), answer)
    }

    @Test fun `versions comparées nombre par nombre`() {
        assertTrue(Release.isNewer("1.1", "1.0"))
        assertTrue(Release.isNewer("1.10", "1.9"))
        assertTrue(Release.isNewer("2", "1.9.9"))
        assertTrue(Release.isNewer("1.0.1", "1.0"))
        assertFalse(Release.isNewer("1.0", "1.0"))
        assertFalse(Release.isNewer("1.0", "1"))
        assertFalse(Release.isNewer("1.0", "1.1"))
    }
}
