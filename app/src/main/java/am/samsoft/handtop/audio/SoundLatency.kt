package am.samsoft.handtop.audio

/**
 * How far Linux sound is behind: what waits in the FIFO plus what the AudioTrack holds and has
 * not played yet (48 kHz, 16-bit stereo: 4 bytes a frame, 48 frames and 192 bytes a millisecond).
 */
object SoundLatency {

    /** The FIFO's capacity: about 43 ms of sound (Linux gives a pipe 64 KB, about 341 ms). */
    const val PIPE_BYTES = 8192

    /** The sound the track holds at first: 40 ms. */
    const val TRACK_FRAMES = SoundBridge.RATE / 25

    /** The most the track holds after underruns: 200 ms (its capacity is asked this big). */
    const val MAX_TRACK_FRAMES = SoundBridge.RATE / 5

    private const val FRAMES_PER_MS = SoundBridge.RATE / 1000
    private const val BYTES_PER_MS = FRAMES_PER_MS * 4

    /** Milliseconds of sound in [queuedBytes] waiting in the FIFO. */
    fun pipeMs(queuedBytes: Int): Int = queuedBytes / BYTES_PER_MS

    /**
     * Milliseconds of sound written to the track and not played yet: [framesWritten] minus
     * [framePosition], the frame the track played at its timestamp, [sinceTimestampNanos] ago
     * (frames played since then count as gone). Never negative.
     */
    fun trackMs(framesWritten: Long, framePosition: Long, sinceTimestampNanos: Long): Int {
        val playedSince = sinceTimestampNanos * FRAMES_PER_MS / 1_000_000
        val pending = framesWritten - framePosition - playedSince
        return if (pending <= 0) 0 else (pending / FRAMES_PER_MS).toInt()
    }

    /** The track's growth after an underrun: 20 ms. */
    private const val TRACK_STEP_FRAMES = SoundBridge.RATE / 50

    /**
     * What the track holds after it ran dry holding [current] frames (Linux could not keep up,
     * on a slower or hot phone): 20 ms more, up to its [capacity] and [MAX_TRACK_FRAMES].
     */
    fun grownTrackFrames(current: Int, capacity: Int): Int =
        minOf(current + TRACK_STEP_FRAMES, capacity, MAX_TRACK_FRAMES).coerceAtLeast(current)
}
