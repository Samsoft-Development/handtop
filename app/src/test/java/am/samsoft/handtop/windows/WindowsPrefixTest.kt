package am.samsoft.handtop.windows

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import java.io.File
import java.nio.file.Files

class WindowsPrefixTest {

    private val rootfs: File = Files.createTempDirectory("rootfs").toFile()
    private val users get() = File(rootfs, "root/.wine/drive_c/users/root")

    @After
    fun clean() {
        rootfs.deleteRecursively()
    }

    @Test
    fun registryUsesWayland() {
        val reg = WindowsPrefix.registry()
        assertTrue(reg.startsWith("REGEDIT4"))
        assertTrue("[HKEY_CURRENT_USER\\Software\\Wine\\Drivers]\r\n\"Graphics\"=\"wayland\"" in reg)
    }

    @Test
    fun registrySetsTwoGigabytesOfVideoMemory() {
        // Games check the video memory; Wine has no Adreno in its GPU table, so it would report
        // its placeholder card's.
        val reg = WindowsPrefix.registry()
        assertTrue(reg, reg.contains("[HKEY_CURRENT_USER\\Software\\Wine\\Direct3D]\r\n\"VideoMemorySize\"=\"2048\""))
    }

    @Test
    fun powerPointUsesOfficesRichEdit() {
        // Wine bug 14980: PowerPoint closes itself with Wine's riched20.dll.
        val reg = WindowsPrefix.registry()
        assertTrue(reg, reg.contains(
            "[HKEY_CURRENT_USER\\Software\\Wine\\AppDefaults\\POWERPNT.EXE\\DllOverrides]\r\n\"riched20\"=\"native,builtin\""))
    }

    @Test
    fun officeProgramsSeeWindows7() {
        // On "Windows 8.1+" Office 2010 assumes Aero glass: a black title bar without buttons.
        val programs = WindowsPrefix.OFFICE_PROGRAMS
        assertEquals(11, programs.size)
        assertTrue(programs.containsAll(listOf("WINWORD.EXE", "EXCEL.EXE", "POWERPNT.EXE")))
        val reg = WindowsPrefix.registry()
        for (name in programs) {
            assertTrue(name, reg.contains("[HKEY_CURRENT_USER\\Software\\Wine\\AppDefaults\\$name]\r\n\"Version\"=\"win7\""))
        }
    }

    @Test
    fun noPrefixWideVersion() {
        // A Windows 7 for the whole prefix would also reach games and VS Code.
        var key = ""
        for (line in WindowsPrefix.registry().split("\r\n")) {
            if (line.startsWith("[")) key = line
            if (line.startsWith("\"Version\"=")) assertTrue(key, key.contains("\\AppDefaults\\"))
        }
    }

    @Test
    fun noPrefixNeedsNoImport() {
        assertFalse(WindowsPrefix.registryOutdated(rootfs))
    }

    @Test
    fun prefixWithoutImportedCopyNeedsImport() {
        // Prefixes set up before HandTop kept a copy (0.5.0) get the settings added since.
        prefix()
        assertTrue(WindowsPrefix.registryOutdated(rootfs))
    }

    @Test
    fun importedRegistryIsCurrent() {
        prefix()
        WindowsPrefix.registryImported(rootfs)
        assertFalse(WindowsPrefix.registryOutdated(rootfs))
    }

    @Test
    fun changedSettingsNeedImport() {
        // An update of HandTop that changes its settings imports them again.
        prefix()
        File(rootfs, "root/.wine/.handtop.reg").writeText("REGEDIT4\r\n\r\n[HKEY_CURRENT_USER\\Software\\Wine\\Drivers]\r\n")
        assertTrue(WindowsPrefix.registryOutdated(rootfs))
    }

    private fun prefix() {
        File(rootfs, "root/.wine").mkdirs()
        File(rootfs, "root/.wine/system.reg").writeText("WINE REGISTRY Version 2\n")
    }

    @Test
    fun linuxRootIsHiddenFromDialogs() {
        // Z: is bit 25 of the Explorer NoDrives policy.
        val reg = WindowsPrefix.registry()
        assertTrue("[HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\Policies\\Explorer]\r\n\"NoDrives\"=dword:02000000" in reg)
    }

    @Test
    fun linuxRootFolderIsNotOnTheDesktop() {
        // Wine's shell also shows the Linux root as a «/» folder next to My Computer, for 64- and
        // 32-bit programs: HandTop deletes both namespace entries.
        val reg = WindowsPrefix.registry()
        val namespace = "Microsoft\\Windows\\CurrentVersion\\Explorer\\Desktop\\Namespace\\{9D20AAE8-0625-44B0-9CA7-71889C2254D9}]"
        assertTrue(reg, "[-HKEY_LOCAL_MACHINE\\Software\\$namespace" in reg)
        assertTrue(reg, "[-HKEY_LOCAL_MACHINE\\Software\\Wow6432Node\\$namespace" in reg)
    }

    @Test
    fun phoneFoldersMapToWindowsFolders() {
        assertEquals(
            mapOf("Documents" to "Documents", "Downloads" to "Download", "Music" to "Music", "Pictures" to "Pictures", "Videos" to "Movies"),
            WindowsPrefix.folderLinks(setOf("Documents", "Download", "Music", "Pictures", "Movies", "DCIM")),
        )
    }

