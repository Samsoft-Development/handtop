package org.handtop.desktop.shell.start

import android.content.res.Configuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartRulesTest {

    @Test
    fun hoverOpensOnlyWithoutQuery() {
        assertTrue(StartRules.hoverOpens(""))
        assertTrue(StartRules.hoverOpens("  "))
        assertFalse(StartRules.hoverOpens("fi"))
    }

    @Test
    fun shortMenuFitsItsContent() = assertEquals(100 + 4 * 40, StartRules.menuHeight(100, 4, 40, 900))

    @Test
    fun longMenuStopsAtTheTaskbar() = assertEquals(900, StartRules.menuHeight(100, 300, 40, 900))

    @Test
    fun searchTakesFocusOnlyWithAKeyboard() {
        assertTrue(StartRules.focusSearchOnOpen(Configuration.KEYBOARD_QWERTY, Configuration.HARDKEYBOARDHIDDEN_NO))
        assertFalse(StartRules.focusSearchOnOpen(Configuration.KEYBOARD_NOKEYS, Configuration.HARDKEYBOARDHIDDEN_YES))
        assertFalse(StartRules.focusSearchOnOpen(Configuration.KEYBOARD_QWERTY, Configuration.HARDKEYBOARDHIDDEN_YES))
    }

    @Test
    fun escapeClearsThenCloses() {
        assertEquals(EscapeResult.CLEAR_QUERY, StartRules.onEscape("fir"))
        assertEquals(EscapeResult.CLOSE, StartRules.onEscape(""))
    }

    @Test
    fun arrowsSwitchColumnsOnlyWithoutText() {
        assertEquals(Arrow.SWITCH_COLUMN, StartRules.horizontalArrow("", 0, left = true, inSections = false))
        assertEquals(Arrow.IGNORE, StartRules.horizontalArrow("", 0, left = true, inSections = true))
        assertEquals(Arrow.SWITCH_COLUMN, StartRules.horizontalArrow("", 0, left = false, inSections = true))
        assertEquals(Arrow.IGNORE, StartRules.horizontalArrow("", 0, left = false, inSections = false))
    }

    @Test
    fun arrowsMoveTheCursorButNeverLeaveTheSearch() {
        assertEquals(Arrow.MOVE_CURSOR, StartRules.horizontalArrow("abc", 3, left = true, inSections = false))
        assertEquals(Arrow.IGNORE, StartRules.horizontalArrow("abc", 3, left = false, inSections = false))
        assertEquals(Arrow.IGNORE, StartRules.horizontalArrow("abc", 0, left = true, inSections = false))
        assertEquals(Arrow.MOVE_CURSOR, StartRules.horizontalArrow("abc", 1, left = false, inSections = false))
    }

    @Test
    fun highlightFollowsItsProgram() {
        assertEquals(2, StartRules.highlightAfter("linux:b", listOf("linux:x", null, "linux:b")))
        assertEquals(-1, StartRules.highlightAfter("linux:gone", listOf("linux:x", "linux:b")))
        assertEquals(-1, StartRules.highlightAfter(null, listOf("linux:x")))
    }

    @Test
    fun compactMenuSitsAboveTheKeyboard() {
        // Window bottom 2000, keyboard from 1200 up, room from 100, gaps of 10: 810 above the bottom, 1080 tall.
        assertEquals(810 to 1080, StartRules.aboveKeyboard(2000, 1200, 100, 10, 120))
        // A taller keyboard (a suggestion strip): the menu moves up and shrinks.
        assertEquals(910 to 980, StartRules.aboveKeyboard(2000, 1100, 100, 10, 120))
        // Hardly any room: never smaller than the minimum.
        assertEquals(1960 to 120, StartRules.aboveKeyboard(2000, 50, 100, 10, 120))
    }

    @Test
    fun portraitStartIsAtMostTwoThirdsOfTheScreen() {
        assertEquals(2000, StartRules.portraitHeight(2900, 3000))
        assertEquals(1500, StartRules.portraitHeight(1500, 3000))
    }
}
