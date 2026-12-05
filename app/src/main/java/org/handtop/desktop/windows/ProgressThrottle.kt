package org.handtop.desktop.windows

/**
 * Lets a progress update through at most once per [intervalMs] (the main thread has windows to
 * draw; a download reports every few kilobytes). A forced update (a new step) always passes.
 */
class ProgressThrottle(private val intervalMs: Long) {

    private var last = Long.MIN_VALUE / 2

    /** Whether an update at [now] (milliseconds) should be shown. */
    fun ready(now: Long, force: Boolean = false): Boolean {
        if (!force && now - last < intervalMs) return false
        last = now
        return true
    }
}
