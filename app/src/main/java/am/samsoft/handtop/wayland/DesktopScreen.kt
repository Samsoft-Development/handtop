package am.samsoft.handtop.wayland

/**
 * The screen HandTop gives programs (wl_output, the X screen): its desktop, which a full screen
 * window covers, so a program sized for the screen fits it. Android's display metrics can be
 * bigger: in a DeX window they include the window's caption (1920x1024 against a 1920x986
 * desktop). Wine sizes a full screen game for the screen, and on the smaller desktop it showed
 * only a corner of it (Quake III's 640x480, stretched by Wine to 1366x1024, as 363x480).
 */
object DesktopScreen {

    /**
     * The desktop in the activity's root view of [rootW] x [rootH] pixels without the system
     * bars (the on-screen keyboard does not count: it comes and goes); null before the layout.
     */
    fun size(rootW: Int, rootH: Int, barsLeft: Int, barsTop: Int, barsRight: Int, barsBottom: Int): Pair<Int, Int>? {
        val w = rootW - barsLeft - barsRight
        val h = rootH - barsTop - barsBottom
        return if (w > 0 && h > 0) w to h else null
    }
}
