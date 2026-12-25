package app.dixit.core.keyboard

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Touche et ses caractères : seule, avec Maj, avec AltGr. Vide si elle n'écrit rien. */
@Serializable
data class KeyCap(val usage: Int, val plain: String, val shift: String, val altGr: String)

@Serializable
data class Keyboard(val id: Int, val name: String, val rows: List<List<KeyCap>>)

/** Claviers connus de la carte, produits par `firmware/tools/make_layouts.py`. */
object Keyboards {
    val all: List<Keyboard> by lazy {
        val file = checkNotNull(Keyboards::class.java.getResource("/keyboards.json")) { "keyboards.json absent" }
        Json.decodeFromString(file.readText())
    }

    fun byId(id: Int): Keyboard = all.first { it.id == id }
}
