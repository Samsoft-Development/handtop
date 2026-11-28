package org.handtop.desktop.music

import org.handtop.desktop.music.MusicSections.Item
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicSectionsTest {

    @Test
    fun theSidebarAndTheNarrowMenuListTheSameSections() {
        val track = Track(1, "content://media/external/audio/media/1", "t", null, null, null, 1, 0, 0, 0, 0, "a.mp3", "Music")
        val folders = Library(listOf(track)).folders
        val b = Playlist("2", "b", emptyList())
        val a = Playlist("1", "A", emptyList())
        assertEquals(
            listOf(
                Item.Page(MusicPage.Albums), Item.Page(MusicPage.Artists), Item.Page(MusicPage.Tracks),
                Item.PlaylistRow(a), Item.PlaylistRow(b), Item.NewPlaylist,
                Item.FolderRow(folders.single()),
            ),
            MusicSections.of(listOf(b, a), folders),
        )
    }
}
