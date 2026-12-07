package am.samsoft.handtop.wayland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LetterboxTest {

    @Test fun fourByThreeOnWideScreenGetsSideBars() {
        assertEquals(Box(240, 0, 1680, 1080), Letterbox.fit(1920, 1080, 800, 600))
    }

    @Test fun wideContentOnFourByThreeGetsTopAndBottomBars() {
        assertEquals(Box(0, 150, 1600, 1050), Letterbox.fit(1600, 1200, 1920, 1080))
    }

    @Test fun sameAspectFillsTheView() {
        assertEquals(Box(0, 0, 1920, 1080), Letterbox.fit(1920, 1080, 1280, 720))
    }

    @Test fun emptyContentFillsTheView() {
        assertEquals(Box(0, 0, 1920, 1080), Letterbox.fit(1920, 1080, 0, 0))
    }

    @Test fun pointMapsIntoSurfaceSpace() {
        val fit = Box(240, 0, 1680, 1080)
        assertEquals(960.0 to 540.0, Letterbox.toContent(fit, 1920, 1080, 960f, 540f))
        assertEquals(0.0 to 0.0, Letterbox.toContent(fit, 1920, 1080, 240f, 0f))
    }

    @Test fun pointInBarsIsOutside() {
        assertNull(Letterbox.toContent(Box(240, 0, 1680, 1080), 1920, 1080, 100f, 500f))
    }
}
