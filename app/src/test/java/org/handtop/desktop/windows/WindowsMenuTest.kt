package org.handtop.desktop.windows

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class WindowsMenuTest {

    private val rootfs: File = Files.createTempDirectory("rootfs").toFile()
    private val programs get() = File(rootfs, "root/.wine/drive_c/ProgramData/Microsoft/Windows/Start Menu/Programs")
    private val apps get() = File(rootfs, "root/.local/share/applications")

    @After
    fun clean() {
        rootfs.deleteRecursively()
    }

    private fun copyFixture(name: String, to: File) {
        to.parentFile.mkdirs()
        File("src/test/resources/windows/$name").copyTo(to)
    }

    @Test
    fun findsShortcutsInStartMenuFolders() {
        copyFixture("7-Zip File Manager.lnk", File(programs, "7-Zip/7-Zip File Manager.lnk"))
        copyFixture("Notepad++.lnk", File(programs, "Notepad++.lnk"))
        val found = WindowsMenu.shortcuts(rootfs).sortedBy { it.name }
        assertEquals(listOf("7-Zip File Manager", "Notepad++"), found.map { it.name })
        assertEquals("/root/.wine/drive_c/ProgramData/Microsoft/Windows/Start Menu/Programs/7-Zip/7-Zip File Manager.lnk", found[0].lnk)
        assertEquals("C:\\Program Files (x86)\\7-Zip\\7zFM.exe", found[0].target)
    }

    @Test
    fun uninstallLinksAreSkipped() {
        copyFixture("Notepad++.lnk", File(programs, "Notepad++/Uninstall Notepad++.lnk"))
        copyFixture("Notepad++.lnk", File(programs, "Удалить программу.lnk"))
        assertEquals(emptyList<WindowsMenu.Shortcut>(), WindowsMenu.shortcuts(rootfs))
    }

    @Test
    fun desktopEntryRunsTheShortcut() {
        val s = WindowsMenu.Shortcut(
            "7-Zip File Manager",
            "/root/.wine/drive_c/ProgramData/Microsoft/Windows/Start Menu/Programs/7-Zip/7-Zip File Manager.lnk",
            "C:\\Program Files\\7-Zip\\7zFM.exe",
        )
        val entry = WindowsMenu.desktopEntry(s, "/root/.cache/handtop-windows/icons/7-zip-file-manager.png")
        assertTrue(entry, entry.startsWith("[Desktop Entry]\n"))
        assertTrue(entry, "\nType=Application\n" in entry)
        assertTrue(entry, "\nName=7-Zip File Manager\n" in entry)
        assertTrue(entry, "\nExec=handtop-windows run '/root/.wine/drive_c/ProgramData/Microsoft/Windows/Start Menu/Programs/7-Zip/7-Zip File Manager.lnk'\n" in entry)
        assertTrue(entry, "\nCategories=X-HandTop-Windows;\n" in entry)
        assertTrue(entry, "\nIcon=/root/.cache/handtop-windows/icons/7-zip-file-manager.png\n" in entry)
    }

    @Test
    fun fileNamesAreOursAndSafe() {
        val s = WindowsMenu.Shortcut("Notepad++ (x64) / Ü", "/x.lnk", "C:\\x.exe")
        val name = WindowsMenu.fileName(s)
        assertTrue(name, name.startsWith(WindowsMenu.FILE_PREFIX))
        assertTrue(name, name.endsWith(".desktop"))
        assertFalse(name, "/" in name || " " in name)
    }

    @Test
    fun syncRemovesEntriesWhoseShortcutIsGone() {
        apps.mkdirs()
        File(apps, "handtop-windows-old.desktop").writeText("[Desktop Entry]\n")
        File(apps, "mousepad.desktop").writeText("[Desktop Entry]\n")
        WindowsMenu.writeEntries(rootfs, mapOf("handtop-windows-new.desktop" to "[Desktop Entry]\nName=New\n"))
        assertFalse(File(apps, "handtop-windows-old.desktop").exists())
        assertTrue(File(apps, "mousepad.desktop").exists())
        assertEquals("[Desktop Entry]\nName=New\n", File(apps, "handtop-windows-new.desktop").readText())
    }

    @Test
    fun fingerprintChangesWhenAProgramIsInstalledAnyWay() {
        File(rootfs, "root/.wine").mkdirs()
        val reg = File(rootfs, "root/.wine/system.reg")
        reg.writeText("WINE REGISTRY Version 2\n")
        reg.setLastModified(1_000_000L)
        copyFixture("Notepad++.lnk", File(programs, "Notepad++.lnk"))
        val before = WindowsMenu.fingerprint(rootfs)
        assertEquals(before, WindowsMenu.fingerprint(rootfs))

        // Other files in the menu folders do not count.
        File(programs, "desktop.ini").writeText("[.ShellClassInfo]\n")
        assertEquals(before, WindowsMenu.fingerprint(rootfs))

        // An installer run from the terminal adds its shortcut into a subfolder.
        copyFixture("7-Zip File Manager.lnk", File(programs, "7-Zip/7-Zip File Manager.lnk"))
        val withShortcut = WindowsMenu.fingerprint(rootfs)
        assertTrue(withShortcut != before)

        // Its file types land in the registry when Wine saves it.
        reg.setLastModified(2_000_000L)
        assertTrue(WindowsMenu.fingerprint(rootfs) != withShortcut)
    }
}
