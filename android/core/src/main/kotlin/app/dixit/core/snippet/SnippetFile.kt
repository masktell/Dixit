package app.dixit.core.snippet

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/**
 * Raccourcis dans un fichier texte lisible et modifiable : `=== Nom ===`, puis le texte jusqu'au nom suivant.
 * Une ligne du texte qui ressemble à un nom est précédée de `\`.
 */
object SnippetFile {
    private val title = Regex("===\\s+(.*\\S)\\s+===\\s*")
    private val protected = Regex("\\\\*===\\s.*")

    fun encode(snippets: List<Snippet>): String = snippets.joinToString("\n") { snippet ->
        val lines = snippet.text.lines().map { if (protected.matches(it)) "\\$it" else it }
        "=== ${snippet.name} ===\n${lines.joinToString("\n")}\n"
    }

    /** Ce qui précède le premier nom est ignoré, comme un nom sans texte. */
    fun decode(content: String): List<Snippet> {
        val found = mutableListOf<Snippet>()
        var name: String? = null
        val lines = mutableListOf<String>()
        fun close() {
            name?.let { Snippet.of(it, lines.joinToString("\n")) }?.let(found::add)
            lines.clear()
        }
        for (line in content.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').lines()) {
            val match = title.matchEntire(line)
            if (match != null) {
                close()
                name = match.groupValues[1]
            } else lines += if (line.startsWith("\\") && protected.matches(line)) line.drop(1) else line
        }
        close()
        return found
    }

    /** Lit un fichier enregistré par un éditeur quelconque : UTF-8, UTF-16 ou l'ancien codage de Windows. */
    fun read(bytes: ByteArray): List<Snippet> {
        fun starts(first: Int, second: Int) = bytes.size >= 2 && bytes[0] == first.toByte() && bytes[1] == second.toByte()
        return decode(
            when {
                starts(0xFF, 0xFE) -> bytes.toString(Charsets.UTF_16LE)
                starts(0xFE, 0xFF) -> bytes.toString(Charsets.UTF_16BE)
                else -> try {
                    Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
                } catch (_: CharacterCodingException) {
                    bytes.toString(charset("windows-1252"))
                }
            },
        )
    }
}
