package org.handtop.desktop.wm

import org.junit.Assert.assertEquals
import org.junit.Test

class PortraitWindowsTest {

    @Test
    fun leavingPortraitGivesBackTheModeBefore() {
        assertEquals(DesktopWindow.Mode.SNAP_LEFT, PortraitWindows.modeAfter(DesktopWindow.Mode.SNAP_LEFT))
        assertEquals(DesktopWindow.Mode.MAXIMIZED, PortraitWindows.modeAfter(DesktopWindow.Mode.MAXIMIZED))
    }

    @Test
    fun windowOpenedInPortraitBecomesNormal() = assertEquals(DesktopWindow.Mode.NORMAL, PortraitWindows.modeAfter(null))
}
