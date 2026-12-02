package org.handtop.desktop.windows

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
    fun linksRepointOldLinks() {
        users.mkdirs()
        Files.createSymbolicLink(File(users, "Music").toPath(), File("/root").toPath())
        WindowsPrefix.applyLinks(rootfs, mapOf("Music" to "Music"))
        assertEquals("/sdcard/Music", Files.readSymbolicLink(File(users, "Music").toPath()).toString().replace("\\", "/"))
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
