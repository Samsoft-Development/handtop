package org.handtop.desktop.wm

import kotlin.math.max

/**
 * Windows in portrait mode on a phone's screen ("like a phone"): every window full screen. On
 * entering, each window keeps the mode it had; on leaving it gets that mode back.
 */
object PortraitWindows {

    /** A window's mode after portrait mode: the one it had before, or normal for a window opened in portrait. */
    fun modeAfter(remembered: DesktopWindow.Mode?): DesktopWindow.Mode = remembered ?: DesktopWindow.Mode.NORMAL

    /**
     * Whether a window stays maximized when its program asks ([wanted]) through its own title bar
     * (xdg_toplevel unset_maximized, X11 _NET_WM_STATE): in portrait mode it always does.
     */
    fun clientMaximized(portrait: Boolean, wanted: Boolean): Boolean = portrait || wanted

    /**
     * The top left of a [w] x [h] dialog centred over its parent's frame (or the area) after the
     * area became [aw] x [ah]: inside the area, never off its left or top edge.
     */
    fun centredOver(overLeft: Int, overTop: Int, overWidth: Int, overHeight: Int, w: Int, h: Int, aw: Int, ah: Int): Pair<Int, Int> =
        (overLeft + overWidth / 2 - w / 2).coerceIn(0, max(0, aw - w)) to
            (overTop + overHeight / 2 - h / 2).coerceIn(0, max(0, ah - h))
}
