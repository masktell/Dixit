package app.dixit.core.control

import app.dixit.core.card.Button
import app.dixit.core.card.CardLink
import app.dixit.core.card.CardWriter
import app.dixit.core.card.Key
import app.dixit.core.card.Keys
import app.dixit.core.card.Modifier
import app.dixit.core.card.PointerSender
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.pow

/** Réglages de la souris. Vitesses de 1 à [FASTEST]. [natural] : le contenu suit le doigt. */
data class PointerFeel(
    val pad: Int = USUAL,
    val air: Int = USUAL,
    val scroll: Int = USUAL,
    val natural: Boolean = true,
) {
    companion object {
        const val USUAL = 5
        const val FASTEST = 10

        /** Chaque cran va un quart plus vite que le précédent. */
        fun factor(speed: Int) = 1.25f.pow(speed - USUAL)
    }
}

data class ModifierState(val active: Set<Modifier> = emptySet(), val locked: Set<Modifier> = emptySet())

/**
 * Souris et clavier tenus depuis le téléphone, entre [enter] et [leave].
 * À utiliser depuis une seule tâche : celle de [scope].
 */
class RemoteControl(
    private val writer: CardWriter,
    private val pointer: PointerSender,
    private val link: CardLink,
    private val scope: CoroutineScope,
    private val feel: () -> PointerFeel,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val keys = ModifierKeys()
    private val buttons = mutableSetOf<Button>()
    private var carried = emptySet<Modifier>()  // valent pour le clic ou le défilement en cours
    private var sideways = false  // Maj a rendu ce défilement horizontal
    private var scrolling: Job? = null
    private var hiding: Job? = null

    private val _modifiers = MutableStateFlow(ModifierState())
    val modifiers: StateFlow<ModifierState> = _modifiers.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)

    /** Message affiché quelques secondes, ou null. */
    val notice: StateFlow<String?> = _notice.asStateFlow()

    init {
        scope.launch { writer.lostKeys.collect { tell("Carte déconnectée : les dernières touches n'ont pas été tapées") } }
    }

    fun enter() = link.fast(true)

    /** Relâche tout. */
    fun leave() {
        scrolling?.cancel()
        scrolling = null
        carried = emptySet()
        sideways = false
        buttons.clear()
        keys.clear()
        pointer.releaseAll()
        publish()
        link.fast(false)
    }

    fun modifier(modifier: Modifier, down: Boolean) {
        if (down) keys.down(modifier, clock()) else keys.up(modifier, clock())
        hold()
        publish()
    }

    fun pad(action: PadAction) = when (action) {
        is PadAction.Move -> move(action, feel().pad)
        is PadAction.Click -> click(action.button)
        is PadAction.Hold -> button(action.button, action.down)
    }

    fun air(move: PadAction.Move) = move(move, feel().air)

    private fun move(move: PadAction.Move, speed: Int) =
        PointerFeel.factor(speed).let { pointer.move(move.dx * it, move.dy * it) }

    fun click(button: Button) {
        button(button, true)
        button(button, false)
    }

    fun button(button: Button, down: Boolean) {
        if (down) {
            endScroll()
            if (buttons.isEmpty()) {
                carried = keys.active
                keys.used()
                hold()  // le modificateur avant le bouton
            }
            buttons += button
            hold()
        } else if (buttons.remove(button)) {
            hold()
            if (buttons.isEmpty()) {
                carried = emptySet()
                hold()
            }
        }
        publish()
    }

    /** Bande de défilement : horizontale avec Maj. */
    fun strip(notches: Float) {
        if (!sideways) {
            if (Modifier.SHIFT !in keys.active) return scroll(notches)
            sideways = true
            keys.used()
            publish()
        }
        turn(0f, -notches)
        endScrollLater()
    }

    private fun scroll(notches: Float) {
        if (buttons.isEmpty() && carried.isEmpty() && keys.active.isNotEmpty()) {
            carried = keys.active
            keys.used()
            hold()
            publish()
        }
        turn(notches, 0f)
        endScrollLater()
    }

    private fun turn(vertical: Float, horizontal: Float) {
        val factor = feel().let { if (it.natural) PointerFeel.factor(it.scroll) else -PointerFeel.factor(it.scroll) }
        pointer.scroll(vertical * factor, horizontal * factor)
    }

    /** Un modificateur bref vaut pour tout un défilement. */
    private fun endScrollLater() {
        scrolling?.cancel()
        scrolling = scope.launch {
            delay(SCROLL_END_MS)
            endScroll()
        }
    }

    private fun endScroll() {
        if (scrolling == null) return
        scrolling?.cancel()
        scrolling = null
        sideways = false
        if (buttons.isEmpty()) carried = emptySet()
        hold()
        publish()
    }

    fun key(key: Key) { text(Keys.press(key)) }

    /** Tape [codes]. Faux si un modificateur en a fait un raccourci : rien n'est à afficher. */
    fun text(codes: String): Boolean {
        endScroll()
        val active = keys.active
        keys.used()
        hold()
        publish()
        writer.enqueueKeys(Keys.modified(codes, active))
        return active.isEmpty()
    }

    fun shortcut(shortcut: Shortcut) {
        endScroll()
        keys.clear()
        hold()
        publish()
        shortcut.codes?.let(writer::enqueueKeys)
        shortcut.button?.let(::click)
    }

    fun tell(message: String) {
        _notice.value = message
        hiding?.cancel()
        hiding = scope.launch {
            delay(NOTICE_MS)
            _notice.value = null
        }
    }

    private fun hold() = pointer.hold(buttons, keys.engaged + carried)

    private fun publish() { _modifiers.value = ModifierState(keys.active, keys.locked) }

    private companion object {
        const val SCROLL_END_MS = 400L
        const val NOTICE_MS = 4_000L
    }
}
