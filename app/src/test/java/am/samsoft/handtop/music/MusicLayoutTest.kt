package am.samsoft.handtop.music

import am.samsoft.handtop.music.MusicLayout.Mode.FULL
import am.samsoft.handtop.music.MusicLayout.Mode.NARROW
import am.samsoft.handtop.music.MusicLayout.Mode.NO_PANEL
import am.samsoft.handtop.music.MusicLayout.mode
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicLayoutTest {

    @Test
    fun modes() {
        assertEquals(FULL, mode(860))
        assertEquals(NO_PANEL, mode(859))
        assertEquals(NO_PANEL, mode(520))
        assertEquals(NARROW, mode(519))
    }
}
