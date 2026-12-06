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

    @Test
    fun theTrackStartsWithFortyMilliseconds() {
        assertEquals(1920, SoundLatency.TRACK_FRAMES)
    }

    @Test
    fun anUnderrunGrowsTheTrackByTwentyMilliseconds() {
        assertEquals(2880, SoundLatency.grownTrackFrames(current = 1920, capacity = 9600))
    }

    @Test
    fun theTrackGrowsAtMostToItsCapacity() {
        assertEquals(4096, SoundLatency.grownTrackFrames(current = 4000, capacity = 4096))
        assertEquals(4096, SoundLatency.grownTrackFrames(current = 4096, capacity = 4096))
    }

    @Test
    fun theTrackGrowsAtMostToTwoHundredMilliseconds() {
        assertEquals(9600, SoundLatency.MAX_TRACK_FRAMES)
        assertEquals(9600, SoundLatency.grownTrackFrames(current = 9000, capacity = 20000))
    }
}
