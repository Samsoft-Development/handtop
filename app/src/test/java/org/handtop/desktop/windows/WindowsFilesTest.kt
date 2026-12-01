package org.handtop.desktop.windows

import org.handtop.desktop.linux.LinuxApps
import org.handtop.desktop.windows.WindowsFiles.Kind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

class WindowsFilesTest {

    private val dir: File = Files.createTempDirectory("files").toFile()

    @After
    fun clean() {
        dir.deleteRecursively()
    }

    @Test
    fun kindsAreCaseInsensitive() {
        assertEquals(Kind.PROGRAM, WindowsFiles.kind("SETUP.EXE"))
        assertEquals(Kind.PROGRAM, WindowsFiles.kind("office.msi"))
        assertEquals(Kind.PROGRAM, WindowsFiles.kind("run.bat"))
        assertEquals(Kind.PROGRAM, WindowsFiles.kind("Word.lnk"))
        assertEquals(Kind.DISC_IMAGE, WindowsFiles.kind("office.ISO"))
        assertNull(WindowsFiles.kind("a.txt"))
        assertNull(WindowsFiles.kind("exe"))
    }

    @Test
    fun extractTargetAvoidsExistingFolders() {
        val iso = File(dir, "Office 2016.iso")
        assertEquals(File(dir, "Office 2016"), WindowsFiles.extractTarget(iso) { false })
        val taken = setOf(File(dir, "Office 2016"), File(dir, "Office 2016 (2)"))
        assertEquals(File(dir, "Office 2016 (3)"), WindowsFiles.extractTarget(iso) { it in taken })
    }

    @Test
    fun setupPrefersAutorun() {
        File(dir, "setup").mkdirs()
        File(dir, "setup/install.exe").writeText("x")
        File(dir, "setup.exe").writeText("x")
        File(dir, "autorun.inf").writeText("[autorun]\r\nicon=setup.ico\r\nopen=setup\\install.exe /x\r\n")
        assertEquals(File(dir, "setup/install.exe"), WindowsFiles.setupIn(dir))
    }

    @Test
    fun setupFallsBackToSetupExe() {
        File(dir, "Setup.EXE").writeText("x")
        File(dir, "readme.exe").writeText("x")
        assertEquals(File(dir, "Setup.EXE"), WindowsFiles.setupIn(dir))
    }

    @Test
    fun aSingleProgramIsTheSetup() {
        File(dir, "install-me.exe").writeText("x")
        assertEquals(File(dir, "install-me.exe"), WindowsFiles.setupIn(dir))
        File(dir, "other.exe").writeText("x")
        assertNull(WindowsFiles.setupIn(dir))
    }

    @Test
    fun runCommandQuotesAnyPath() {
        assertEquals(
            "handtop-windows run '/sdcard/Download/Установка it'\\''s.exe'",
            LinuxApps.commandFor(WindowsRun.app(), listOf("/sdcard/Download/Установка it's.exe")),
        )
    }
}
