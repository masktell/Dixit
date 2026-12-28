package app.dixit.core.speech

import kotlin.test.Test
import kotlin.test.assertEquals

class HesitationsTest {
    private fun check(raw: String, clean: String) = assertEquals(clean, Hesitations.remove(raw))

    @Test fun `en début de phrase, la majuscule passe au mot suivant`() {
        check("Euh, je pense.", "Je pense.")
        check("Heu, euh, d'accord, Paul.", "D'accord, Paul.")
        check("Oui. Euh je viens.", "Oui. Je viens.")
        check("euh, je pense", "je pense")
    }

    @Test fun `en pleine phrase, avec ses virgules`() {
        check("Il est, euh, parti.", "Il est parti.")
        check("Il est euuuh parti.", "Il est parti.")
        check("Il est... euh... parti.", "Il est parti.")
        check("Il est, euh, euh, parti.", "Il est parti.")
        check("Il est… hmm… parti.", "Il est parti.")
        check("Paul, Marie, euh Jean.", "Paul, Marie, Jean.")
    }

    @Test fun `en fin de phrase, la ponctuation finale reste`() {
        check("Il est parti, euh.", "Il est parti.")
        check("Il est parti. Euh.", "Il est parti.")
        check("Il est, euh", "Il est")
        check("Tu viens, euh ?", "Tu viens ?")
        check("Il est parti euh .", "Il est parti.")
    }

    @Test fun `ponctuation laissée par une hésitation déjà retirée`() {
        check("Il est parti .", "Il est parti.")
        check("Il est parti, .", "Il est parti.")
        check("Il est , parti. Oui .", "Il est, parti. Oui.")
        check(".", "")
        check("Oui ! Le domaine .fr ?", "Oui ! Le domaine .fr ?")
    }

    /** Réponse de Scribe v3 Live sans l'option no_verbatim. */
    @Test fun `texte reçu d'ElevenLabs`() = check(
        "Euh, je pense, euh, que le train arrive à midi. Il faudra, euh, prendre un taxi. Hum, on se retrouve devant la gare.",
        "Je pense que le train arrive à midi. Il faudra prendre un taxi. On se retrouve devant la gare.",
    )

    @Test fun `phrase faite d'une hésitation`() {
        check("Oui. Hum... Je viens.", "Oui. Je viens.")
        check("Euh... Hmm.", "")
        check("Mmh", "")
        check("", "")
    }

    @Test fun `les vrais mots restent`() {
        for (kept in listOf(
            "Une heure, un humain, l'humus.", "Il a eu peur.", "Ben oui, hein.", "3 hm et 2 mH.", "Bon... je viens.",
            "Bonjour.\nÇa va ?", "Prix : 3,5 € (environ).",
        )) check(kept, kept)
    }
}