    @Test
    fun noPhoneAccessMeansNoLinks() {
        assertEquals(emptyMap<String, String>(), WindowsPrefix.folderLinks(emptySet()))
    }

    @Test
    fun linksNeverReplaceAFolderWithFiles() {
        File(users, "Documents").mkdirs()
        File(users, "Documents/letter.txt").writeText("mine")
        File(users, "Downloads").mkdirs()
        WindowsPrefix.applyLinks(rootfs, mapOf("Documents" to "Documents", "Downloads" to "Download"))
        assertFalse(Files.isSymbolicLink(File(users, "Documents").toPath()))
        assertEquals("mine", File(users, "Documents/letter.txt").readText())
        assertEquals("/sdcard/Download", Files.readSymbolicLink(File(users, "Downloads").toPath()).toString().replace("\\", "/"))
    }

    @Test
    fun foldersWithFilesInsideDriveCAreFound() {
        // «Remove everything» deletes drive C:. Folders that are links to the phone are safe;
        // real folders with the user's files in them are not, and the dialog must name them.
        File(users, "Documents/letters").mkdirs()
        File(users, "Documents/letters/letter.txt").writeText("mine")
        File(users, "Desktop").mkdirs()
        File(users, "Desktop/Notepad++.lnk").writeText("shortcut")
        File(users, "Desktop/desktop.ini").writeText("")
        File(users, "Music").mkdirs()
        val phoneDownloads = File(rootfs, "sdcard/Download").apply { mkdirs() }
        File(phoneDownloads, "setup.exe").writeText("phone file")
        Files.createSymbolicLink(File(users, "Downloads").toPath(), phoneDownloads.toPath())
        File(users, "Pictures").mkdirs()
        File(users, "Pictures/photo.jpg").writeText("jpg")
        assertEquals(listOf("Documents", "Pictures"), WindowsPrefix.foldersWithFiles(rootfs))
    }

    @Test
    fun noPrefixNoFolders() {
        assertEquals(emptyList<String>(), WindowsPrefix.foldersWithFiles(rootfs))
    }

    @Test
    fun linksRepointOldLinks() {
        users.mkdirs()
        Files.createSymbolicLink(File(users, "Music").toPath(), File("/root").toPath())
        WindowsPrefix.applyLinks(rootfs, mapOf("Music" to "Music"))
        assertEquals("/sdcard/Music", Files.readSymbolicLink(File(users, "Music").toPath()).toString().replace("\\", "/"))
    }

    @Test
    fun windowsPathsOnDriveCBecomeLinuxPaths() {
        // Without Wine (winepath would start a wineserver in a proot that kills it on exit).
        val exe = File(rootfs, "root/.wine/drive_c/Program Files/Notepad++/notepad++.exe")
        exe.parentFile!!.mkdirs()
        exe.writeText("MZ")
        val linux = "/root/.wine/drive_c/Program Files/Notepad++/notepad++.exe"
        assertEquals(linux, WindowsPrefix.linuxPath(rootfs, "C:\\Program Files\\Notepad++\\notepad++.exe"))
        // Windows paths ignore case.
        assertEquals(linux, WindowsPrefix.linuxPath(rootfs, "c:\\PROGRAM FILES\\notepad++\\NOTEPAD++.EXE"))
        assertEquals(null, WindowsPrefix.linuxPath(rootfs, "C:\\Program Files\\Gone\\gone.exe"))
        assertEquals(null, WindowsPrefix.linuxPath(rootfs, "C:\\Program Files\\..\\..\\..\\etc\\passwd"))
        assertEquals(null, WindowsPrefix.linuxPath(rootfs, "notepad.exe"))
    }

    @Test
    fun phoneAccessGrantedLaterLinksTheFolders() {
        // wineboot made the folders while HandTop could not read the phone; access comes later.
        File(users, "Documents").mkdirs()
        WindowsPrefix.applyPhone(rootfs, phoneDirs = null)
        assertFalse(Files.isSymbolicLink(File(users, "Documents").toPath()))
        WindowsPrefix.applyPhone(rootfs, phoneDirs = setOf("Documents", "Download"))
        assertEquals("/sdcard/Documents", Files.readSymbolicLink(File(users, "Documents").toPath()).toString().replace("\\", "/"))
        assertEquals("/sdcard/Download", Files.readSymbolicLink(File(users, "Downloads").toPath()).toString().replace("\\", "/"))
    }

    @Test
    fun phoneDriveFollowsAccess() {
        // "d:" is not a valid file name on a Windows build machine (fine on Android and Linux).
        assumeFalse(System.getProperty("os.name").startsWith("Windows"))
        WindowsPrefix.applyDrives(rootfs, phone = true)
        val d = File(rootfs, "root/.wine/dosdevices/d:").toPath()
        assertEquals("/sdcard", Files.readSymbolicLink(d).toString().replace("\\", "/"))
        WindowsPrefix.applyDrives(rootfs, phone = false)
        assertFalse(Files.exists(d, java.nio.file.LinkOption.NOFOLLOW_LINKS))
    }
}
