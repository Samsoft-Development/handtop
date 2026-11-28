package org.handtop.desktop.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavedQueueTest {

    @Test
    fun queueRoundTrip() {
        val q = SavedQueue(listOf("content://media/external/audio/media/5", "file:///storage/emulated/0/Music/Кино.mp3"), 1, 1234, true, 2)
        assertEquals(q, SavedQueue.fromJson(q.toJson()))
    }

    @Test
    fun keepDropsMissingAndFollowsCurrent() {
        val q = SavedQueue(listOf("a", "b", "c"), index = 1, positionMs = 5000, shuffle = false, repeat = 0)
        assertEquals(SavedQueue(listOf("a", "c"), 1, 0, false, 0), q.keep { it != "b" })
        assertEquals(SavedQueue(listOf("b", "c"), 0, 5000, false, 0), q.keep { it != "a" })
    }

    @Test
    fun keepFallsBackToTheLastWhenNothingFollows() {
        val q = SavedQueue(listOf("a", "b", "c"), index = 2, positionMs = 5000, shuffle = true, repeat = 1)
        assertEquals(SavedQueue(listOf("a", "b"), 1, 0, true, 1), q.keep { it != "c" })
    }

    @Test
    fun positionRecordAppliesOnlyToTheSameItem() {
        val q = SavedQueue(listOf("a", "b", "c"), 0, 0, false, 0)
        assertEquals(SavedQueue(listOf("a", "b", "c"), 1, 7000, false, 0), q.at("b", 1, 7000))
        assertEquals(q, q.at("x", 1, 7000))
        assertEquals(q, q.at("b", 5, 7000))
    }

    @Test
    fun keepEmptyIsNull() = assertNull(SavedQueue(listOf("a"), 0, 0, false, 0).keep { false })

    @Test
    fun garbageQueueIsNull() {
        assertNull(SavedQueue.fromJson("[1,2"))
        assertNull(SavedQueue.fromJson(null))
        assertNull(SavedQueue.fromJson("""{"uris":[],"index":0}"""))
    }

    @Test
    fun indexOutOfRangeIsClamped() =
        assertEquals(1, SavedQueue.fromJson("""{"uris":["a","b"],"index":7,"position":0,"shuffle":false,"repeat":0}""")!!.index)
}
