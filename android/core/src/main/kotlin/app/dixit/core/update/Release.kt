package app.dixit.core.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Versions de l'application publiées sur GitHub. */
object Release {
    const val LATEST_ADDRESS = "https://api.github.com/repos/masktell/Dixit/releases/latest"
    const val APK_ADDRESS = "https://github.com/masktell/Dixit/releases/latest/download/dixit.apk"
    private val tag = Regex("""v(\d{1,6}(?:\.\d{1,6})*)""")

    /** Nom de la version décrite par la réponse de GitHub, comme « 1.1 », ou null si elle est illisible. */
    fun parse(json: String): String? {
        val answer = runCatching { Json.parseToJsonElement(json) }.getOrNull() as? JsonObject
        return (answer?.get("tag_name") as? JsonPrimitive)?.contentOrNull?.let(tag::matchEntire)?.groupValues?.get(1)
    }

    /** Vrai si [a] est plus récente que [b] : 1.10 l'est plus que 1.9. */
    fun isNewer(a: String, b: String): Boolean {
        fun numbers(version: String) = version.split('.').map { it.toIntOrNull() ?: 0 }
        val x = numbers(a)
        val y = numbers(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val order = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (order != 0) return order > 0
        }
        return false
    }
}
