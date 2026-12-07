package am.samsoft.handtop.wayland

/**
 * When a surface's GPU buffers ([SharedBuffer]) may go back to the program. HandTop draws the
 * program's buffer itself, so a replaced buffer that Android drew is still read until Android's
 * GPU has drawn the frames that showed it: it waits [framesToWait] more frames. When no frames
 * come (the window is hidden, HandTop in the background), it goes back after [timeoutMs], so the
 * program never stalls waiting for a buffer. A buffer replaced before Android drew it was never
 * read: it goes back at once, so a program may draw faster than the screen.
 */
class ReleaseQueue<B : Any>(private val framesToWait: Int = 2, private val timeoutMs: Long = 100) {

    private class Waiting<B>(val buffer: B, var framesLeft: Int, val since: Long)

    private var current: B? = null
    /** Android drew [current] into a frame (or may still read it from an earlier one). */
    private var currentDrawn = false
    private val list = ArrayList<Waiting<B>>()

    /** Buffers replaced but possibly still read. */
    val waiting: Boolean get() = list.isNotEmpty()

    /**
     * [buffer] is now the surface's content. The previous one starts waiting if Android drew it;
     * if not, it is returned: it may go back to the program now.
     */
    fun shown(buffer: B, nowMs: Long): List<B> {
        if (buffer == current) return emptyList()
        val wasWaiting = list.removeAll { it.buffer == buffer }
        val previous = current
        val previousDrawn = currentDrawn
        current = buffer
        currentDrawn = wasWaiting
        if (previous == null) return emptyList()
        if (!previousDrawn) return listOf(previous)
        list += Waiting(previous, framesToWait, nowMs)
        return emptyList()
    }

    /** Android is drawing the current buffer into a frame. */
    fun drawn() {
        currentDrawn = current != null
    }

    /** Android has drawn a frame: the buffers that are no longer read. */
    fun frameDrawn(): List<B> = take { it.framesLeft -= 1; it.framesLeft <= 0 }

    /** The buffers that have waited [timeoutMs] by [nowMs] (frames or not). */
    fun expired(nowMs: Long): List<B> = take { nowMs - it.since >= timeoutMs }

    /** The program destroyed [buffer]: it must not be released any more. */
    fun forget(buffer: B) {
        list.removeAll { it.buffer == buffer }
        if (current == buffer) {
            current = null
            currentDrawn = false
        }
    }

    /** The surface stops showing buffers: everything, including the current one. */
    fun clear(): List<B> {
        val out = list.map { it.buffer } + listOfNotNull(current)
        list.clear()
        current = null
        currentDrawn = false
        return out
    }

    private inline fun take(done: (Waiting<B>) -> Boolean): List<B> {
        val out = ArrayList<B>()
        val it = list.iterator()
        while (it.hasNext()) {
            val w = it.next()
            if (done(w)) {
                out += w.buffer
                it.remove()
            }
        }
        return out
    }
}

/**
 * Gives [buffers] back to the program now: [release] queues each wl_buffer.release and [flush]
 * sends them. Buffers go back after Android's frames or a timeout, not in answer to a request,
 * so nothing else sends them: a program waiting for a free buffer would wait forever.
 */
inline fun <B> handBack(buffers: List<B>, release: (B) -> Unit, flush: () -> Unit) {
    if (buffers.isEmpty()) return
    buffers.forEach(release)
    flush()
}
