package org.handtop.desktop.music

import org.handtop.desktop.music.MusicLayout.Mode.FULL
import org.handtop.desktop.music.MusicLayout.Mode.NARROW
import org.handtop.desktop.music.MusicLayout.Mode.NO_PANEL
import org.handtop.desktop.music.MusicLayout.mode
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
