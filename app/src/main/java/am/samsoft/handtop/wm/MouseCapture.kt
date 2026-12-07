package am.samsoft.handtop.wm

/**
 * Whether a window holds the mouse for a game (Android pointer capture): the cursor is hidden
 * and the game gets the mouse's movements, not its position. A program asks for it with a
 * pointer lock; Ctrl+Alt+G, another window or HandTop going away gives the mouse back, and a
 * click into the window takes it again while the program still holds its lock.
 */
class MouseCapture {

    enum class Action {
        NONE,
        /** Ask Android for the capture. */
        CAPTURE,
        /** Give the capture back; the lock stops being active. */
        RELEASE,
        /** Android holds the capture for the window: the program's lock becomes active. */
        ACTIVATE,
        /** Android ended the capture by itself; the lock stops being active. */
        DEACTIVATE,
    }

    /** The program holds a pointer lock. */
    private var locked = false

    /** The mouse is captured now. */
    var captured = false
        private set

    /** The capture was asked for and Android's answer is still to come. */
    private var asking = false

    /** This request was asked for a second time already. */
    private var askedAgain = false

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

    /**
     * HandTop asked Android for the capture; [held]: the window has it already. Android then
     * reports nothing (a release just asked for and this request cancel out, as when a game
     * drops its lock and makes a new one), so the lock becomes active at once.
     */
    fun asked(held: Boolean): Action {
        if (!captured) return Action.NONE
        asking = true
        return if (held) Action.ACTIVATE else Action.NONE
    }

    /** Android's capture changed (onPointerCaptureChange). */
    fun systemChanged(hasCapture: Boolean): Action {
        if (hasCapture) {
            asking = false
            return if (captured) Action.ACTIVATE else Action.RELEASE
        }
        if (!captured) return Action.NONE
        if (asking) {
            // The release asked for before the request. Android 12 and later answer the request
            // next; Android 8-11 dropped it while the window still held the capture, so ask
            // again (once: a second ask that fails is left to the check).
            if (askedAgain) return Action.NONE
            askedAgain = true
            return Action.CAPTURE
        }
        captured = false // the lock stays, so a click takes the mouse again
        return Action.DEACTIVATE
    }

    /** Some time after asking: whether Android gave the capture ([held]) decides. */
    fun settle(held: Boolean): Action {
        asking = false
        if (!captured) return Action.NONE
        if (held) return Action.ACTIVATE
        captured = false // Android ignored the request (the window had no focus): a click takes the mouse
        return Action.DEACTIVATE
    }

    private fun capture(): Action {
        if (captured) return Action.NONE
        captured = true
        askedAgain = false
        return Action.CAPTURE
    }

    private fun release(): Action {
        if (!captured) return Action.NONE
        captured = false
        asking = false
        return Action.RELEASE
    }
}
