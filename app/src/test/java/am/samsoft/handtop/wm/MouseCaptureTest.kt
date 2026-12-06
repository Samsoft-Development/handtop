package am.samsoft.handtop.wm

import am.samsoft.handtop.wm.MouseCapture.Action.CAPTURE
import am.samsoft.handtop.wm.MouseCapture.Action.NONE
import am.samsoft.handtop.wm.MouseCapture.Action.RELEASE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MouseCaptureTest {

    private val c = MouseCapture()

    @Test fun lockOnFocusedWindowCaptures() {
        assertEquals(CAPTURE, c.lockRequested(true))
        assertTrue(c.captured)
    }

    @Test fun hotkeyReleasesAndIsSwallowed() {
        c.lockRequested(true)
        assertEquals(RELEASE, c.hotkey())
        assertFalse(c.captured)
    }

    @Test fun hotkeyWhileReleasedIsSwallowedAndDoesNothing() {
        c.lockRequested(true)
        c.hotkey()
        assertEquals(NONE, c.hotkey())
    }

    @Test fun hotkeyPassesThroughWithoutLock() {
        assertNull(c.hotkey())
    }

    @Test fun clickRecapturesWhileLockHolds() {
        c.lockRequested(true)
        c.hotkey()
        assertEquals(CAPTURE, c.clicked())
    }

    @Test fun focusLossReleasesThenClickRecaptures() {
        c.lockRequested(true)
        assertEquals(RELEASE, c.focusLost())
        assertEquals(CAPTURE, c.clicked())
    }

    @Test fun unlockByProgramReleasesForGood() {
        c.lockRequested(true)
        assertEquals(RELEASE, c.lockEnded())
        assertEquals(NONE, c.clicked())
    }

    @Test fun lockOnUnfocusedWindowWaitsForClick() {
        assertEquals(NONE, c.lockRequested(false))
        assertFalse(c.captured)
        assertEquals(CAPTURE, c.clicked())
    }

    @Test fun systemReleaseKeepsLockForClick() {
        c.lockRequested(true)
        c.systemReleased()
        assertFalse(c.captured)
        assertEquals(CAPTURE, c.clicked())
    }
}
