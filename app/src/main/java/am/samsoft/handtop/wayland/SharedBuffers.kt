package am.samsoft.handtop.wayland

import android.graphics.Bitmap
import android.os.Build
import android.util.Log

/** A shared buffer: the HbFrame [handle], the dma-buf [fd] to hand out (ours until sent) and its row pitch. */
class SharedAllocation(val handle: Long, val fd: Int, val strideBytes: Int)

/**
 * GPU buffers HandTop allocates for a program's frames (`handtop_buffers_v1`): an
 * AHardwareBuffer whose memory (a dma-buf) the program renders into, and which HandTop draws
 * as it is, without copying.
 */
object SharedBuffers {

    // DRM fourcc codes: the order of the bytes in memory, from the lowest address, is the reverse.
    /** Bytes R, G, B, A. */
    const val AB24 = 0x34324241
    /** Bytes R, G, B, unused. */
    const val XB24 = 0x34324258
    /** Bytes B, G, R, A. */
    const val AR24 = 0x34325241
    /** Bytes B, G, R, unused. */
    const val XR24 = 0x34325258

    /** AHARDWAREBUFFER_FORMAT_R8G8B8A8_UNORM / R8G8B8X8_UNORM. */
    const val AHB_RGBA = 1
    const val AHB_RGBX = 2

    private const val MAX_SIZE = 8192

    /**
     * How a buffer of a client format is allocated. Android has no public BGRA format for
     * hardware buffers: BGRA content goes into an RGBA buffer, and HandTop swaps red and blue
     * when it draws it.
     */
    data class Format(val ahbFormat: Int, val swapRedBlue: Boolean)

    /** The allocation for a client's DRM format; null for formats HandTop does not hand out. */
    fun format(drm: Int): Format? = when (drm) {
        AB24 -> Format(AHB_RGBA, false)
        XB24 -> Format(AHB_RGBX, false)
        AR24 -> Format(AHB_RGBA, true)
        XR24 -> Format(AHB_RGBX, true)
        else -> null
    }

    fun validSize(width: Int, height: Int) = width in 1..MAX_SIZE && height in 1..MAX_SIZE

    /**
     * The rows allocated for a buffer of [height] rows: a multiple of 4. Turnip (Adreno) copies
     * between memory and its tile memory in blocks of 16x4 pixels, so it gives an image's last
     * rows that much room and wants the memory for them. The spare rows are never shown.
     */
    fun allocatedHeight(height: Int) = (height + 3) / 4 * 4

    /**
     * Whether programs can be given buffers here: Android 10+ (hardware bitmaps) and a test
     * buffer of each format could be allocated, exported and drawn. Checked once.
     */
    val available: Boolean by lazy {
        val reason = probe()
        Log.i(WaylandServer.TAG, if (reason == null) "shared buffers on" else "shared buffers off ($reason)")
        reason == null
    }

    /**
     * A buffer of [width] x [height] in [format] with its memory for the program; null on any
     * failure. It has [allocatedHeight] rows: the content is its top [height] rows.
     */
    fun allocate(width: Int, height: Int, format: Format): SharedAllocation? {
        if (!validSize(width, height)) return null
        val rows = allocatedHeight(height)
        val handle = Native.hbCreateShared(width, rows, format.ahbFormat)
        if (handle == 0L) return null
        val export = Native.hbExport(handle)
        val fd = export?.get(0)?.toInt() ?: -1
        val stride = export?.let { strideBytes(it[1], it[2].toInt(), width, rows) }
        if (stride == null) {
            if (fd >= 0) Native.close(fd)
            Native.hbRelease(handle)
            return null
        }
        return SharedAllocation(handle, fd, stride)
    }

    /** The buffer of [handle] as a hardware bitmap (it keeps its own reference to the buffer), or null. */
    fun bitmapOf(handle: Long): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val hardware = Native.hbToJava(handle) ?: return null
        val bitmap = Bitmap.wrapHardwareBuffer(hardware, null)
        hardware.close()
        return bitmap
    }

    /** Null when shared buffers work, else why not. */
    private fun probe(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "Android ${Build.VERSION.SDK_INT}"
        for (ahb in intArrayOf(AHB_RGBA, AHB_RGBX)) {
            val a = try {
                allocate(64, 64, Format(ahb, false))
            } catch (e: UnsatisfiedLinkError) {
                return "no native code"
            } ?: return "cannot allocate format $ahb"
            val bitmap = bitmapOf(a.handle)
            bitmap?.recycle()
            Native.close(a.fd)
            Native.hbRelease(a.handle)
            if (bitmap == null) return "cannot draw format $ahb"
        }
        return null
    }

    /**
     * The row pitch in bytes of a 4-byte-per-pixel buffer, or null when its memory does not
     * look like the pixels: the dma-buf in the buffer's description is Qualcomm's convention,
     * not an Android API, so it must be at least as big as the image it is said to hold.
     */
    fun strideBytes(dmabufBytes: Long, stridePixels: Int, width: Int, height: Int): Int? {
        if (stridePixels < width || height <= 0) return null
        val bytes = stridePixels.toLong() * 4
        if (bytes * height > dmabufBytes) return null
        return bytes.toInt()
    }
}
