package org.handtop.desktop.music

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder
import java.util.Random

/**
 * The order of a shuffled queue ([order] holds queue positions in play order). Unlike Media3's
 * default, tracks added later keep a place people expect: "Play next" right after the track
 * before them in the queue, "Add to queue" at the very end; and [shuffled] starts with the track
 * picked, so nothing before it is skipped.
 */
@UnstableApi
class MusicShuffleOrder(private val order: IntArray, private val random: Random) : ShuffleOrder {

    /** Where each queue position is in [order]. */
    private val place = IntArray(order.size).also { for (i in order.indices) it[order[i]] = i }

    override fun getLength() = order.size

    override fun getNextIndex(index: Int): Int {
        val p = place[index] + 1
        return if (p < order.size) order[p] else C.INDEX_UNSET
    }

    override fun getPreviousIndex(index: Int): Int {
        val p = place[index] - 1
        return if (p >= 0) order[p] else C.INDEX_UNSET
    }

    override fun getLastIndex() = if (order.isEmpty()) C.INDEX_UNSET else order[order.size - 1]

    override fun getFirstIndex() = if (order.isEmpty()) C.INDEX_UNSET else order[0]

    override fun cloneAndInsert(insertionIndex: Int, insertionCount: Int): ShuffleOrder {
        if (order.isEmpty()) return shuffled(insertionCount, C.INDEX_UNSET, random)
        val list = order.mapTo(ArrayList(order.size + insertionCount)) { if (it >= insertionIndex) it + insertionCount else it }
        val added = (insertionIndex until insertionIndex + insertionCount).toList()
        val at = when {
            insertionIndex >= order.size -> list.size
            insertionIndex == 0 -> 0
            else -> list.indexOf(insertionIndex - 1) + 1
        }
        list.addAll(at, added)
        return MusicShuffleOrder(list.toIntArray(), random)
    }

    override fun cloneAndRemove(indexFrom: Int, indexToExclusive: Int): ShuffleOrder {
        val count = indexToExclusive - indexFrom
        val kept = order.filter { it < indexFrom || it >= indexToExclusive }.map { if (it >= indexToExclusive) it - count else it }
        return MusicShuffleOrder(kept.toIntArray(), random)
    }

    /** Moving tracks in the queue renumbers them; the play order stays. */
    override fun cloneAndMove(indexFrom: Int, indexToExclusive: Int, newIndexFrom: Int): ShuffleOrder {
        val rest = (0 until order.size).filter { it < indexFrom || it >= indexToExclusive }
        val moved = rest.take(newIndexFrom) + (indexFrom until indexToExclusive) + rest.drop(newIndexFrom)
        val renumber = IntArray(order.size).also { for ((newIndex, old) in moved.withIndex()) it[old] = newIndex }
        return MusicShuffleOrder(IntArray(order.size) { renumber[order[it]] }, random)
    }

    override fun cloneAndClear(): ShuffleOrder = MusicShuffleOrder(IntArray(0), random)

    companion object {
        /** A random order of [length] tracks that starts with [first] (none: [C.INDEX_UNSET]). */
        fun shuffled(length: Int, first: Int, random: Random = Random()): MusicShuffleOrder {
            val order = IntArray(length) { it }
            for (i in length - 1 downTo 1) {
                val j = random.nextInt(i + 1)
                val t = order[i]
                order[i] = order[j]
                order[j] = t
            }
            if (first in 0 until length) {
                val at = order.indexOf(first)
                order[at] = order[0]
                order[0] = first
            }
            return MusicShuffleOrder(order, random)
        }
    }
}
