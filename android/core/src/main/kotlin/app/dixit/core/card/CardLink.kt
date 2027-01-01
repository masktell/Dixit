package app.dixit.core.card

import kotlinx.coroutines.flow.StateFlow

enum class LinkState { NOT_PAIRED, BLUETOOTH_OFF, SEARCHING, CONNECTED, PAIRING_REFUSED }

class LinkLostException(message: String? = null) : Exception(message)

/** Liaison avec la carte. Les opérations lèvent [LinkLostException] si elle est absente ou tombe. */
interface CardLink {
    val state: StateFlow<LinkState>

    /** Dernier état notifié par la carte, null hors connexion. */
    val status: StateFlow<CardStatus?>

    /** Taille du texte dans un message numéroté. */
    val maxTextBytes: Int

    /** Vrai si la carte connaît la souris et les touches, faux si elle est à mettre à jour, null hors connexion. */
    val controls: StateFlow<Boolean?>

    /** [reply] : attendre la réponse de la carte. */
    suspend fun writePointer(message: ByteArray, reply: Boolean)

    /** Liaison plus rapide, qui consomme davantage. */
    fun fast(on: Boolean)

    suspend fun writeText(message: ByteArray)
    suspend fun readStatus(): CardStatus
    suspend fun readSettings(): CardSettings

    /** Renvoie les réglages relus sur la carte. */
    suspend fun writeSettings(settings: CardSettings): CardSettings
    suspend fun typeTestPhrase()

    /** Abandonne le texte que la carte n'a pas encore tapé. */
    suspend fun stopTyping()
}
