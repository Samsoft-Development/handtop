package org.handtop.desktop.shell.start

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StartListsTest {

    private val defaults = listOf("builtin:linux_terminal", "builtin:android_terminal", "builtin:files", "builtin:music")

    @Test
    fun favoritesDefaultToHandTop() {
        assertEquals(defaults, StartLists.favoritesFromJson(null))
        assertEquals(defaults, StartLists.favoritesFromJson("garbage"))
        assertEquals(defaults, StartLists.DEFAULT_FAVORITES)
    }

    @Test
    fun emptyFavoritesStayEmpty() = assertTrue(StartLists.favoritesFromJson("[]").isEmpty())

    @Test
    fun pinAppendsOnce() = assertEquals(listOf("a", "b"), StartLists.pinned(StartLists.pinned(listOf("a"), "b"), "b"))

    @Test
    fun unpinRemoves() = assertEquals(listOf("a", "c"), StartLists.unpinned(listOf("a", "b", "c"), "b"))

    @Test
    fun recentIsNewestFirstWithoutRepeats() = assertEquals(listOf("y", "x"), StartLists.recorded(listOf("x", "y"), "y"))

    @Test
    fun recentKeepsTen() {
        var list = emptyList<String>()
        for (i in 1..12) list = StartLists.recorded(list, "linux:p$i")
        assertEquals(10, list.size)
        assertEquals("linux:p12", list.first())
        assertEquals("linux:p3", list.last())
    }

    @Test
    fun recentReadsBackOrNothing() {
        assertTrue(StartLists.recentFromJson(null).isEmpty())
        assertTrue(StartLists.recentFromJson("{oops").isEmpty())
        assertEquals(listOf("linux:a"), StartLists.recentFromJson(StartLists.toJson(listOf("linux:a"))))
    }

    @Test
    fun roundTrip() {
        val l = listOf("builtin:files", "linux:org.mozilla.firefox")
        assertEquals(l, StartLists.favoritesFromJson(StartLists.toJson(l)))
    }
}
