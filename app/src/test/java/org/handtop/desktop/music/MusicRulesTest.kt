package org.handtop.desktop.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicRulesTest {

    @Test
    fun idleStopOnlyWhenPausedWithoutWindow() {
        assertTrue(MusicRules.shouldStopIdle(playing = false, windowOpen = false, pausedForMs = 600_000))
        assertFalse(MusicRules.shouldStopIdle(playing = false, windowOpen = false, pausedForMs = 599_999))
        assertFalse(MusicRules.shouldStopIdle(true, false, 900_000))
        assertFalse(MusicRules.shouldStopIdle(false, true, 900_000))
    }

    @Test
    fun acceptsItemsOnlyFromHandTop() {
        assertTrue(MusicRules.acceptsItems("org.handtop.desktop", "org.handtop.desktop"))
        assertFalse(MusicRules.acceptsItems("com.other", "org.handtop.desktop"))
    }

    @Test
    fun playsAudioButNotPlaylistsOrMidi() {
        assertTrue(MusicRules.isPlayable("audio/mpeg"))
        assertTrue(MusicRules.isPlayable("audio/flac"))
        assertTrue(MusicRules.isPlayable("audio/ogg"))
        assertFalse(MusicRules.isPlayable("audio/x-mpegurl"))
        assertFalse(MusicRules.isPlayable("audio/x-scpls"))
        assertFalse(MusicRules.isPlayable("audio/midi"))
        assertFalse(MusicRules.isPlayable("video/mp4"))
    }

    @Test
    fun withoutAccessTheSavedQueueIsNotChecked() {
        // Without the permission Android answers with HandTop's own rows only: no proof a file is gone.
        assertNull(MusicRules.knownUris(hasAccess = false, loaded = emptyList()))
        assertNull(MusicRules.knownUris(hasAccess = true, loaded = null))
        assertEquals(setOf("a"), MusicRules.knownUris(hasAccess = true, loaded = listOf("a")))
    }
}
