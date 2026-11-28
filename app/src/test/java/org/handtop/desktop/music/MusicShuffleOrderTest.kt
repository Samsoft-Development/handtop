package org.handtop.desktop.music

import androidx.media3.common.C
import androidx.media3.exoplayer.source.ShuffleOrder
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Random

class MusicShuffleOrderTest {

    private fun walk(o: ShuffleOrder): List<Int> {
        val out = ArrayList<Int>()
        var i = o.firstIndex
        while (i != C.INDEX_UNSET) {
            out += i
            i = o.getNextIndex(i)
        }
        return out
    }

    private val four = MusicShuffleOrder(intArrayOf(2, 0, 3, 1), Random(1))

    @Test
    fun shuffledStartsWithTheChosenTrackAndPlaysAll() {
        val o = MusicShuffleOrder.shuffled(10, first = 4, random = Random(7))
        val order = walk(o)
        assertEquals(4, order.first())
        assertEquals((0 until 10).toSet(), order.toSet())
        assertEquals(10, order.size)
        assertEquals(order.last(), o.lastIndex)
        assertEquals(order[order.size - 2], o.getPreviousIndex(order.last()))
    }

    @Test
    fun playNextGoesRightAfterTheTrackBefore() = assertEquals(listOf(3, 0, 1, 4, 2), walk(four.cloneAndInsert(1, 1)))

    @Test
    fun addToQueueGoesLast() = assertEquals(listOf(2, 0, 3, 1, 4, 5), walk(four.cloneAndInsert(4, 2)))

    @Test
    fun insertAtTheStartGoesFirst() = assertEquals(listOf(0, 3, 1, 4, 2), walk(four.cloneAndInsert(0, 1)))

    @Test
    fun removeKeepsTheOrder() = assertEquals(listOf(0, 1), walk(four.cloneAndRemove(1, 3)))

    @Test
    fun moveKeepsThePlayOrder() = assertEquals(listOf(1, 3, 2, 0), walk(four.cloneAndMove(0, 1, 3)))

    @Test
    fun aNewQueueIsShuffled() {
        val o = MusicShuffleOrder(IntArray(0), Random(3)).cloneAndInsert(0, 5)
        assertEquals((0 until 5).toSet(), walk(o).toSet())
        assertEquals(0, o.cloneAndClear().length)
    }
}
