package org.handtop.desktop.wm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PortraitWindowsTest {

    @Test
    fun leavingPortraitGivesBackTheModeBefore() {
        assertEquals(DesktopWindow.Mode.SNAP_LEFT, PortraitWindows.modeAfter(DesktopWindow.Mode.SNAP_LEFT))
        assertEquals(DesktopWindow.Mode.MAXIMIZED, PortraitWindows.modeAfter(DesktopWindow.Mode.MAXIMIZED))
    }

    @Test
    fun windowOpenedInPortraitBecomesNormal() = assertEquals(DesktopWindow.Mode.NORMAL, PortraitWindows.modeAfter(null))

    @Test
    fun aProgramCannotUnmaximizeInPortrait() {
        // A Linux program's own title bar (unset_maximized, _NET_WM_STATE): refused in portrait mode.
        assertTrue(PortraitWindows.clientMaximized(portrait = true, wanted = false))
        assertFalse(PortraitWindows.clientMaximized(portrait = false, wanted = false))
        assertTrue(PortraitWindows.clientMaximized(portrait = false, wanted = true))
    }

    @Test
    fun dialogIsCentredOverItsParentAfterATurn() {
        // Portrait area 549 wide: a 400 x 300 dialog over its full-screen parent.
        assertEquals(74 to 400, PortraitWindows.centredOver(0, 0, 549, 1100, 400, 300, 549, 1100))
        // Wider than the area: from its left edge, never off to the left.
        assertEquals(0 to 0, PortraitWindows.centredOver(0, 0, 549, 1100, 700, 1200, 549, 1100))
    }
}
