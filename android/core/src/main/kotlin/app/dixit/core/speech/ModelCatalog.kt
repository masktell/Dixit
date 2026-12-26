package app.dixit.core.speech

/** [live] : transcrit pendant la parole ; sinon, tout l'enregistrement une fois la dictée finie. */
data class SpeechModel(val id: String, val live: Boolean) {
    /** « scribe_v3_live » devient « Scribe v3 Live ». */
    val name: String = id.split('_').joinToString(" ") { part ->
        if (version.matches(part)) part else part.replaceFirstChar { it.uppercase() }
    }

    companion object {
        private val version = Regex("v\\d.*")
        val V3_LIVE = SpeechModel("scribe_v3_live", true)
        val V2_REALTIME = SpeechModel("scribe_v2_realtime", true)
        val V3 = SpeechModel("scribe_v3", false)
        val V2_MEDICAL = SpeechModel("scribe_v2_medical", false)
        val V2 = SpeechModel("scribe_v2", false)
        val V1_EXPERIMENTAL = SpeechModel("scribe_v1_experimental", false)
        val V1 = SpeechModel("scribe_v1", false)

        /** Modèle du téléphone, jamais proposé par ElevenLabs. */
        val LOCAL = SpeechModel("whisper_large_v3", false)
    }
}

/**
 * Modèles qu'ElevenLabs accepte, les plus récents d'abord. [prices] : dollars par heure de son,
 * selon le nom du modèle, relevés le [pricesDate] (AAAA-MM-JJ).
 */
data class ModelCatalog(
    val models: List<SpeechModel>,
    val prices: Map<String, String>,
    val pricesDate: String,
) {
    fun price(model: SpeechModel): String? = prices[model.name]

    /** Le modèle choisi s'il existe encore, sinon le premier modèle en direct. */
    fun choose(id: String?): SpeechModel =
        models.find { it.id == id } ?: models.find { it.live } ?: models.first()

    /** Une liste ou des prix non reçus (null) gardent leur valeur précédente. */
    fun updated(live: List<String>?, recorded: List<String>?, newPrices: Map<String, String>?, today: String) = ModelCatalog(
        models = (live?.map { SpeechModel(it, true) } ?: models.filter { it.live }) +
            (recorded?.map { SpeechModel(it, false) } ?: models.filter { !it.live }),
        prices = newPrices ?: prices,
        pricesDate = if (newPrices != null) today else pricesDate,
    )

    fun encode(): String = (
        listOf(pricesDate) + models.map { "${if (it.live) "live" else "recorded"}\t${it.id}" } +
            prices.map { (name, price) -> "price\t$name\t$price" }
        ).joinToString("\n")

    companion object {
        val DEFAULT = ModelCatalog(
            with(SpeechModel) { listOf(V3_LIVE, V2_REALTIME, V3, V2_MEDICAL, V2, V1_EXPERIMENTAL, V1) },
            mapOf(
                "Scribe v3 Live" to "0.22", "Scribe v2 Realtime" to "0.22",
                "Scribe v3" to "0.20", "Scribe v2 Medical" to "0.20", "Scribe v2" to "0.20",
            ),
            "2026-12-25",
        )

        fun decode(text: String): ModelCatalog? {
            val lines = text.split('\n').map { it.split('\t') }
            val models = lines.mapNotNull { line ->
                when (line[0]) {
                    "live" -> SpeechModel(line[1], true)
                    "recorded" -> SpeechModel(line[1], false)
                    else -> null
                }
            }
            if (models.isEmpty()) return null
            return ModelCatalog(models, lines.filter { it[0] == "price" }.associate { it[1] to it[2] }, lines[0][0])
        }

        private val quotedId = Regex("'(\\w+)'")
        private val priceSentence = Regex("(Scribe [^$.<>\"]{1,200}?) costs? \\$(\\d+(?:\\.\\d+)?) per hour")
        private val separator = Regex(",? (?:or|and) |, ")

        /** Modèles cités dans le refus d'un modèle inconnu, les plus récents d'abord. Null si la réponse n'en cite pas. */
        fun parseAccepted(refusal: String): List<String>? =
            quotedId.findAll(refusal.substringAfter("models: ", "")).map { it.groupValues[1] }.toList().reversed().ifEmpty { null }

        /** Prix de la page des tarifs, par nom de modèle. Null si elle n'en contient pas de lisible. */
        fun parsePrices(page: String): Map<String, String>? = buildMap {
            for (sentence in priceSentence.findAll(page)) for (name in sentence.groupValues[1].split(separator))
                if (name.startsWith("Scribe ")) putIfAbsent(name.trim(), sentence.groupValues[2])
        }.ifEmpty { null }
    }
}
