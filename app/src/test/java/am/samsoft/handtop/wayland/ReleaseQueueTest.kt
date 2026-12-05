package am.samsoft.handtop.wayland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseQueueTest {

    private val q = ReleaseQueue<String>()
    private val A = "A"
    private val B = "B"
    private val C = "C"

    @Test fun replacedBufferWaitsTwoFrames() {
        q.shown(A, 0)
        q.shown(B, 1)
        assertEquals(emptyList<String>(), q.frameDrawn())
        assertEquals(listOf(A), q.frameDrawn())
    }

    @Test fun currentBufferIsNeverReleased() {
        q.shown(A, 0)
        repeat(5) { assertTrue(q.frameDrawn().isEmpty()) }
    }

    @Test fun twoCommitsInOneFrameBothWait() {
        q.shown(A, 0)
        q.shown(B, 0)
        q.shown(C, 0)
        q.frameDrawn()
        assertEquals(listOf(A, B), q.frameDrawn())
    }

    @Test fun reattachedBufferStopsWaiting() {
        q.shown(A, 0)
        q.shown(B, 0)
        q.shown(A, 0)
        q.frameDrawn()
        assertEquals(listOf(B), q.frameDrawn())
    }

    @Test fun expiredReleasesWithoutFrames() {
        q.shown(A, 0)
        q.shown(B, 10)
        assertTrue(q.expired(109).isEmpty())
        assertEquals(listOf(A), q.expired(110))
    }

    @Test fun forgottenBufferIsNotReleased() {
        q.shown(A, 0)
        q.shown(B, 0)
        q.forget(A)
        q.frameDrawn()
        assertTrue(q.frameDrawn().isEmpty())
    }

    @Test fun clearReturnsWaitingAndCurrent() {
        q.shown(A, 0)
        q.shown(B, 0)
        assertEquals(setOf(A, B), q.clear().toSet())
    }
}
