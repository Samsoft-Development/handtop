package am.samsoft.handtop.windows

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
    fun batchFileShortcutsAreFound() {
        // AssaultCube's installer starts the game through a .bat; Windows lists it like any program.
        copyFixture("AssaultCube 1.3.0.2.lnk", File(programs, "AssaultCube 1.3.0.2/AssaultCube 1.3.0.2.lnk"))
        val found = WindowsMenu.shortcuts(rootfs)
        assertEquals(listOf("AssaultCube 1.3.0.2"), found.map { it.name })
        assertEquals("C:\\Program Files (x86)\\AssaultCube 1.3.0.2\\assaultcube.bat", found[0].target)
        assertEquals("C:\\Program Files (x86)\\AssaultCube 1.3.0.2\\docs\\images\\favicon.ico", found[0].icon)
    }

    @Test
    fun iconComesFromTheShortcutsOwnIconFirst() {
        // As in Windows: the shortcut's icon (an .ico or a program), else the program it starts.
        val bat = WindowsMenu.Shortcut("AC", "/ac.lnk", "C:\\AC\\assaultcube.bat", "C:\\AC\\favicon.ico")
        assertEquals(listOf("C:\\AC\\favicon.ico"), WindowsMenu.iconSources(bat))
        val exe = WindowsMenu.Shortcut("7-Zip", "/7z.lnk", "C:\\7-Zip\\7zFM.exe")
        assertEquals(listOf("C:\\7-Zip\\7zFM.exe"), WindowsMenu.iconSources(exe))
        val otherExe = WindowsMenu.Shortcut("Game", "/game.lnk", "C:\\Game\\start.cmd", "C:\\Game\\game.exe")
        assertEquals(listOf("C:\\Game\\game.exe"), WindowsMenu.iconSources(otherExe))
        // Icons inside a .dll need an index HandTop does not read: the program's own icon then.
        val dll = WindowsMenu.Shortcut("Tool", "/tool.lnk", "C:\\Tool\\tool.exe", "C:\\windows\\system32\\shell32.dll")
        assertEquals(listOf("C:\\Tool\\tool.exe"), WindowsMenu.iconSources(dll))
        val plain = WindowsMenu.Shortcut("Script", "/run.lnk", "C:\\Script\\run.cmd")
        assertEquals(emptyList<String>(), WindowsMenu.iconSources(plain))
        // Both, in order; the program again only once.
        val both = WindowsMenu.Shortcut("Excel", "/x.lnk", "C:\\Office\\EXCEL.EXE", "C:\\Installer\\xlicons.exe")
        assertEquals(listOf("C:\\Installer\\xlicons.exe", "C:\\Office\\EXCEL.EXE"), WindowsMenu.iconSources(both))
        val same = WindowsMenu.Shortcut("Excel", "/x.lnk", "C:\\Office\\EXCEL.EXE", "C:\\Office\\EXCEL.EXE")
        assertEquals(listOf("C:\\Office\\EXCEL.EXE"), WindowsMenu.iconSources(same))
    }

    private val excelLnk = WindowsMenu.Shortcut(
        "Microsoft Excel 2010", "/excel.lnk",
        "C:\\Program Files (x86)\\Microsoft Office\\Office14\\EXCEL.EXE",
        "C:\\windows\\Installer\\{90140000-0011-0000-0000-0000000FF1CE}\\xlicons.exe",
    )
    private val installerDir get() = File(rootfs, "root/.wine/drive_c/windows/Installer/{90140000-0011-0000-0000-0000000FF1CE}")
    private val excelExe get() = File(rootfs, "root/.wine/drive_c/Program Files (x86)/Microsoft Office/Office14/EXCEL.EXE")

    private fun file(f: File) {
        f.parentFile.mkdirs()
        f.writeBytes(byteArrayOf(0x4D, 0x5A))
    }

    @Test
    fun officeIconFallsBackToProgram() {
        // Office's shortcuts take their icon from C:\windows\Installer\{product}, which Wine's
        // installer leaves empty; the program itself has the icon.
        installerDir.mkdirs()
        file(excelExe)
        assertEquals(excelLnk.target, WindowsMenu.iconOnDisk(rootfs, excelLnk))
    }

    @Test
    fun shortcutIconWinsWhenPresent() {
        file(File(installerDir, "xlicons.exe"))
        file(excelExe)
        assertEquals(excelLnk.icon, WindowsMenu.iconOnDisk(rootfs, excelLnk))
    }

    @Test
    fun noIconOnDisk() {
        installerDir.mkdirs()
        assertEquals(null, WindowsMenu.iconOnDisk(rootfs, excelLnk))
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
