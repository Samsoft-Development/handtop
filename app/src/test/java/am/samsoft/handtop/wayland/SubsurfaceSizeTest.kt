package am.samsoft.handtop.wayland

import org.junit.Assert.assertEquals
import org.junit.Test

class SubsurfaceSizeTest {

    @Test fun wineGameAreaAPixelShortCoversItsWindow() {
        // Quake III at 640x480, full screen on 1920x986: window 1314x986, game area 1313x985.
        assertEquals(1314 to 986, SubsurfaceSize.drawn(0, 0, 1313, 985, 1314, 986))
    }

    @Test fun aPixelShortOneWayCoversThatWay() {
        assertEquals(1314 to 986, SubsurfaceSize.drawn(0, 0, 1313, 986, 1314, 986))
        assertEquals(1314 to 986, SubsurfaceSize.drawn(0, 0, 1314, 985, 1314, 986))
    }

    @Test fun aSubsurfaceTheSizeOfItsParentStays() {
        assertEquals(1314 to 986, SubsurfaceSize.drawn(0, 0, 1314, 986, 1314, 986))
    }

    @Test fun aSmallerSubsurfaceKeepsItsSize() {
        assertEquals(1312 to 986, SubsurfaceSize.drawn(0, 0, 1312, 986, 1314, 986))
        assertEquals(640 to 480, SubsurfaceSize.drawn(0, 0, 640, 480, 1314, 986))
    }

    @Test fun aSubsurfaceAwayFromTheCornerKeepsItsSize() {
        // A window's client area below its frame or title bar.
        assertEquals(1313 to 985, SubsurfaceSize.drawn(1, 0, 1313, 985, 1314, 986))
        assertEquals(1313 to 985, SubsurfaceSize.drawn(0, 1, 1313, 985, 1314, 986))
    }

    @Test fun aLargerSubsurfaceKeepsItsSize() {
        assertEquals(1315 to 987, SubsurfaceSize.drawn(0, 0, 1315, 987, 1314, 986))
    }

    @Test fun anEmptySubsurfaceStaysEmpty() {
        assertEquals(0 to 0, SubsurfaceSize.drawn(0, 0, 0, 0, 1, 1))
    }
}
