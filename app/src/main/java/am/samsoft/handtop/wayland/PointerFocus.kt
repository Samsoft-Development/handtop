package am.samsoft.handtop.wayland

/**
 * The surface the pointer is on. While a lock holds the pointer (a game's mouse look) it stays
 * on that surface, whatever Android reports, until the surface is gone.
 */
class PointerFocus<S : Any> {
    var surface: S? = null
        private set

    /** A lock holds the pointer on [surface]. */
    var held = false

    /** The pointer is over [target] now. */
    fun enter(target: S) {
        surface = target
    }

    /**
     * The pointer leaves: returns the surface it was on, or null if it was on none or a lock
     * holds it. A locked pointer does not leave: on Android 8-11 the window's hover exit can
     * arrive after the capture began, and the game's mouse look would go with the pointer.
     */
    fun leave(): S? {
        if (held) return null
        return surface.also { surface = null }
    }

    /** [destroyed] is gone: the pointer is on no surface if it was on that one. */
    fun gone(destroyed: S) {
        if (surface === destroyed) surface = null
    }
}
