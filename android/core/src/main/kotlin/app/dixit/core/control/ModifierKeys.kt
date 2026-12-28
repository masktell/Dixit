package app.dixit.core.control

import app.dixit.core.card.Modifier

/** Ctrl, Maj, Alt et Windows : un appui bref vaut une fois, un doigt posé tant qu'il reste, deux appuis rapides verrouillent. */
class ModifierKeys {
    private class State {
        var pressed = false
        var armed = false
        var locked = false
        var usedWhileDown = false
        var second = false      // deuxième appui rapide
        var unlocking = false   // cet appui lève le verrou
        var downAt = 0L
        var tappedAt: Long? = null
    }

    private val states = Modifier.entries.associateWith { State() }

    val active: Set<Modifier> get() = states.filterValues { it.pressed || it.armed || it.locked }.keys

    /** À enfoncer vraiment sur l'ordinateur : un simple appui sur Alt ou Windows y ouvrirait un menu. */
    val engaged: Set<Modifier> get() = states.filterValues { it.locked || it.pressed && it.usedWhileDown }.keys
    val locked: Set<Modifier> get() = states.filterValues { it.locked }.keys

    fun down(modifier: Modifier, now: Long) = with(states.getValue(modifier)) {
        unlocking = locked
        locked = false
        second = !unlocking && tappedAt?.let { now - it < DOUBLE_MS } == true
        tappedAt = null
        pressed = !unlocking
        usedWhileDown = false
        downAt = now
    }

    fun up(modifier: Modifier, now: Long) = with(states.getValue(modifier)) {
        val tap = now - downAt < TAP_MS && !usedWhileDown && !unlocking
        pressed = false
        locked = tap && second
        armed = tap && !second && !armed
        if (armed) tappedAt = now
        unlocking = false
    }

    /** Une touche, un clic ou un défilement vient de s'en servir. */
    fun used() = states.values.forEach {
        it.armed = false
        it.tappedAt = null
        if (it.pressed) it.usedWhileDown = true
    }

    fun clear() = states.values.forEach {
        it.pressed = false; it.armed = false; it.locked = false; it.unlocking = false; it.tappedAt = null
    }

    private companion object {
        const val TAP_MS = 300L
        const val DOUBLE_MS = 300L
    }
}
