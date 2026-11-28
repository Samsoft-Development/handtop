package org.handtop.desktop.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TagsTest {

    @Test
    fun unknownTagsAreNull() {
        assertNull(Tags.clean("<unknown>"))
        assertNull(Tags.clean("  "))
        assertNull(Tags.clean(null))
        assertEquals("A", Tags.clean(" A "))
    }

    @Test
    fun titleFallsBackToFileName() {
        assertEquals("01 Intro", Tags.title(null, "01 Intro.mp3"))
        assertEquals("x", Tags.title(" ", "x"))
        assertEquals("Song", Tags.title("Song", "x.mp3"))
    }

    @Test
    fun folderFromRelativePath() = assertEquals("Music/Artist/Album", Tags.folder("Music/Artist/Album/", null, "external_primary"))

    @Test
    fun folderOnACardIsPrefixed() = assertEquals("1234-5678/Music", Tags.folder("Music/", null, "1234-5678"))

    @Test
    fun folderFromLegacyData() {
        assertEquals("Music/A", Tags.folder(null, "/storage/emulated/0/Music/A/x.mp3", null))
        assertEquals("1234-5678/Music", Tags.folder(null, "/storage/1234-5678/Music/x.mp3", null))
    }

    @Test
    fun storagePathOfAFolder() {
        assertEquals("/storage/emulated/0/Music/A", Tags.storagePath("Music/A", "/storage/emulated/0"))
        assertEquals("/storage/1234-5678/Music", Tags.storagePath("1234-5678/Music", "/storage/emulated/0"))
        assertEquals("/storage/emulated/0", Tags.storagePath("", "/storage/emulated/0"))
    }

    @Test
    fun discAndNumber() {
        assertEquals(2 to 3, Tags.discAndNumber("3/12", "2/2", null))
        assertEquals(0 to 7, Tags.discAndNumber("7", null, null))
        assertEquals(2 to 5, Tags.discAndNumber(null, null, 2005))
        assertEquals(0 to 0, Tags.discAndNumber("x", null, null))
    }

    @Test
    fun searchKeyIgnoresCaseAndYo() = assertEquals(Tags.searchKey("елка"), Tags.searchKey("ЁЛКА"))

    @Test
    fun naturalOrder() = assertEquals(
        listOf("1 c.mp3", "2 b.mp3", "10 a.mp3"),
        listOf("10 a.mp3", "2 b.mp3", "1 c.mp3").sortedWith(NaturalOrder),
    )

    @Test
    fun naturalOrderIgnoresCase() = assertEquals(listOf("a", "B", "c"), listOf("c", "B", "a").sortedWith(NaturalOrder))
}
