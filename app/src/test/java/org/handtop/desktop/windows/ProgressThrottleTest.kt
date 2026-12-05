package org.handtop.desktop.windows

import org.junit.Assert.assertEquals
import org.junit.Test

class ProgressThrottleTest {

    @Test
    fun atMostOneUpdatePerInterval() {
        val throttle = ProgressThrottle(150)
        // A download reports every 8 KB read: thousands of times a second.
        val passed = (0L until 1000L step 2).count { now -> throttle.ready(now) }
        assertEquals(7, passed) // 0, 150, 300, ... 900
    }

    @Test
    fun aNewStepAlwaysShows() {
        val throttle = ProgressThrottle(150)
        assertEquals(true, throttle.ready(1000))
        assertEquals(false, throttle.ready(1010))
        assertEquals(true, throttle.ready(1020, force = true))
        assertEquals(false, throttle.ready(1100))
        assertEquals(true, throttle.ready(1170))
    }
}
