package org.handtop.desktop.shell.start

import android.content.res.Configuration

/** What Esc does in the Start menu. */
enum class EscapeResult { CLEAR_QUERY, CLOSE }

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
}
