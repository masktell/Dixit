package app.dixit

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ManifestTest {
    private val manifest = File("src/main/AndroidManifest.xml").readText()

    @Test fun `quatre autorisations, pas une de plus`() {
        val permissions = Regex("""<uses-permission[^>]*android:name="android\.permission\.([^"]+)"""")
            .findAll(manifest).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("RECORD_AUDIO", "INTERNET", "BLUETOOTH_CONNECT", "BLUETOOTH_SCAN"), permissions)
        assertTrue("neverForLocation" in manifest)
    }

    @Test fun `aucune sauvegarde`() = assertTrue("android:allowBackup=\"false\"" in manifest)
}
