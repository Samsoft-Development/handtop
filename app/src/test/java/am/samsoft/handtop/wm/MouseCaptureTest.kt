package am.samsoft.handtop.wm

import am.samsoft.handtop.wm.MouseCapture.Action.ACTIVATE
import am.samsoft.handtop.wm.MouseCapture.Action.CAPTURE
import am.samsoft.handtop.wm.MouseCapture.Action.DEACTIVATE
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

    @Test fun androidGrantingTheCaptureActivatesTheLock() {
        assertEquals(CAPTURE, c.lockRequested(true))
        assertEquals(NONE, c.asked(held = false))
        assertEquals(ACTIVATE, c.systemChanged(true))
    }

    @Test fun androidEndingTheCaptureKeepsLockForClick() {
        c.lockRequested(true)
        c.asked(held = false)
        c.systemChanged(true)
        assertEquals(DEACTIVATE, c.systemChanged(false))
        assertFalse(c.captured)
        assertEquals(CAPTURE, c.clicked())
    }

    @Test fun relockWhileAndroidStillHoldsTheCaptureActivatesAtOnce() {
        // AssaultCube restarting its video mode: the window loses the focus for a moment, Wine
        // drops its lock and makes a new one. Release and request cancel out in Android, which
        // then reports nothing: the new lock was never activated and every click was lost.
        c.lockRequested(true)
        c.asked(held = false)
        c.systemChanged(true)
        assertEquals(RELEASE, c.focusLost())
        assertEquals(NONE, c.lockEnded())
        assertEquals(CAPTURE, c.lockRequested(true))
        assertEquals(ACTIVATE, c.asked(held = true))
        assertTrue(c.captured)
    }

    @Test fun releaseReportedAfterTheNewRequestAsksAgain() {
        c.lockRequested(true)
        c.asked(held = false)
        c.systemChanged(true)
        c.focusLost()
        c.lockEnded()
        c.lockRequested(true)
        c.asked(held = true)
        // Android reports the release that came before the new request. Android 8-11 dropped
        // that request (the window still held the capture then), so it is asked for again.
        assertEquals(CAPTURE, c.systemChanged(false))
        assertTrue(c.captured)
        c.asked(held = false)
        assertEquals(ACTIVATE, c.systemChanged(true))
    }

    @Test fun aRequestIsAskedForAgainOnlyOnce() {
        c.lockRequested(true)
        c.asked(held = true)
        assertEquals(CAPTURE, c.systemChanged(false))
        c.asked(held = false)
        assertEquals(NONE, c.systemChanged(false))
        assertEquals(DEACTIVATE, c.settle(held = false))
        assertFalse(c.captured)
    }

    @Test fun eachNewRequestMayBeAskedForAgain() {
        repeat(2) {
            c.lockEnded()
            c.lockRequested(true)
            c.asked(held = true)
            assertEquals(CAPTURE, c.systemChanged(false))
            c.asked(held = false)
            assertEquals(ACTIVATE, c.systemChanged(true))
        }
    }

    @Test fun noAnswerAfterAskingIsSettledByTheCheck() {
        c.lockRequested(true)
        c.asked(held = false)
        assertEquals(DEACTIVATE, c.settle(held = false))
        assertFalse(c.captured)
        assertEquals(CAPTURE, c.clicked())
    }

    @Test fun androidEndingTheCaptureAfterTheCheckIsNotIgnored() {
        c.lockRequested(true)
        c.asked(held = true)
        assertEquals(ACTIVATE, c.settle(held = true))
        assertEquals(DEACTIVATE, c.systemChanged(false))
        assertFalse(c.captured)
    }

    @Test fun captureNobodyWantsIsGivenBack() {
        assertEquals(RELEASE, c.systemChanged(true))
        c.lockRequested(true)
        c.hotkey()
        assertEquals(RELEASE, c.systemChanged(true))
    }
}
