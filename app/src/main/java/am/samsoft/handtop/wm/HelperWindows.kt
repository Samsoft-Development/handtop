package am.samsoft.handtop.wm

/**
 * Small windows a program shows beside the one being typed in: Wine maps Notepad++'s word
 * list (Scintilla's autocompletion, a popup with a resizing frame) as an untitled toplevel while
 * Notepad++ has the keyboard. Activated, it took the keyboard: Notepad++ lost the focus, closed
 * the list at once and the keys typed meanwhile went to it, so letters went missing. A helper
 * opens under the caret, without taking the keyboard and without a taskbar button.
 */
object HelperWindows {

    /**
     * A new window with no title, from the program that has the keyboard, at most half the
     * desktop's height (a big one is a real window, e.g. a game's).
     */
    fun isHelper(title: String, clientHasKeyboard: Boolean, height: Int, desktopHeight: Int) =
        title.isEmpty() && clientHasKeyboard && height * 2 <= desktopHeight

    /**
     * Where a helper of [width] x [height] goes: its top left corner under the caret (x
     * [caretLeft], from [caretTop] to [caretBottom]), above it when there is no room below,
     * always inside the [areaWidth] x [areaHeight] desktop.
     */
    fun underCaret(
        caretLeft: Int, caretTop: Int, caretBottom: Int,
        width: Int, height: Int,
        areaWidth: Int, areaHeight: Int,
    ): Pair<Int, Int> {
        val left = caretLeft.coerceIn(0, maxOf(0, areaWidth - width))
        val top = when {
            caretBottom + height <= areaHeight -> caretBottom
            caretTop - height >= 0 -> caretTop - height
            else -> 0
        }
        return left to top
    }

    /**
     * Whether a window gets the active window's elevation. Android draws the higher one on top,
     * whatever the order: a helper lower than the active window it opens over would hide under it.
     */
    fun raised(active: Boolean, helper: Boolean) = active || helper
}
