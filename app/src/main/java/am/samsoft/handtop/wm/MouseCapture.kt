package am.samsoft.handtop.wm

/**
 * Whether a window holds the mouse for a game (Android pointer capture): the cursor is hidden
 * and the game gets the mouse's movements, not its position. A program asks for it with a
 * pointer lock; Ctrl+Alt+G, another window or HandTop going away gives the mouse back, and a
 * click into the window takes it again while the program still holds its lock.
 */
class MouseCapture {

    enum class Action { NONE, CAPTURE, RELEASE }

    /** The program holds a pointer lock. */
    private var locked = false

    /** The mouse is captured now. */
    var captured = false
        private set

    /** The program locked the pointer; it is captured at once only in the focused window. */
    fun lockRequested(windowFocused: Boolean): Action {
        locked = true
        return if (windowFocused) capture() else Action.NONE
    }

    /** The program let go of its lock: the mouse comes back, and clicks no longer take it. */
    fun lockEnded(): Action {
        locked = false
        return release()
    }

    /** Ctrl+Alt+G. Null: no lock here, the key is not ours. */
    fun hotkey(): Action? = if (locked) release() else null

    /** The window lost the focus, was minimized, or HandTop went to the background. */
    fun focusLost(): Action = release()

    /** A click into the window: takes the mouse again while the program holds its lock. */
    fun clicked(): Action = if (locked) capture() else Action.NONE

    /** Android ended the capture by itself; the lock stays, so a click takes the mouse again. */
    fun systemReleased() {
        captured = false
    }

    private fun capture(): Action {
        if (captured) return Action.NONE
        captured = true
        return Action.CAPTURE
    }

    private fun release(): Action {
        if (!captured) return Action.NONE
        captured = false
        return Action.RELEASE
    }
}
