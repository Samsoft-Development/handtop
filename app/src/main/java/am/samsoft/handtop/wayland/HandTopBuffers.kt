package am.samsoft.handtop.wayland

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper

/**
 * `handtop_buffers_v1` (native/protocols/handtop-buffers-v1.xml): HandTop allocates GPU
 * buffers for a program's frames and shows them without copying. Advertised only when
 * [SharedBuffers.available]; HandTop's Mesa uses it for Vulkan (and OpenGL through Zink).
 */
class HandTopBuffers(client: Client, id: Int) : Resource(client, id, 1) {
    override val iface = "handtop_buffers_v1"

    override fun dispatch(opcode: Int, r: MessageReader) {
        when (opcode) {
            0 -> destroy()
            1 -> createBuffer(r.newId(), r.int(), r.int(), r.uint())
            else -> super.dispatch(opcode, r)
        }
    }

    private fun createBuffer(bufferId: Int, width: Int, height: Int, drmFormat: Int) {
        val format = SharedBuffers.format(drmFormat)
        val allocation = if (format != null) SharedBuffers.allocate(width, height, format) else null
        val bitmap = allocation?.let { SharedBuffers.bitmapOf(it.handle) }
        if (format == null || allocation == null || bitmap == null) {
            allocation?.let {
                Native.close(it.fd)
                Native.hbRelease(it.handle)
            }
            client.register(DeadBuffer(client, bufferId))
            event(1) { HandTopBuffersEvents.failed(this, bufferId) }
            return
        }
        client.register(SharedBuffer(client, bufferId, allocation, width, height, format.swapRedBlue, bitmap))
        // The fd goes to the client; Client.event closes our copy once it is sent.
        event(0) { HandTopBuffersEvents.ready(this, bufferId, allocation.fd, allocation.strideBytes, 0) }
    }
}

/** The events of [HandTopBuffers], written into an event (header written by the caller). */
object HandTopBuffersEvents {
    /** buffer_ready(buffer, dmabuf, stride, offset). */
    fun ready(w: EventWriter, bufferId: Int, fd: Int, strideBytes: Int, offset: Int) {
        w.obj(bufferId)
        w.fd(fd)
        w.uint(strideBytes)
        w.uint(offset)
    }

    /** buffer_failed(buffer). */
    fun failed(w: EventWriter, bufferId: Int) = w.obj(bufferId)
}

/**
 * A program's frame buffer on the GPU, drawn as [bitmap] (the same memory). [swapRedBlue]: the
 * program writes B, G, R into an RGBA buffer, so red and blue are swapped when drawn.
 */
class SharedBuffer(
    client: Client, id: Int,
    val allocation: SharedAllocation,
    override val width: Int, override val height: Int,
    val swapRedBlue: Boolean,
    val bitmap: Bitmap,
) : WlBuffer(client, id) {
    /** The surface that showed it last: it may still be showing it. */
    var holder: WlSurface? = null

    override fun destroyed() {
        if (holder?.bufferGone(this) != true) free()
    }

    /** Frees the memory, a moment later: the UI may still draw the last frame (as GpuFrames). */
    fun free() {
        main.postDelayed({
            bitmap.recycle()
            Native.hbRelease(allocation.handle)
        }, RELEASE_DELAY_MS)
    }

    private companion object {
        val main = Handler(Looper.getMainLooper())
        const val RELEASE_DELAY_MS = 500L
    }
}

/** The wl_buffer of a failed create_buffer: attaching it shows nothing. */
class DeadBuffer(client: Client, id: Int) : WlBuffer(client, id) {
    override val width = 0
    override val height = 0
}
