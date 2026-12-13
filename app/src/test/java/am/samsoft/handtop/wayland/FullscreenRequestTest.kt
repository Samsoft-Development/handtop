package am.samsoft.handtop.wayland

import am.samsoft.handtop.wayland.FullscreenRequest.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FullscreenRequestTest {

    @Test
    fun framedWindowLargerThanTheScreenIsMaximized() {
        // PowerPoint, from the trace: the desktop plus its frame on every side.
        assertEquals(Outcome.MAXIMIZE, FullscreenRequest.resolve(1928, 994, 1920, 986))
    }

    @Test
    fun gameAtScreenSizeGetsFullScreen() {
        assertEquals(Outcome.FULLSCREEN, FullscreenRequest.resolve(1920, 986, 1920, 986))
    }

    @Test
    fun smallerGameGetsFullScreen() {
        // A low resolution, scaled up by the viewport.
        assertEquals(Outcome.FULLSCREEN, FullscreenRequest.resolve(640, 480, 1920, 986))
    }

    @Test
    fun largerOnOneAxisOnlyGetsFullScreen() {
        assertEquals(Outcome.FULLSCREEN, FullscreenRequest.resolve(1928, 900, 1920, 986))
    }

    @Test
    fun noGeometryYetWaits() {
        assertEquals(Outcome.WAIT, FullscreenRequest.resolve(0, 0, 1920, 986))
    }

    @Test
    fun unknownScreenKeepsTheOldBehaviour() {
        assertEquals(Outcome.FULLSCREEN, FullscreenRequest.resolve(1928, 994, 0, 0))
    }

    @Test
    fun requestIsDecidedAtTheCommitWithTheScreenOfThatMoment() {
        val p = FullscreenRequest.Pending(later.schedule)
        p.request {}
        // The desktop grew (DeX window resized) between the request and the commit.
        assertEquals(Outcome.FULLSCREEN, p.decide(1928, 994, 2560, 1400))
        assertFalse(p.pending)
    }

    @Test
    fun windowWithoutGeometryStaysPending() {
        val p = FullscreenRequest.Pending(later.schedule)
        p.request {}
        assertNull(p.decide(0, 0, 1920, 986))
        assertTrue(p.pending)
        assertEquals(Outcome.MAXIMIZE, p.decide(1928, 994, 1920, 986))
    }

    @Test
    fun unsetBeforeTheCommitDropsTheRequest() {
        val p = FullscreenRequest.Pending(later.schedule)
        p.request {}
        p.cancel()
        assertNull(p.decide(1920, 986, 1920, 986))
    }

    @Test
    fun noRequestNothingToDecide() {
        assertNull(FullscreenRequest.Pending(later.schedule).decide(1920, 986, 1920, 986))
    }

    @Test
    fun requestWithoutACommitIsDecidedSoonAnyway() {
        // GTK and Qt send set_fullscreen and wait for the configure: they draw nothing before it.
        val p = FullscreenRequest.Pending(later.schedule)
        var decided = 0
        p.request { decided++ }
        assertEquals(listOf(FullscreenRequest.LATE_MS), later.delays)
        later.run(0)
        assertEquals(1, decided)
    }

    @Test
    fun requestDecidedAtTheCommitIsNotDecidedAgain() {
        val p = FullscreenRequest.Pending(later.schedule)
        var decided = 0
        p.request { decided++ }
        assertEquals(Outcome.FULLSCREEN, p.decide(800, 600, 1920, 986))
        later.run(0)
        assertEquals(0, decided)
    }

    @Test
    fun droppedRequestIsNotDecidedLater() {
        val p = FullscreenRequest.Pending(later.schedule)
        var decided = 0
        p.request { decided++ }
        p.cancel()
        later.run(0)
        assertEquals(0, decided)
    }

    @Test
    fun newRequestIsNotDecidedByAnOlderTimer() {
        val p = FullscreenRequest.Pending(later.schedule)
        var first = 0
        var second = 0
        p.request { first++ }
        p.cancel()
        p.request { second++ }
        later.run(0)
        assertEquals(0, first)
        assertEquals(0, second)
        later.run(1)
        assertEquals(1, second)
    }

    /** Tasks the tests run by hand instead of after a delay. */
    private class Later {
        private val tasks = ArrayList<() -> Unit>()
        val delays = ArrayList<Long>()
        val schedule: (Long, () -> Unit) -> Unit = { delay, task -> delays += delay; tasks += task }
        fun run(i: Int) = tasks[i]()
    }

    private val later = Later()
}
