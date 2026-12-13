package am.samsoft.handtop.windows

import am.samsoft.handtop.linux.LinuxPaths
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Paths

/**
 * The one Wine prefix (the "Windows computer", drive C:) at [DIR] inside Linux, and what
 * HandTop sets in it: Wine's Wayland driver (the only one that gets Android keyboard text in
 * any language), the phone's storage as drive D:, the Linux root (Z:) hidden from open/save
 * dialogs, and Windows' own folders (Documents, Downloads…) pointing at the phone's.
 */
object WindowsPrefix {

    /** Inside the root filesystem. */
    const val DIR = "root/.wine"
    /** Wine names the user's folder after USER, which HandTop sets to root. */
    private const val USER_DIR = "$DIR/drive_c/users/root"
    private const val PHONE = LinuxPaths.PHONE

    /** Windows folder → the phone's folder (Android's standard names), in this order. */
    private val FOLDERS = listOf(
        "Documents" to "Documents",
        "Downloads" to "Download",
        "Music" to "Music",
        "Pictures" to "Pictures",
        "Videos" to "Movies",
    )

    /**
     * Office's programs (2010 and later): Word, Excel, PowerPoint, Outlook, Access, Publisher,
     * OneNote, InfoPath, SharePoint Workspace, Visio, Project. Wine matches `AppDefaults` by
     * the file name, ignoring case.
     */
    val OFFICE_PROGRAMS = listOf(
        "WINWORD.EXE", "EXCEL.EXE", "POWERPNT.EXE", "OUTLOOK.EXE", "MSACCESS.EXE", "MSPUB.EXE",
        "ONENOTE.EXE", "INFOPATH.EXE", "GROOVE.EXE", "VISIO.EXE", "WINPROJ.EXE",
    )

    /** HandTop's settings for the prefix, for `regedit /S` (REGEDIT4, CRLF). */
    fun registry(): String = (listOf(
        "REGEDIT4",
        "",
        "[HKEY_CURRENT_USER\\Software\\Wine\\Drivers]",
        "\"Graphics\"=\"wayland\"",
        "",
        // Games check the video memory. Wine's GPU table has no Adreno, so without this it
        // reports its placeholder card's; the phone's memory is shared, 2 GB is a fair share.
        "[HKEY_CURRENT_USER\\Software\\Wine\\Direct3D]",
        "\"VideoMemorySize\"=\"2048\"",
        "",
        // Wine bug 14980: PowerPoint lays out text with CreateTextBoxLayout, which only Office's
        // own RichEdit has; with Wine's it closes itself. Wine's stays the fallback.
        "[HKEY_CURRENT_USER\\Software\\Wine\\AppDefaults\\POWERPNT.EXE\\DllOverrides]",
        "\"riched20\"=\"native,builtin\"",
        "",
    ) + OFFICE_PROGRAMS.flatMap { name ->
        // On "Windows 8.1 and later" Wine reports desktop composition, so Office 2010 assumes
        // Aero glass: it paints a black title bar and leaves the window buttons to Windows.
        listOf("[HKEY_CURRENT_USER\\Software\\Wine\\AppDefaults\\$name]", "\"Version\"=\"win7\"", "")
    } + listOf(
        // Z: (the whole Linux system) stays usable for paths, but dialogs do not offer it.
        "[HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\Policies\\Explorer]",
        "\"NoDrives\"=dword:02000000",
        "",
        // Wine's shell also offers the Linux root as a «/» folder on the Desktop (64- and 32-bit
        // views). wineboot puts it back on every prefix update, and HandTop removes it again.
        "[-HKEY_LOCAL_MACHINE\\Software\\$UNIX_ROOT_NAMESPACE]",
        "",
        "[-HKEY_LOCAL_MACHINE\\Software\\Wow6432Node\\$UNIX_ROOT_NAMESPACE]",
        "",
    )).joinToString("\r\n")

    /** The copy of [registry] last imported into the prefix: an update of HandTop may change it. */
    private const val IMPORTED = "$DIR/.handtop.reg"

    /** True when the prefix exists and [registry] changed since it was last imported there. */
    fun registryOutdated(rootfs: File): Boolean {
        if (!File(rootfs, "$DIR/system.reg").isFile) return false
        val imported = File(rootfs, IMPORTED)
        return try {
            !imported.isFile || imported.readText() != registry()
        } catch (_: IOException) {
            true
        }
    }

