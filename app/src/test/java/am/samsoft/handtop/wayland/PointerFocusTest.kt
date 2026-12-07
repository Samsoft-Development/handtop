package am.samsoft.handtop.wayland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PointerFocusTest {

    @Test fun thePointerLeavesItsSurface() {
        val f = PointerFocus<String>()
        f.enter("game")
        assertEquals("game", f.leave())
        assertNull(f.surface)
        assertNull(f.leave())
    }

    @Test fun aLockKeepsThePointerOnItsSurface() {
        val f = PointerFocus<String>()
        f.enter("game")
        f.held = true
        // Android 8-11: the window's hover exit can arrive after the capture began.
        assertNull(f.leave())
        assertEquals("game", f.surface)
        f.held = false
        assertEquals("game", f.leave())
    }

    @Test fun aDestroyedSurfaceLosesThePointerEvenWhileHeld() {
        val f = PointerFocus<String>()
        f.enter("game")
        f.held = true
        f.gone("other")
        assertEquals("game", f.surface)
        f.gone("game")
        assertNull(f.surface)
    }
}
