package org.handtop.desktop.shell.start

import android.content.res.Configuration

/** What Esc does in the Start menu. */
enum class EscapeResult { CLEAR_QUERY, CLOSE }

/** What the left or right arrow does in the Start menu. */
enum class Arrow { SWITCH_COLUMN, MOVE_CURSOR, IGNORE }

/** The Start menu's small decisions, pure so they can be tested. */
object StartRules {

    /** A mouse resting on a section opens it only while nothing is being searched (it would wipe the search). */
    fun hoverOpens(query: CharSequence): Boolean = query.isBlank()

    /**
     * The menu's height: everything but the lists ([chromePx]) plus the tallest list
     * ([tallestRows] rows of [rowPx]), no taller than the room above the taskbar.
     */
    fun menuHeight(chromePx: Int, tallestRows: Int, rowPx: Int, availablePx: Int): Int =
        minOf(chromePx + tallestRows * rowPx, availablePx)

    /**
     * The search box takes the focus when the menu opens only with a keyboard at hand (DeX, or a
     * keyboard on the phone): typing goes straight in. Without one nothing is focused, so the
     * on-screen keyboard does not pop up by itself.
     */
    fun focusSearchOnOpen(keyboard: Int, hardKeyboardHidden: Int): Boolean =
        keyboard == Configuration.KEYBOARD_QWERTY && hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO

    /** Esc first clears what was typed, then closes the menu. */
    fun onEscape(query: CharSequence): EscapeResult = if (query.isNotEmpty()) EscapeResult.CLEAR_QUERY else EscapeResult.CLOSE

    /**
     * The left or right arrow: between the columns while nothing is typed (left from the programs,
     * right from the sections); with text it moves the cursor, and at either end it does nothing:
     * the focus never leaves the search box (typing would then go nowhere).
     */
    fun horizontalArrow(query: CharSequence, cursor: Int, left: Boolean, inSections: Boolean): Arrow = when {
        query.isEmpty() -> if (left != inSections) Arrow.SWITCH_COLUMN else Arrow.IGNORE
        left -> if (cursor > 0) Arrow.MOVE_CURSOR else Arrow.IGNORE
        else -> if (cursor < query.length) Arrow.MOVE_CURSOR else Arrow.IGNORE
    }

    /** Where the highlighted program ([oldKey]) is in the new right column ([keys], null for a hint line), or -1. */
    fun highlightAfter(oldKey: String?, keys: List<String?>): Int = if (oldKey == null) -1 else keys.indexOf(oldKey)

    /**
     * The menu while the on-screen keyboard is up: how far above the window's bottom
     * ([windowBottomPx]) and how tall, to sit between the top of the room ([topPx]) and the
     * keyboard's top ([keyboardTopPx]), [gapPx] from each, never under [minHeightPx].
     */
    fun aboveKeyboard(windowBottomPx: Int, keyboardTopPx: Int, topPx: Int, gapPx: Int, minHeightPx: Int): Pair<Int, Int> =
        (windowBottomPx - keyboardTopPx + gapPx) to maxOf(keyboardTopPx - gapPx - (topPx + gapPx), minHeightPx)

    /** In portrait mode the menu is at most two thirds of the screen high: its top stays in a thumb's reach. */
    fun portraitHeight(availablePx: Int, screenHeightPx: Int): Int = minOf(availablePx, screenHeightPx * 2 / 3)
}
