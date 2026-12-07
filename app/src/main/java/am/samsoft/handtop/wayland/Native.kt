package am.samsoft.handtop.wayland

import android.graphics.Bitmap
import android.hardware.HardwareBuffer

/** JNI helpers (app/src/main/cpp/handtop.c). Negative return values are -errno. */
object Native {
    init {
        System.loadLibrary("handtop")
    }

    @JvmStatic external fun listenUnix(path: String): Int
    @JvmStatic external fun accept(serverFd: Int): Int

    /** Reads into [buf]; received fds are stored in fdsOut[1..fdsOut[0]]. Returns bytes read. */
    @JvmStatic external fun recv(fd: Int, buf: ByteArray, offset: Int, len: Int, fdsOut: IntArray): Int
    @JvmStatic external fun send(fd: Int, buf: ByteArray, offset: Int, len: Int, fds: IntArray?): Int
    @JvmStatic external fun close(fd: Int)
    @JvmStatic external fun shutdown(fd: Int)

    /** Sets a pipe's capacity in bytes (rounded up to whole pages); returns the new one. */
    @JvmStatic external fun setPipeSize(fd: Int, bytes: Int): Int
    /** Bytes waiting to be read (FIONREAD). */
    @JvmStatic external fun queuedBytes(fd: Int): Int

    @JvmStatic external fun mmap(fd: Int, size: Int): Long
    @JvmStatic external fun munmap(addr: Long, size: Int)
    @JvmStatic external fun memfdWithData(data: ByteArray): Int

    /** Copies an ARGB8888/XRGB8888 shm buffer into an ARGB_8888 bitmap of the same size. */
    @JvmStatic external fun blit(
        poolAddr: Long, poolSize: Int, offset: Int,
        width: Int, height: Int, stride: Int, opaque: Boolean, bitmap: Bitmap,
    ): Int

    /**
     * A GPU-sampled RGBA AHardwareBuffer the CPU writes; 0 on failure. [persistent]: map it once
     * for its whole life instead of locking it on every update (see handtop.c).
     */
    @JvmStatic external fun hbCreate(width: Int, height: Int, persistent: Boolean): Long
    @JvmStatic external fun hbToJava(handle: Long): HardwareBuffer?
    @JvmStatic external fun hbRelease(handle: Long)

    /**
     * A buffer a program renders into on the GPU ([ahbFormat]: R8G8B8A8 or R8G8B8X8, see
     * [SharedBuffers]); 0 on failure. Freed with [hbRelease].
     */
    @JvmStatic external fun hbCreateShared(width: Int, height: Int, ahbFormat: Int): Long

    /** `[dma-buf fd, its size in bytes, row pitch in pixels]` of a shared buffer, or null. The fd is the caller's. */
    @JvmStatic external fun hbExport(handle: Long): LongArray?

    /** Copies [count] rects (x, y, w, h in buffer pixels) of an shm buffer into the hardware buffer. */
    @JvmStatic external fun hbBlit(
        handle: Long, poolAddr: Long, poolSize: Int, offset: Int,
        width: Int, height: Int, stride: Int, opaque: Boolean, rects: IntArray, count: Int,
    ): Int
}
