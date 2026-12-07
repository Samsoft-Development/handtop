package am.samsoft.handtop.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import android.util.Log
import am.samsoft.handtop.linux.LinuxEnv
import am.samsoft.handtop.wayland.Native
import am.samsoft.handtop.wayland.WaylandServer
import java.io.File
import java.io.IOException

/**
 * Linux sound → Android. PulseAudio runs inside the distribution with a pipe sink: it writes
 * the mixed output (PCM, 48 kHz, 16-bit, stereo) into a FIFO, and this bridge plays what it
 * reads through an AudioTrack. Programs using PulseAudio, or ALSA through the pulse plugin,
 * are heard on the phone (or DeX).
 */
object SoundBridge {

    private const val TAG = "HandTopSound"
    const val RATE = 48000
    private const val FRAME = 4 // 16-bit stereo
    private const val IDLE_MS = 1000
    /** How often the latency is logged while playing. */
    private const val REPORT_MS = 5000L
    private const val FIFO_NAME = "handtop-audio"
    private const val CONFIG = "etc/handtop/pulse.pa"
    private val ALSA_PLUGIN_DIRS = listOf("usr/lib/aarch64-linux-gnu/alsa-lib", "usr/lib64/alsa-lib", "usr/lib/alsa-lib")

    private var pulse: Process? = null
    private var reader: Thread? = null

    /** PulseAudio is installed in the distribution. */
    fun isAvailable(context: Context) = File(LinuxEnv.rootfs(context), "usr/bin/pulseaudio").exists()

    val isRunning get() = pulse?.isAlive == true

