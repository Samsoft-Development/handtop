package am.samsoft.handtop.wayland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseQueueTest {

    private val q = ReleaseQueue<String>()
    private val A = "A"
    private val B = "B"
    private val C = "C"

    @Test fun drawnBufferWaitsTwoFrames() {
        q.shown(A, 0)
        q.drawn()
        assertEquals(emptyList<String>(), q.shown(B, 1))
        assertEquals(emptyList<String>(), q.frameDrawn())
        assertEquals(listOf(A), q.frameDrawn())
    }

    @Test fun bufferReplacedBeforeAnyDrawGoesBackAtOnce() {
        q.shown(A, 0)
        assertEquals(listOf(A), q.shown(B, 0))
        assertFalse(q.waiting)
    }

    @Test fun currentBufferIsNeverReleased() {
        q.shown(A, 0)
        q.drawn()
        repeat(5) { assertTrue(q.frameDrawn().isEmpty()) }
    }

    @Test fun manyCommitsInOneFrameOnlyTheDrawnOneWaits() {
        q.shown(A, 0)
        q.drawn()
        assertEquals(emptyList<String>(), q.shown(B, 0))
        assertEquals(listOf(B), q.shown(C, 0))
        q.frameDrawn()
        assertEquals(listOf(A), q.frameDrawn())
    }

    @Test fun reattachedBufferStopsWaiting() {
        q.shown(A, 0)
        q.drawn()
        q.shown(B, 0)
        q.drawn()
        q.shown(A, 0)
        q.frameDrawn()
        assertEquals(listOf(B), q.frameDrawn())
    }

    @Test fun reattachedWaitingBufferCountsAsDrawn() {
        q.shown(A, 0)
        q.drawn()
        q.shown(B, 0)
        q.shown(A, 0) // Android may still read A: it must wait again when replaced
        assertEquals(emptyList<String>(), q.shown(C, 0))
        q.frameDrawn()
        assertEquals(listOf(A), q.frameDrawn())
    }

    @Test fun expiredReleasesWithoutFrames() {
        q.shown(A, 0)
        q.drawn()
        q.shown(B, 10)
        assertTrue(q.expired(109).isEmpty())
        assertEquals(listOf(A), q.expired(110))
    }

    @Test fun forgottenBufferIsNotReleased() {
        q.shown(A, 0)
        q.drawn()
        q.shown(B, 0)
        q.forget(A)
        q.frameDrawn()
        assertTrue(q.frameDrawn().isEmpty())
    }

    @Test fun clearReturnsWaitingAndCurrent() {
        q.shown(A, 0)
        q.drawn()
        q.shown(B, 0)
        assertEquals(setOf(A, B), q.clear().toSet())
    }

    @Test fun handBackSendsTheReleasesAtOnce() {
        val log = ArrayList<String>()
        handBack(listOf(A, B), release = { log += "release $it" }, flush = { log += "flush" })
        assertEquals(listOf("release A", "release B", "flush"), log)
    }

    @Test fun handBackWithNothingSendsNothing() {
        val log = ArrayList<String>()
        handBack(emptyList<String>(), release = { log += "release $it" }, flush = { log += "flush" })
        assertTrue(log.isEmpty())
    }
}
