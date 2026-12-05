package org.handtop.desktop.shell.start

import org.handtop.desktop.linux.LinuxApp
import org.junit.Assert.assertEquals
import org.junit.Test

class StartCatalogTest {

    private fun app(id: String, name: String, vararg cats: String) =
        LinuxApp(id, name, null, id, false, null, name.lowercase(), null, categories = cats.toList())

    @Test
    fun windowsAppsGoToTheWindowsSection() =
        assertEquals(listOf(LinuxSection.WINDOWS), StartCatalog.sectionsOf(listOf("X-HandTop-Windows")))

    @Test
    fun firefoxIsInInternet() = assertEquals(listOf(LinuxSection.INTERNET), StartCatalog.sectionsOf(listOf("Network", "WebBrowser")))

    @Test
    fun audioAndVideoAreMultimediaOnce() =
        assertEquals(listOf(LinuxSection.MULTIMEDIA), StartCatalog.sectionsOf(listOf("AudioVideo", "Audio", "Player")))

    @Test
    fun programInTwoSectionsShowsInBoth() =
        assertEquals(listOf(LinuxSection.OFFICE, LinuxSection.DEVELOPMENT), StartCatalog.sectionsOf(listOf("Development", "Office")))

    @Test
    fun settingsCategoryIsPreferences() =
        assertEquals(listOf(LinuxSection.SYSTEM, LinuxSection.PREFERENCES), StartCatalog.sectionsOf(listOf("Settings", "System")))

    @Test
    fun unknownOrNoCategoryIsOther() {
        assertEquals(listOf(LinuxSection.OTHER), StartCatalog.sectionsOf(listOf("X-Custom")))
        assertEquals(listOf(LinuxSection.OTHER), StartCatalog.sectionsOf(emptyList()))
    }

    @Test
    fun sectionsKeepOrderAndHideEmpty() = assertEquals(
        listOf(LinuxSection.INTERNET, LinuxSection.OFFICE, LinuxSection.GRAPHICS, LinuxSection.ACCESSORIES),
        StartCatalog.sections(
            listOf(app("m", "Mousepad", "Utility"), app("g", "GIMP", "Graphics"), app("w", "Writer", "Office"), app("f", "Firefox", "Network")),
        ).keys.toList(),
    )

    @Test
    fun sectionListsAreByName() = assertEquals(
        listOf("Firefox", "thunderbird"),
        StartCatalog.sections(listOf(app("t", "thunderbird", "Network"), app("f", "Firefox", "Network")))[LinuxSection.INTERNET]!!.map { it.name },
    )

    @Test
    fun allProgramsStartWithHandTop() = assertEquals(
        listOf("builtin:linux_terminal", "builtin:android_terminal", "builtin:files", "builtin:music", "linux:a", "linux:b"),
        StartCatalog.allPrograms(listOf(app("b", "Beta"), app("a", "Alpha"))).map { it.key },
    )

    @Test
    fun searchMatchesEveryWord() {
        val writer = app("w", "LibreOffice Writer")
        val calc = app("c", "LibreOffice Calc")
        val found = StartCatalog.search(listOf(StartItem.Linux(writer), StartItem.Linux(calc), StartItem.HandTop("files")), "libre  WRITER") { "Files" }
        assertEquals(listOf("linux:w"), found.map { it.key })
        assertEquals(listOf("builtin:files"), StartCatalog.search(listOf(StartItem.HandTop("files")), "fil") { "Files" }.map { it.key })
    }

    @Test
    fun resolveDropsMissingAndUnknown() = assertEquals(
        listOf("builtin:files", "linux:f"),
        StartCatalog.resolve(listOf("builtin:files", "linux:gone", "linux:f", "builtin:radio"), listOf(app("f", "Firefox"))).map { it.key },
    )

    @Test
    fun resolveWithoutLinuxKeepsHandTopOnly() =
        assertEquals(listOf("builtin:music"), StartCatalog.resolve(listOf("linux:f", "builtin:music"), emptyList()).map { it.key })

    @Test
    fun pageFallsBackToFavoritesWhenItsSectionIsGone() {
        assertEquals(StartPage.Favorites, StartCatalog.keepPage(StartPage.Section(LinuxSection.GAMES), setOf(LinuxSection.OFFICE)))
        assertEquals(StartPage.Section(LinuxSection.OFFICE), StartCatalog.keepPage(StartPage.Section(LinuxSection.OFFICE), setOf(LinuxSection.OFFICE)))
        assertEquals(StartPage.Recent, StartCatalog.keepPage(StartPage.Recent, emptySet()))
    }
}