    /** Starts PulseAudio and the player once (no-op when running or not installed). */
    @Synchronized
    fun ensureRunning(context: Context) {
        if (isRunning || !isAvailable(context)) return
        val rootfs = LinuxEnv.rootfs(context)
        writeConfig(rootfs)
        val runtime = "/${WaylandServer.RUNTIME_DIR}"
        val spec = LinuxEnv.commandSpec(
            context,
            "rm -f $runtime/$FIFO_NAME; mkdir -p $runtime/pulse; exec pulseaudio --daemonize=no --exit-idle-time=-1 --disallow-exit " +
                "--disable-shm=yes --use-pid-file=no -n -F /$CONFIG",
        )
        val log = File(rootfs, "tmp/handtop-pulse.log")
        val process = try {
            ProcessBuilder(listOf(spec.executable) + spec.args.drop(1))
                .directory(File(spec.cwd))
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.to(log))
                .apply { environment().apply { clear(); putAll(spec.env) } }
                .start()
        } catch (e: IOException) {
            Log.w(TAG, "cannot start PulseAudio", e)
            return
        }
        pulse = process
        Log.i(TAG, "PulseAudio started")
        if (reader?.isAlive != true) {
            val fifo = File(rootfs, "${WaylandServer.RUNTIME_DIR}/$FIFO_NAME")
            reader = Thread({ playLoop(fifo) }, "handtop-sound").apply {
                isDaemon = true
                start()
            }
        }
    }

    private fun writeConfig(rootfs: File) {
        val runtime = "/${WaylandServer.RUNTIME_DIR}"
        File(rootfs, CONFIG).apply {
            parentFile?.mkdirs()
            writeText(
                """
                # Written by HandTop: Linux sound goes to Android through a FIFO.
                .fail
                load-module module-pipe-sink file=$runtime/$FIFO_NAME sink_name=handtop format=s16le rate=$RATE channels=2 sink_properties=device.description=HandTop
                set-default-sink handtop
                load-module module-native-protocol-unix auth-anonymous=1 socket=$runtime/pulse/native
                .nofail
                load-module module-stream-restore
                load-module module-default-device-restore
                # Silence is not written to the pipe: Android's audio output can sleep.
                load-module module-suspend-on-idle timeout=3
                """.trimIndent() + "\n",
            )
        }
        // ALSA programs (aplay, SDL with ALSA…) through PulseAudio, when the plugin is there
        // (Debian / Ubuntu, Fedora and Alpine keep it in different places).
        val plugin = ALSA_PLUGIN_DIRS.any { File(rootfs, "$it/libasound_module_pcm_pulse.so").exists() }
        val asound = File(rootfs, "etc/asound.conf")
        if (plugin && !asound.exists()) {
            asound.writeText("# Written by HandTop: ALSA plays through PulseAudio.\npcm.!default { type pulse }\nctl.!default { type pulse }\n")
        }
    }

    /**
     * Stops PulseAudio: before the distribution it runs from is replaced or removed. The
     * player keeps waiting for the FIFO, which the next PulseAudio creates again.
     */
    @Synchronized
    fun stop() {
        pulse?.destroy() // proot ignores it: LinuxEnv.stopServices kills the Linux processes
        pulse = null
    }

    /** Reads the FIFO and plays it; reopens it whenever PulseAudio restarts. */
    private fun playLoop(fifo: File) {
        val buffer = ByteArray(RATE / 50 * 4) // 20 ms
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_UNKNOWN)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build(),
            )
            .setBufferSizeInBytes(
                maxOf(
                    AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT),
                    SoundLatency.MAX_TRACK_FRAMES * FRAME,
                ),
            )
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        // Room for 200 ms, but only 40 ms of it is kept filled; it grows after underruns.
        if (track.bufferSizeInFrames > SoundLatency.TRACK_FRAMES) track.bufferSizeInFrames = SoundLatency.TRACK_FRAMES
        val mode = if (track.performanceMode == AudioTrack.PERFORMANCE_MODE_LOW_LATENCY) "fast" else "normal"
        Log.i(TAG, "track: $mode, ${track.bufferSizeInFrames} of ${track.bufferCapacityInFrames} frames")
        while (true) {
            if (!fifo.exists()) {
                Thread.sleep(500)
                continue
            }
            try {
                pump(fifo, buffer, track)
            } catch (e: ErrnoException) {
                Log.w(TAG, "sound pipe: ${e.message}")
            }
            track.pause()
            track.flush()
            Thread.sleep(500)
        }
    }

    /**
     * Plays the FIFO until PulseAudio goes away. The track is paused while nothing comes
     * (PulseAudio suspends an idle sink), so Android's audio output can sleep.
     */
    private fun pump(fifo: File, buffer: ByteArray, track: AudioTrack) {
        // Non-blocking: opening a FIFO for reading would otherwise wait for a writer forever.
        val fd = Os.open(fifo.path, OsConstants.O_RDONLY or OsConstants.O_NONBLOCK, 0)
        // The same pipe as a plain descriptor, for libhandtop's pipe calls.
        val pipe = try {
            ParcelFileDescriptor.dup(fd)
        } catch (e: IOException) {
            Os.close(fd)
            throw ErrnoException("dup", OsConstants.EIO)
        }
        try {
            val inode = Os.fstat(fd).st_ino
            val poll = StructPollfd().apply {
                this.fd = fd
                events = OsConstants.POLLIN.toShort()
            }
            var playing = false
            var carry = 0 // bytes of an incomplete frame, kept for the next read
            var written = 0L // frames written since the track was last flushed
            var nextReport = 0L
            var underruns = track.underrunCount
            var sized = sizePipe(pipe.fd)
            while (true) {
                if (Os.poll(arrayOf(poll), if (playing) IDLE_MS else 1000) == 0) {
                    if (playing) {
                        track.pause()
                        playing = false
                        underruns = track.underrunCount // the track ran dry before the pause: not an underrun
                        Log.i(TAG, "idle; ${track.playbackHeadPosition} frames played so far")
                    } else if (!fifo.exists() || Os.stat(fifo.path).st_ino != inode) {
                        return // PulseAudio restarted with a new pipe
                    }
                    continue
                }
                val n = try {
                    Os.read(fd, buffer, carry, buffer.size - carry)
                } catch (e: ErrnoException) {
                    if (e.errno == OsConstants.EAGAIN) continue else throw e
                }
                if (n == 0) return // no writer: PulseAudio is gone
                if (!sized) sized = sizePipe(pipe.fd)
                if (!playing) {
                    track.play()
                    playing = true
                    nextReport = SystemClock.elapsedRealtime() + REPORT_MS
                    Log.i(TAG, "playing")
                }
                val total = carry + n
                val whole = total - total % FRAME
                if (whole > 0) {
                    track.write(buffer, 0, whole)
                    written += whole / FRAME
                }
                carry = total - whole
                if (carry > 0) System.arraycopy(buffer, whole, buffer, 0, carry)
                val now = track.underrunCount
                if (now > underruns) {
                    underruns = now
                    grow(track)
                }
                if (SystemClock.elapsedRealtime() >= nextReport) {
                    nextReport = SystemClock.elapsedRealtime() + REPORT_MS
                    logLatency(track, pipe.fd, written)
                }
            }
        } finally {
            pipe.close()
            Os.close(fd)
        }
    }

    /** The track ran dry: Linux could not keep up with 40 ms, so the track holds 20 ms more. */
    private fun grow(track: AudioTrack) {
        val frames = SoundLatency.grownTrackFrames(track.bufferSizeInFrames, track.bufferCapacityInFrames)
        if (frames > track.bufferSizeInFrames) track.bufferSizeInFrames = frames
        Log.w(TAG, "underrun; the track holds ${track.bufferSizeInFrames} frames now")
    }

    /**
     * Makes the pipe hold [SoundLatency.PIPE_BYTES] instead of Linux's 64 KB, which PulseAudio
     * keeps full: about 43 ms of sound waiting instead of 341. False while the pipe holds more
     * than that (EBUSY): tried again after a read.
     */
    private fun sizePipe(fd: Int): Boolean {
        val bytes = Native.setPipeSize(fd, SoundLatency.PIPE_BYTES)
        when {
            bytes > 0 -> Log.i(TAG, "pipe holds $bytes bytes")
            bytes == -OsConstants.EBUSY -> return false
            else -> Log.w(TAG, "pipe size not set: errno ${-bytes}")
        }
        return true
    }

    /** How far behind the sound is: what waits in the pipe plus what the track has not played. */
    private fun logLatency(track: AudioTrack, pipeFd: Int, written: Long) {
        val pipeMs = SoundLatency.pipeMs(Native.queuedBytes(pipeFd).coerceAtLeast(0))
        val stamp = AudioTimestamp()
        val trackMs = if (track.getTimestamp(stamp)) {
            SoundLatency.trackMs(written, stamp.framePosition, System.nanoTime() - stamp.nanoTime)
        } else {
            SoundLatency.trackMs(written, track.playbackHeadPosition.toLong() and 0xffffffffL, 0)
        }
        Log.i(TAG, "latency ${pipeMs + trackMs} ms (pipe $pipeMs ms, track $trackMs ms)")
    }
}
