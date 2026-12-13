package am.samsoft.handtop.wayland

/**
 * What an xdg_toplevel's `set_fullscreen` means, decided at the next commit (or soon after the
 * request) from the window's geometry. Wine treats any window that is not maximized and covers
 * its screen as full screen, and on Wayland it has no work area without the taskbar. So an
 * ordinary framed Windows window as big as the desktop (Office) asks for full screen too. Such a
 * window hangs over every edge of the screen by its frame; a game's full-screen surface does not.
 */
object FullscreenRequest {

    enum class Outcome {
        /** The program's own full screen: the taskbar hides. */
        FULLSCREEN,
        /** A framed window larger than the screen: maximized into the desktop's work area. */
        MAXIMIZE,
        /** No geometry yet: decide at a later commit. */
        WAIT,
    }

    /** All values in pixels. An unknown screen (0) gives full screen, as before this rule. */
    fun resolve(width: Int, height: Int, screenWidth: Int, screenHeight: Int): Outcome = when {
        width <= 0 || height <= 0 -> Outcome.WAIT
        screenWidth > 0 && screenHeight > 0 && width > screenWidth && height > screenHeight -> Outcome.MAXIMIZE
        else -> Outcome.FULLSCREEN
    }

    /**
     * How long a request waits for a commit before it is decided anyway, in milliseconds. Wine
     * sends the request, its window geometry and a commit together; GTK and Qt send only the
     * request and draw nothing until HandTop answers it.
     */
    const val LATE_MS = 250L

    /**
     * A `set_fullscreen` waiting for the commit that decides it, or for [LATE_MS] without one.
     * [later] runs a task on the main thread after a delay.
     */
    class Pending(private val later: (delayMs: Long, task: () -> Unit) -> Unit) {
        var pending = false
            private set

        /** Counts requests, so a timer only decides the request that started it. */
        private var requests = 0

        /** [decideLate] runs after [LATE_MS] if no commit has decided the request by then. */
        fun request(decideLate: () -> Unit) {
            pending = true
            val request = ++requests
            later(LATE_MS) { if (pending && request == requests) decideLate() }
        }

        /** `unset_fullscreen`: a request not decided yet is dropped. */
        fun cancel() {
            pending = false
        }

        /**
         * At a commit (or [LATE_MS] after the request), with the screen size of that moment: the
         * outcome, after which nothing is pending; null when nothing is pending or the window has
         * no geometry yet.
         */
        fun decide(width: Int, height: Int, screenWidth: Int, screenHeight: Int): Outcome? {
            if (!pending) return null
            val outcome = resolve(width, height, screenWidth, screenHeight)
            if (outcome == Outcome.WAIT) return null
            pending = false
            return outcome
        }
    }
}
