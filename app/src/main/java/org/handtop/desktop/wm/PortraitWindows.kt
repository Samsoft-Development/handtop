package org.handtop.desktop.wm

/**
 * Windows in portrait mode on a phone's screen ("like a phone"): every window full screen. On
 * entering, each window keeps the mode it had; on leaving it gets that mode back.
 */
object PortraitWindows {

    /** A window's mode after portrait mode: the one it had before, or normal for a window opened in portrait. */
    fun modeAfter(remembered: DesktopWindow.Mode?): DesktopWindow.Mode = remembered ?: DesktopWindow.Mode.NORMAL
}
