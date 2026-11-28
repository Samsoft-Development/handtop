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
}
