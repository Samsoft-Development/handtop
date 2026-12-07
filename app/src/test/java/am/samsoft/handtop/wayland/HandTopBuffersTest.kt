package am.samsoft.handtop.wayland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandTopBuffersTest {

    private fun ints(w: EventWriter): List<Int> = (0 until w.size / 4).map { i ->
        (w.bytes[i * 4].toInt() and 0xff) or
            ((w.bytes[i * 4 + 1].toInt() and 0xff) shl 8) or
            ((w.bytes[i * 4 + 2].toInt() and 0xff) shl 16) or
            ((w.bytes[i * 4 + 3].toInt() and 0xff) shl 24)
    }

    @Test fun readyEventCarriesBufferStrideOffsetAndFd() {
        val w = EventWriter()
        HandTopBuffersEvents.ready(w, bufferId = 7, fd = 42, strideBytes = 5120, offset = 0)
        w.finish(3, 0)
        assertEquals(listOf(3, (20 shl 16) or 0, 7, 5120, 0), ints(w))
        assertEquals(listOf(42), w.fds)
    }

    @Test fun failedEventNamesTheBuffer() {
        val w = EventWriter()
        HandTopBuffersEvents.failed(w, bufferId = 7)
        w.finish(3, 1)
        assertEquals(listOf(3, (12 shl 16) or 1, 7), ints(w))
        assertTrue(w.fds.isEmpty())
    }
}
