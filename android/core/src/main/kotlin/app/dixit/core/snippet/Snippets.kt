package app.dixit.core.snippet

import app.dixit.core.card.TextPrep
import java.text.Normalizer

/** Texte prêt à envoyer, désigné par un nom. Deux raccourcis peuvent porter le même nom. */
@ConsistentCopyVisibility
data class Snippet private constructor(val name: String, val text: String) {
    companion object {
        private val blanks = Regex("\\s+")

        /** Null s'il manque le nom ou le texte. Seules les lignes vides du début et de la fin du texte sont retirées. */
        fun of(name: String, text: String): Snippet? {
            val title = TextPrep.typed(name).replace(blanks, " ").trim()
            val lines = TextPrep.typed(text).lines().dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }
            return if (title.isEmpty() || lines.isEmpty()) null else Snippet(title, lines.joinToString("\n"))
        }
    }
}

private val marks = Regex("\\p{M}+")

/** Sans accent, majuscule ni ligature. */
private fun plain(text: String) =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").lowercase().replace("œ", "oe").replace("æ", "ae")

/** Cette liste et les raccourcis de [added] qu'elle n'a pas encore, par ordre alphabétique. */
fun List<Snippet>.with(added: List<Snippet>): List<Snippet> = (this + added).distinct().sortedBy { plain(it.name) }

/** Remplace [old] par [new], ou le supprime. */
fun List<Snippet>.replacing(old: Snippet, new: Snippet?): List<Snippet> = (this - old).with(listOfNotNull(new))

/** Raccourcis dont le nom ou le texte contient tous les mots de [search]. */
fun List<Snippet>.matching(search: String): List<Snippet> {
    val words = plain(search).split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return this
    return filter { plain("${it.name}\n${it.text}").let { content -> words.all(content::contains) } }
}
