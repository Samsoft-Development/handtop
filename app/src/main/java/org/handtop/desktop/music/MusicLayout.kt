package org.handtop.desktop.music

/** How much of the Music window fits: the "Now playing" panel goes first, then the sidebar. */
object MusicLayout {

    /** From this width (dp) the "Now playing" panel shows on the right. */
    const val PANEL_MIN_DP = 860

    /** From this width (dp) the sidebar shows on the left (as in Files). */
    const val SIDEBAR_MIN_DP = 520

    enum class Mode { FULL, NO_PANEL, NARROW }

    fun mode(widthDp: Int): Mode = when {
        widthDp >= PANEL_MIN_DP -> Mode.FULL
        widthDp >= SIDEBAR_MIN_DP -> Mode.NO_PANEL
        else -> Mode.NARROW
    }
}
