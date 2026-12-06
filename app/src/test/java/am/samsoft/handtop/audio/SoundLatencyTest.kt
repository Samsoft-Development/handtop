package am.samsoft.handtop.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class SoundLatencyTest {

    @Test
    fun pipeBytesBecomeMilliseconds() {
        // 48 kHz, 16-bit stereo: 192 bytes a millisecond.
        assertEquals(341, SoundLatency.pipeMs(65536))
        assertEquals(42, SoundLatency.pipeMs(8192))
        assertEquals(0, SoundLatency.pipeMs(0))
    }

    @Test
    fun framesNotPlayedYetAreTheTrackLatency() {
        assertEquals(50, SoundLatency.trackMs(4800, 2400, 0))
    }

    @Test
    fun framesPlayedSinceTheTimestampCountAsGone() {
        assertEquals(40, SoundLatency.trackMs(4800, 2400, 10_000_000))
    }

    @Test
    fun trackLatencyIsNeverNegative() {
        assertEquals(0, SoundLatency.trackMs(100, 200, 0))
    }

    @Test
    fun pipeHoldsAboutFortyMilliseconds() {
        assertEquals(8192, SoundLatency.PIPE_BYTES)
    }
}
