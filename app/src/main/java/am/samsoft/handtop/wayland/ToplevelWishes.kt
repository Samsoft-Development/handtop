package am.samsoft.handtop.wayland

/**
 * How an xdg toplevel shows each time HandTop puts it on the desktop. At its first map: what the
 * program asked for, also before its window showed (Word asks to be maximized at every start).
 * When the desktop is re-created (theme, interface scale, DeX): how the window was, so what the
 * user did to it since (restore, maximize) stays.
 */
class ToplevelWishes {

    data class Show(val fullscreen: Boolean, val maximized: Boolean)

    /** set_maximized / unset_maximized. */
    private var askedMaximized = false
    /** A set_fullscreen that [FullscreenRequest] turned into maximized. */
    private var fullscreenMaximized = false
    /** A set_fullscreen that [FullscreenRequest] left full screen. */
    private var askedFullscreen = false

    /** The last state HandTop told the window; null until it has shown it. */
    private var sent: Show? = null

    val wantsFullscreen get() = askedFullscreen
    val wantsMaximized get() = askedMaximized || fullscreenMaximized

    fun maximize(on: Boolean) {
        askedMaximized = on
        if (!on) fullscreenMaximized = false
    }

    fun fullscreenDecided(outcome: FullscreenRequest.Outcome) {
        when (outcome) {
            FullscreenRequest.Outcome.FULLSCREEN -> askedFullscreen = true
            FullscreenRequest.Outcome.MAXIMIZE -> fullscreenMaximized = true
            FullscreenRequest.Outcome.WAIT -> {}
        }
    }

    /** unset_fullscreen: also undoes a maximize that came from full screen, not one asked for. */
    fun unsetFullscreen() {
        askedFullscreen = false
        fullscreenMaximized = false
    }

    /** HandTop sent the window this state (a configure). */
    fun sent(maximized: Boolean, fullscreen: Boolean) {
        sent = Show(fullscreen, maximized)
    }

    /** [restoring]: the desktop is re-created; a window it never showed keeps what it asked for. */
    fun showAs(restoring: Boolean): Show =
        sent?.takeIf { restoring } ?: Show(wantsFullscreen, wantsMaximized)
}
