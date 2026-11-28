package org.handtop.desktop.shell.start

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
}
