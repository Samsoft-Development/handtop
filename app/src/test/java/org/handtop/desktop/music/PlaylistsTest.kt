package org.handtop.desktop.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PlaylistsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun t(id: Long, title: String, folder: String = "Music", file: String = "$title.mp3", durationMs: Long = 180_000) =
        Track(id, "content://media/external/audio/media/$id", title, null, null, "Al", 1, 0, 0, durationMs, 0, file, folder)

    private fun entry(id: Long, folder: String, file: String, title: String, durationMs: Long = 180_000) =
        PlaylistEntry(id, folder, file, title, durationMs)

    @Test
    fun playlistsRoundTrip() {
        val list = listOf(
            Playlist("p1", "Вечер", listOf(entry(1, "Music/Кино", "Группа крови.mp3", "Группа крови"))),
            Playlist("p2", "Road", listOf(entry(2, "Music", "a.flac", "A"), entry(3, "Download", "b.ogg", "B"))),
        )
        assertEquals(list, Playlists.fromJson(Playlists.toJson(list)))
    }

    @Test
    fun badJsonIsEmpty() {
        assertTrue(Playlists.fromJson("{oops").isEmpty())
        assertTrue(Playlists.fromJson(null).isEmpty())
    }

    @Test
    fun entryOfTrack() =
        assertEquals(entry(5, "Music/A", "x.mp3", "X", 1000), PlaylistEntry.of(t(5, "X", "Music/A", "x.mp3", 1000)))

    @Test
    fun resolveById() {
        val x = t(5, "x")
        assertEquals(x, Playlists.resolve(PlaylistEntry.of(x), Library(listOf(x))))
    }

    @Test
    fun resolveByPathWhenIdChanged() {
        val other = t(5, "other")
        val moved = t(9, "x")
        val lib = Library(listOf(other, moved))
        assertEquals(moved, Playlists.resolve(entry(5, "Music", "x.mp3", "x"), lib))
    }

    @Test
    fun idMatchNeedsTheSameFolder() {
        // Android renumbered: id 5 is now another album's "01.mp3"; the entry's own file is id 9.
        val other = t(5, "x", folder = "Music/B", file = "01.mp3")
        val own = t(9, "y", folder = "Music/A", file = "01.mp3")
        assertEquals(own, Playlists.resolve(entry(5, "Music/A", "01.mp3", "y"), Library(listOf(other, own))))
    }

    @Test
    fun resolveByTitleAndDuration() {
        val found = t(7, "Song", folder = "Music/New", file = "y.mp3", durationMs = 180_000)
        val lib = Library(listOf(found))
        assertEquals(found, Playlists.resolve(entry(5, "Music/Old", "x.mp3", "Song", 180_400), lib))
        assertNull(Playlists.resolve(entry(5, "Music/Old", "x.mp3", "Song", 181_500), lib))
    }

    @Test
    fun ambiguousTitleIsMissing() {
        val lib = Library(listOf(t(7, "Song", folder = "A"), t(8, "Song", folder = "B")))
        assertNull(Playlists.resolve(entry(5, "Music/Old", "x.mp3", "Song"), lib))
    }

    @Test
    fun missingEntryStaysInPlaylist() {
        val gone = entry(5, "Music", "gone.mp3", "Gone")
        val p = Playlist("p", "P", listOf(gone))
        assertNull(Playlists.resolve(gone, Library(listOf(t(1, "other")))))
        assertEquals(listOf(p), Playlists.fromJson(Playlists.toJson(listOf(p))))
    }

    @Test
    fun addMoveRemove() {
        val a = t(1, "a")
        val b = t(2, "b")
        val c = t(3, "c")
        val d = t(4, "d")
        var p = Playlist("p", "P", emptyList())
        p = Playlists.add(p, listOf(a, b, c))
        assertEquals(listOf(1L, 2L, 3L), p.entries.map { it.id })
        p = Playlists.move(p, 0, 2)
        assertEquals(listOf(2L, 3L, 1L), p.entries.map { it.id })
        p = Playlists.removeAt(p, setOf(1))
        assertEquals(listOf(2L, 1L), p.entries.map { it.id })
        p = Playlists.add(p, listOf(d), at = 1)
        assertEquals(listOf(2L, 4L, 1L), p.entries.map { it.id })
    }

    @Test
    fun moveSeveral() {
        val p = Playlists.add(Playlist("p", "P", emptyList()), listOf(t(1, "a"), t(2, "b"), t(3, "c"), t(4, "d")))
        assertEquals(listOf(2L, 4L, 1L, 3L), Playlists.moveAll(p, setOf(0, 2), 4).entries.map { it.id })
        assertEquals(listOf(3L, 4L, 1L, 2L), Playlists.moveAll(p, setOf(2, 3), 0).entries.map { it.id })
        assertEquals(listOf(3L, 1L, 2L, 4L), Playlists.moveAll(p, setOf(0, 1), 3).entries.map { it.id })
        assertEquals(p, Playlists.moveAll(p, setOf(1, 2), 2))
    }

    @Test
    fun unreadableStoreIsNull() {
        val dir = File(tmp.root, "playlists.json").apply { mkdirs() }
        assertNull(PlaylistStore(dir).load())
        assertTrue(dir.isDirectory)
    }

    @Test
    fun storeSavesAndLoads() {
        val file = File(tmp.root, "music/playlists.json")
        val store = PlaylistStore(file)
        val list = listOf(Playlist("p1", "Один", listOf(entry(1, "Music", "a.mp3", "A"))))
        store.save(list)
        assertEquals(list, store.load())
        store.save(list + Playlist("p2", "Два", emptyList()))
        assertEquals(2, store.load()!!.size)
        assertFalse(File(tmp.root, "music/playlists.json.tmp").exists())
    }

    @Test
    fun missingStoreIsEmpty() = assertTrue(PlaylistStore(File(tmp.root, "none/playlists.json")).load()!!.isEmpty())

    @Test
    fun brokenStoreLoadsEmptyAndKeepsTheFile() {
        val file = File(tmp.root, "playlists.json")
        file.writeText("garbage")
        assertTrue(PlaylistStore(file).load()!!.isEmpty())
        assertEquals("garbage", File(tmp.root, "playlists.json.bad").readText())
    }
}
