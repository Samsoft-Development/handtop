package org.handtop.desktop.shell.start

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
}
