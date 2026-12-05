package am.samsoft.handtop.wm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HelperWindowsTest {

    @Test
    fun anUntitledSmallWindowOfTheProgramBeingTypedInIsAHelper() {
        // Notepad++'s word list under Wine: an untitled 532 x 22 toplevel while Notepad++ has the keys.
        assertTrue(HelperWindows.isHelper(title = "", clientHasKeyboard = true, height = 22, desktopHeight = 900))
    }

    @Test
    fun aTitledWindowIsNoHelper() {
        // A dialog (Find, Open) has a title and takes the keyboard as usual.
        assertFalse(HelperWindows.isHelper(title = "Find", clientHasKeyboard = true, height = 300, desktopHeight = 900))
    }

    @Test
    fun anotherProgramsWindowIsNoHelper() {
        // A program's first window opens while another program has the keyboard: it takes it.
        assertFalse(HelperWindows.isHelper(title = "", clientHasKeyboard = false, height = 22, desktopHeight = 900))
    }

    @Test
    fun aBigUntitledWindowIsNoHelper() {
        // A game's untitled main window must still get the keyboard.
        assertFalse(HelperWindows.isHelper(title = "", clientHasKeyboard = true, height = 600, desktopHeight = 900))
    }

    @Test
    fun helperOpensUnderTheCaret() {
        // Caret at x 300, from y 200 to 216: the list's top left corner is just under it.
        assertEquals(300 to 216, HelperWindows.underCaret(300, 200, 216, 532, 22, 1600, 900))
    }

    @Test
    fun helperWithNoRoomBelowOpensAboveTheCaret() {
        assertEquals(300 to 680, HelperWindows.underCaret(300, 880, 896, 532, 200, 1600, 900))
    }

    @Test
    fun helperStaysOnTheDesktop() {
        // Caret near the right edge: the list slides left so all of it shows.
        assertEquals(1068 to 216, HelperWindows.underCaret(1500, 200, 216, 532, 22, 1600, 900))
        // Taller than the room above and below: from the top edge.
        assertEquals(0 to 0, HelperWindows.underCaret(0, 400, 416, 100, 1000, 1600, 900))
    }

    @Test
    fun helperIsRaisedAsHighAsTheActiveWindow() {
        // Android draws a higher elevation on top: lower, the list hid under Notepad++ (active).
        assertTrue(HelperWindows.raised(active = false, helper = true))
        assertTrue(HelperWindows.raised(active = true, helper = false))
        assertFalse(HelperWindows.raised(active = false, helper = false))
    }
}