    /** Remembers that the prefix has [registry] as it is now. */
    fun registryImported(rootfs: File) {
        File(rootfs, IMPORTED).writeText(registry())
    }

    private const val UNIX_ROOT_NAMESPACE =
        "Microsoft\\Windows\\CurrentVersion\\Explorer\\Desktop\\Namespace\\{9D20AAE8-0625-44B0-9CA7-71889C2254D9}"

    /**
     * The user's Windows folders (Desktop and those of [FOLDERS]) that are real folders inside
     * drive C: with files in them, in that order: «Remove everything» would delete them. Links
     * to the phone's folders are not followed; shortcuts (`.lnk`) and `desktop.ini` do not count.
     */
    fun foldersWithFiles(rootfs: File): List<String> =
        (listOf("Desktop") + FOLDERS.map { it.first }).filter { name ->
            val path = File(rootfs, "$USER_DIR/$name").toPath()
            if (Files.isSymbolicLink(path) || !Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) return@filter false
            try {
                Files.walk(path).use { files ->
                    files.anyMatch { f ->
                        val file = f.fileName.toString().lowercase()
                        Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS) && !file.endsWith(".lnk") && file != "desktop.ini"
                    }
                }
            } catch (_: IOException) {
                true // unreadable: assume it holds something
            } catch (_: java.io.UncheckedIOException) {
                true
            }
        }

    /**
     * The Linux path (inside Linux, starting with `/`) of [windowsPath], a file on drive C:, found
     * the way Windows does: ignoring case. Null when it is not on C: or does not exist. Done
     * without Wine: `winepath` would start a wineserver in its own proot, which kills it on exit.
     */
    fun linuxPath(rootfs: File, windowsPath: String): String? {
        val match = Regex("^[cC]:[\\\\/](.*)$").find(windowsPath) ?: return null
        var dir = File(rootfs, "$DIR/drive_c")
        for (part in match.groupValues[1].split('\\', '/').filter { it.isNotEmpty() }) {
            if (part == "." || part == "..") return null
            dir = dir.listFiles()?.firstOrNull { it.name.equals(part, ignoreCase = true) } ?: return null
        }
        if (!dir.isFile) return null
        return "/" + dir.relativeTo(rootfs).invariantSeparatorsPath
    }

    /** The Windows folders to point at phone folders that exist (names as in [phoneDirs]). */
    fun folderLinks(phoneDirs: Set<String>): Map<String, String> =
        FOLDERS.filter { it.second in phoneDirs }.toMap()

    /**
     * Points each Windows folder in [links] at `/sdcard/<phone folder>`: an old link or an
     * empty folder is replaced; a folder with files in it is left alone (never lose anything).
     */
    fun applyLinks(rootfs: File, links: Map<String, String>) {
        val users = File(rootfs, USER_DIR)
        users.mkdirs()
        for ((windows, phone) in links) {
            val folder = File(users, windows)
            val path = folder.toPath()
            try {
                when {
                    Files.isSymbolicLink(path) -> Files.delete(path)
                    folder.isDirectory -> if (folder.list().isNullOrEmpty()) folder.delete() else continue
                    folder.exists() -> continue
                }
                Files.createSymbolicLink(path, Paths.get("$PHONE/$phone"))
            } catch (e: IOException) {
                // Left as it is: the program still has a folder there.
            }
        }
    }

    /** Drive D: is the phone's storage while HandTop may read it, and gone otherwise. */
    fun applyDrives(rootfs: File, phone: Boolean) {
        val devices = File(rootfs, "$DIR/dosdevices")
        devices.mkdirs()
        try {
            val d = File(devices, "d:").toPath()
            if (Files.exists(d, LinkOption.NOFOLLOW_LINKS)) Files.delete(d)
            if (phone) Files.createSymbolicLink(d, Paths.get(PHONE))
        } catch (_: IOException) {
        } catch (_: java.nio.file.InvalidPathException) {
            // "d:" is not a file name everywhere (a Windows build machine); Android takes it.
        }
    }

    /**
     * Drive D: and the folder links for the phone access HandTop has now: [phoneDirs] are the
     * phone's standard folders that exist, null without access. Cheap and safe to repeat, so
     * access granted (or taken) after the setup shows at the next menu sync.
     */
    fun applyPhone(rootfs: File, phoneDirs: Set<String>?) {
        applyDrives(rootfs, phoneDirs != null)
        if (phoneDirs != null) applyLinks(rootfs, folderLinks(phoneDirs))
    }
}
