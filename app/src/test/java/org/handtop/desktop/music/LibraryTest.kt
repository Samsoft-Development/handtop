package org.handtop.desktop.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryTest {

    private fun t(
        id: Long,
        title: String,
        artist: String? = null,
        albumArtist: String? = null,
        album: String? = "Al",
        albumId: Long = 1L,
        disc: Int = 0,
        number: Int = 0,
        folder: String = "Music",
        file: String = "$title.mp3",
    ) = Track(
        id, "content://media/external/audio/media/$id", title, artist, albumArtist, album, albumId,
        disc, number, 180_000, 0, file, folder,
    )

    @Test
    fun albumTracksInDiscAndNumberOrder() {
        val a = t(1, "a", disc = 2, number = 1)
        val b = t(2, "b", disc = 1, number = 2)
        val c = t(3, "c", disc = 1, number = 1)
        assertEquals(listOf(c, b, a), Library(listOf(a, b, c)).album(1)!!.tracks)
    }

    @Test
    fun allTracksByTitle() {
        val lib = Library(listOf(t(1, "b"), t(2, "A"), t(3, "c")))
        assertEquals(listOf("A", "b", "c"), lib.tracks.map { it.title })
    }

    @Test
    fun albumArtistNamesTheAlbum() {
        val ta = t(1, "S1", artist = "A", albumArtist = "Various Artists")
        val tb = t(2, "S2", artist = "B", albumArtist = "Various Artists")
        val lib = Library(listOf(ta, tb))
        val album = lib.album(1)!!
        assertEquals("Various Artists", album.artist)
        assertFalse(album.various)
        assertEquals(listOf("A", "B", "Various Artists"), lib.artists.map { it.name })
        assertTrue(lib.artist("A")!!.albums.isEmpty())
        assertEquals(listOf(ta), lib.artist("A")!!.tracks)
        assertEquals(listOf(album), lib.artist("Various Artists")!!.albums)
        assertEquals(listOf(ta, tb), lib.artist("Various Artists")!!.tracks)
    }

    @Test
    fun singleTrackArtistNamesTheAlbum() {
        val lib = Library(listOf(t(1, "S1", artist = "A"), t(2, "S2", artist = "A")))
        assertEquals("A", lib.album(1)!!.artist)
        assertEquals(listOf(lib.album(1)!!), lib.artist("A")!!.albums)
    }

    @Test
    fun manyArtistsWithoutAlbumArtistIsVarious() {
        val lib = Library(listOf(t(1, "S1", artist = "A"), t(2, "S2", artist = "B")))
        val album = lib.album(1)!!
        assertNull(album.artist)
        assertTrue(album.various)
        assertTrue(lib.artist(null)?.albums.orEmpty().isEmpty())
    }

    @Test
    fun unknownArtistGathersUntaggedAndSortsLast() {
        val untagged = t(1, "X", album = "Al", albumId = 1)
        val zed = t(2, "Y", artist = "Zed", album = "B", albumId = 2)
        val lib = Library(listOf(untagged, zed))
        assertEquals(listOf("Zed", null), lib.artists.map { it.name })
        assertEquals(listOf(untagged), lib.artists.last().tracks)
        assertEquals(listOf(1L), lib.artists.last().albums.map { it.id })
    }

    @Test
    fun unknownAlbumSortsLast() {
        val lib = Library(listOf(t(1, "x", album = null, albumId = 1), t(2, "y", album = "Zz", albumId = 2)))
        assertEquals(listOf(2L, 1L), lib.albums.map { it.id })
    }

    @Test
    fun folderTree() {
        val x = t(1, "x", folder = "Music/A", file = "x.mp3")
        val y = t(2, "y", folder = "Music/A/B", file = "y.mp3")
        val z = t(3, "z", folder = "Download", file = "z.mp3")
        val lib = Library(listOf(x, y, z))
        assertEquals(listOf("Download", "Music"), lib.folders.map { it.name })
        assertEquals(2, lib.folder("Music")!!.count)
        assertTrue(lib.folder("Music")!!.tracks.isEmpty())
        assertEquals("Music/A/B", lib.folder("Music/A")!!.folders.single().path)
        assertEquals(listOf("y.mp3", "x.mp3"), lib.folder("Music/A")!!.allTracks().map { it.fileName })
    }

    @Test
    fun folderTracksInNaturalOrder() {
        val lib = Library(listOf(t(1, "a", file = "10 a.mp3"), t(2, "b", file = "2 b.mp3")))
        assertEquals(listOf("2 b.mp3", "10 a.mp3"), lib.folder("Music")!!.tracks.map { it.fileName })
    }

    @Test
    fun chosenFoldersIncludeSubfolders() {
        assertTrue(Library.inFolders("Music/A/B", setOf("Music")))
        assertTrue(Library.inFolders("Music", setOf("Music")))
        assertFalse(Library.inFolders("MusicBox/x", setOf("Music")))
    }

    @Test
    fun withinKeepsOnlyChosen() {
        val x = t(1, "x", folder = "Music/A", albumId = 1)
        val z = t(3, "z", folder = "Download", albumId = 2, artist = "Dl")
        val w = Library(listOf(x, z)).within(setOf("Music"))
        assertEquals(listOf(x), w.tracks)
        assertEquals(listOf(1L), w.albums.map { it.id })
        assertEquals(listOf("Music"), w.folders.map { it.name })
        assertNull(w.artist("Dl"))
    }

    @Test
    fun searchFindsTracksAlbumsArtists() {
        val elka = t(1, "Елка", artist = "Mira Sol", album = "Winter", albumId = 1)
        val other = t(2, "Other", artist = "Bob", album = "Sun", albumId = 2)
        val lib = Library(listOf(elka, other))
        assertEquals(listOf(elka), lib.search("ёлка").tracks)
        assertEquals(listOf("Mira Sol"), lib.search("mira").artists.map { it.name })
        assertEquals(listOf(elka), lib.search("mira").tracks)
        assertEquals(listOf(1L), lib.search("win").albums.map { it.id })
        val none = lib.search("  ")
        assertTrue(none.tracks.isEmpty() && none.albums.isEmpty() && none.artists.isEmpty())
    }

    @Test
    fun trackByIdAndByPath() {
        val x = t(5, "x", folder = "Music/A", file = "x.mp3")
        val lib = Library(listOf(x))
        assertEquals(x, lib.track(5))
        assertEquals(x, lib.track("Music/A", "x.mp3"))
        assertNull(lib.track(6))
        assertNull(lib.track("Music", "x.mp3"))
    }
}
