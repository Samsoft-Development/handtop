package am.samsoft.handtop.wayland

/**
 * When a surface's GPU buffers ([SharedBuffer]) may go back to the program. HandTop draws the
 * program's buffer itself, so a replaced buffer is still read until Android's GPU has drawn the
 * frames that showed it: it waits [framesToWait] more frames. When no frames come (the window is
 * hidden, HandTop in the background), it goes back after [timeoutMs], so the program never
 * stalls waiting for a buffer.
 */
class ReleaseQueue<B : Any>(private val framesToWait: Int = 2, private val timeoutMs: Long = 100) {

    private class Waiting<B>(val buffer: B, var framesLeft: Int, val since: Long)

    private var current: B? = null
    private val list = ArrayList<Waiting<B>>()

    /** Buffers replaced but possibly still read. */
    val waiting: Boolean get() = list.isNotEmpty()

    /** [buffer] is now the surface's content; the previous one starts waiting. */
    fun shown(buffer: B, nowMs: Long) {
        if (buffer == current) return
        list.removeAll { it.buffer == buffer }
        current?.let { list += Waiting(it, framesToWait, nowMs) }
        current = buffer
    }

    /** Android has drawn a frame: the buffers that are no longer read. */
    fun frameDrawn(): List<B> = take { it.framesLeft -= 1; it.framesLeft <= 0 }

    /** The buffers that have waited [timeoutMs] by [nowMs] (frames or not). */
    fun expired(nowMs: Long): List<B> = take { nowMs - it.since >= timeoutMs }

    /** The program destroyed [buffer]: it must not be released any more. */
    fun forget(buffer: B) {
        list.removeAll { it.buffer == buffer }
        if (current == buffer) current = null
    }

    /** The surface stops showing buffers: everything, including the current one. */
    fun clear(): List<B> {
        val out = list.map { it.buffer } + listOfNotNull(current)
        list.clear()
        current = null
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
