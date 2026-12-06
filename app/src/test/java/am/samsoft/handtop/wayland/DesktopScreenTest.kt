package am.samsoft.handtop.wayland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DesktopScreenTest {

    @Test fun deXWindowIsItsContentBelowTheCaption() {
        // DeX: the display metrics said 1920x1024 (with the window's caption), the desktop is 986 tall.
        assertEquals(1920 to 986, DesktopScreen.size(1920, 986, 0, 0, 0, 0))
    }

    @Test fun systemBarsAreNotPartOfTheDesktop() {
        assertEquals(3000 to 1340, DesktopScreen.size(3120, 1440, 0, 100, 120, 0))
    }

    @Test fun notLaidOutYet() {
        assertNull(DesktopScreen.size(0, 0, 0, 0, 0, 0))
        assertNull(DesktopScreen.size(1920, 986, 0, 990, 0, 0))
    }
}
