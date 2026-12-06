package am.samsoft.handtop.wayland

import am.samsoft.handtop.wayland.SharedBuffers.AB24
import am.samsoft.handtop.wayland.SharedBuffers.AHB_RGBA
import am.samsoft.handtop.wayland.SharedBuffers.AHB_RGBX
import am.samsoft.handtop.wayland.SharedBuffers.AR24
import am.samsoft.handtop.wayland.SharedBuffers.Format
import am.samsoft.handtop.wayland.SharedBuffers.XB24
import am.samsoft.handtop.wayland.SharedBuffers.XR24
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedBuffersTest {

    @Test fun rgbaOrderNeedsNoSwap() {
        assertEquals(Format(AHB_RGBA, false), SharedBuffers.format(AB24))
        assertEquals(Format(AHB_RGBX, false), SharedBuffers.format(XB24))
    }

    @Test fun bgraOrderSwapsRedAndBlue() {
        assertEquals(Format(AHB_RGBA, true), SharedBuffers.format(AR24))
        assertEquals(Format(AHB_RGBX, true), SharedBuffers.format(XR24))
    }

    @Test fun otherFormatsAreRefused() {
        assertNull(SharedBuffers.format(0x30335241)) // AR30
        assertNull(SharedBuffers.format(0))
    }

    @Test fun strideFromTheSpike() {
        assertEquals(5120, SharedBuffers.strideBytes(3_584_000, 1280, 1024, 700))
    }

    @Test fun dmabufSmallerThanTheImageIsRefused() {
        assertNull(SharedBuffers.strideBytes(3_583_999, 1280, 1024, 700))
    }

    @Test fun strideNarrowerThanTheWidthIsRefused() {
        assertNull(SharedBuffers.strideBytes(10_000_000, 1000, 1024, 700))
    }

    @Test fun rowsAreAllocatedInFours() {
        assertEquals(448, SharedBuffers.allocatedHeight(446)) // a Wine window, seen on the S24
        assertEquals(600, SharedBuffers.allocatedHeight(600))
        assertEquals(4, SharedBuffers.allocatedHeight(1))
        assertEquals(8192, SharedBuffers.allocatedHeight(8191))
    }

    @Test fun sizesOutsideOneTo8192AreRefused() {
        assertFalse(SharedBuffers.validSize(0, 600))
        assertFalse(SharedBuffers.validSize(800, -1))
        assertFalse(SharedBuffers.validSize(8193, 600))
        assertTrue(SharedBuffers.validSize(8192, 8192))
    }
}
