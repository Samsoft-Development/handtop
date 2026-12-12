package am.samsoft.handtop.windows

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import am.samsoft.handtop.files.FileKinds
import am.samsoft.handtop.linux.DistroCommands
import am.samsoft.handtop.linux.LinuxApps
import am.samsoft.handtop.linux.LinuxEnv
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * Windows programs in HandTop's Start menu. Installers put shortcuts (`.lnk`) into the Windows
 * Start menu folders of the prefix; Wine's own menu builder is not in the package, so HandTop
 * writes a `.desktop` entry for each shortcut (with the program's icon) into the folder its
 * Linux menu reads. Those entries carry [CATEGORY]: Start shows them in its «Windows» section.
 * Entries whose shortcut is gone (an uninstalled program) are removed at the next [sync].
 */
object WindowsMenu {

    const val FILE_PREFIX = "handtop-windows-"
    const val CATEGORY = "X-HandTop-Windows"

    /**
     * A Start menu shortcut: its name, the `.lnk` file (a path inside Linux), what it starts and
     * its own icon, if it names one (Windows paths).
     */
    data class Shortcut(val name: String, val lnk: String, val target: String, val icon: String? = null)

    private val MENU_DIRS = listOf(
        "${WindowsPrefix.DIR}/drive_c/ProgramData/Microsoft/Windows/Start Menu/Programs",
        "${WindowsPrefix.DIR}/drive_c/users/root/AppData/Roaming/Microsoft/Windows/Start Menu/Programs",
    )
    private const val APPS = "root/.local/share/applications"
    private const val ICONS = "root/.cache/handtop-windows/icons"
    private const val ICON_PX = 64
    /** What a program's shortcut may start: a program, or a batch file that starts one (AssaultCube). */
    private val STARTS = Regex("\\.(exe|bat|cmd)$", RegexOption.IGNORE_CASE)
    /** Uninstallers and the like do not belong in a program menu. */
    private val SKIP = Regex("uninstall|удал", RegexOption.IGNORE_CASE)

    /** The programs' shortcuts in the prefix's Start menu folders. */
    fun shortcuts(rootfs: File): List<Shortcut> {
        val found = ArrayList<Shortcut>()
        for (dir in MENU_DIRS) {
            val root = File(rootfs, dir)
            if (!root.isDirectory) continue
            root.walkTopDown().filter { it.isFile && it.name.endsWith(".lnk", ignoreCase = true) }.forEach { file ->
                val name = file.name.dropLast(4)
                if (SKIP.containsMatchIn(name)) return@forEach
                val link = try {
                    LnkFile.parse(file.readBytes())
                } catch (_: IOException) {
                    null
                } ?: return@forEach
                val target = link.target ?: return@forEach
                if (!STARTS.containsMatchIn(target)) return@forEach
                found += Shortcut(name, "/" + file.relativeTo(rootfs).invariantSeparatorsPath, target, link.iconLocation)
            }
        }
        return found.distinctBy { fileName(it) }
    }

    fun fileName(s: Shortcut): String = FILE_PREFIX + slug(s.name) + ".desktop"

    fun desktopEntry(s: Shortcut, icon: String?): String = buildString {
        append("[Desktop Entry]\n")
        append("Type=Application\n")
        append("Name=").append(s.name.replace('\n', ' ')).append('\n')
        append("Exec=handtop-windows run ").append(quote(s.lnk)).append('\n')
        append("Categories=").append(CATEGORY).append(";\n")
        if (icon != null) append("Icon=").append(icon).append('\n')
    }

    /** Writes [wanted] (file name → text) and removes every other HandTop Windows entry. */
    fun writeEntries(rootfs: File, wanted: Map<String, String>): Boolean {
        val dir = File(rootfs, APPS)
        dir.mkdirs()
        var changed = false
        dir.listFiles { f -> f.name.startsWith(FILE_PREFIX) && f.name.endsWith(".desktop") && f.name !in wanted }
            ?.forEach { if (it.delete()) changed = true }
        for ((name, text) in wanted) {
            val file = File(dir, name)
            if (file.isFile && file.readText() == text) continue
            file.writeText(text)
            changed = true
        }
        return changed
    }

    /** What the Start menu folders and the registry looked like at the last [sync] ([fingerprint]). */
    @Volatile
    private var lastSeen: String? = null

    /**
     * The prefix's Start menu shortcuts and registry files with their sizes and times. It changes
     * when a program is installed or removed, however its installer was started.
     */
    fun fingerprint(rootfs: File): String = buildString {
        for (dir in MENU_DIRS) {
            val root = File(rootfs, dir)
            if (!root.isDirectory) continue
            root.walkTopDown().filter { it.isFile && it.name.endsWith(".lnk", ignoreCase = true) }
                .map { "${it.relativeTo(rootfs).invariantSeparatorsPath} ${it.length()} ${it.lastModified()}" }
                .sorted().forEach { append(it).append('\n') }
        }
        for (name in listOf("system.reg", "user.reg")) {
            val reg = File(rootfs, "${WindowsPrefix.DIR}/$name")
            append(name).append(' ').append(reg.length()).append(' ').append(reg.lastModified()).append('\n')
        }
    }

    /**
     * For a menu about to list the programs (Start, Linux apps): [sync] if programs may have come
     * or gone since the last one, e.g. installed from the terminal. Off the main thread; never throws.
     */
    fun syncBeforeListing(context: Context) {
        if (!WindowsPackage.isInstalled(context) || WindowsSetup.isRunning) return
        try {
            if (fingerprint(LinuxEnv.rootfs(context)) != lastSeen) sync(context)
        } catch (e: Exception) {
            Log.w(TAG, "menu sync failed", e)
        }
    }

    /**
     * Brings HandTop's Windows entries up to date (shortcuts, their icons, file types) and
     * rescans the menu. Runs Linux commands: call it off the main thread. One at a time.
     */
    @Synchronized
    fun sync(context: Context): Boolean {
        val rootfs = LinuxEnv.rootfs(context)
        // The setup's last step runs it before the package counts as installed.
        if (WindowsPackage.packageVersion(rootfs) == null) return false
        // Taken first: a program installed while this runs is caught by the next look.
        val seen = fingerprint(rootfs)
        lastSeen = null
        val changed = syncEntries(context, rootfs)
        lastSeen = seen
        return changed
    }

    private fun syncEntries(context: Context, rootfs: File): Boolean {
        // HandTop's registry settings changed by an update (2 GB of video memory after 0.5.0).
        WindowsSetup.refreshRegistry(context, rootfs, File(rootfs, "tmp/handtop-windows-menu.log"))
        // Phone access granted (or taken) since the setup: drive D: and the folder links follow.
        if (File(rootfs, "${WindowsPrefix.DIR}/system.reg").isFile) WindowsPrefix.applyPhone(rootfs, WindowsSetup.phoneFoldersIfAllowed(context))
        val wanted = LinkedHashMap<String, String>()
        val shortcuts = shortcuts(rootfs)
        val icons = HashMap<String, String?>()
        for (s in shortcuts) {
            val icon = icon(context, rootfs, s)
            icons[s.target.lowercase(Locale.ROOT)] = icon
            wanted[fileName(s)] = desktopEntry(s, icon)
        }
        // «Open with»: one hidden entry per program, named like its Start entry when it has one.
        for ((exe, list) in associations(rootfs).groupBy { it.exe.lowercase(Locale.ROOT) }) {
            val mimes = list.map { FileKinds.mimeOf(File("file.${it.extension}"), false) }
                .filter { it != "application/octet-stream" }.distinct()
            if (mimes.isEmpty()) continue
            val shortcut = shortcuts.firstOrNull { it.target.lowercase(Locale.ROOT) == exe }
            val name = shortcut?.name ?: list.first().name
            val text = WindowsAssociations.desktopEntry(list.first().exe, name, mimes) +
                (icons[exe]?.let { "Icon=$it\n" } ?: "")
            wanted["${FILE_PREFIX}open-${slug(name)}.desktop"] = text
        }
        val changed = writeEntries(rootfs, wanted)
        LinuxApps.scan(context)
        return changed
    }

    /** The programs' file types from the prefix's registry (empty if it cannot be read). */
    private fun associations(rootfs: File): List<WindowsAssociations.Association> = try {
        val prefix = File(rootfs, WindowsPrefix.DIR)
        WindowsAssociations.parse(
            File(prefix, "system.reg").takeIf { it.isFile }?.readText() ?: "",
            File(prefix, "user.reg").takeIf { it.isFile }?.readText() ?: "",
        )
    } catch (e: IOException) {
        emptyList()
    }

    /** [sync] on its own thread. */
    fun syncLater(context: Context) {
        val app = context.applicationContext
        Thread({
            try {
                sync(app)
            } catch (e: Exception) {
                Log.w(TAG, "menu sync failed", e)
            }
        }, "windows-menu").start()
    }

    /**
     * Where an entry's icon can come from (Windows paths), in order, as in Windows: the
     * shortcut's own icon when it is an .ico file or a program, then the program it starts.
     * Icons inside a .dll need an index HandTop does not read, so they are left out.
     */
    fun iconSources(s: Shortcut): List<String> = listOfNotNull(
        s.icon?.takeIf { it.endsWith(".ico", ignoreCase = true) || it.endsWith(".exe", ignoreCase = true) },
        s.target.takeIf { it.endsWith(".exe", ignoreCase = true) },
    ).distinctBy { it.lowercase() }

    /**
     * The first of [iconSources] that is on disk, or null. Office's shortcuts point into
     * `C:\windows\Installer\{product}`, which Wine's installer leaves empty: the program's own
     * icon is used then.
     */
    fun iconOnDisk(rootfs: File, s: Shortcut): String? =
        iconSources(s).firstOrNull { WindowsPrefix.linuxPath(rootfs, it) != null }

    /**
     * The program's icon as a PNG inside Linux (made once), or null if it has none: an .ico
     * file is read as it is; from a program, the package copies its .ico out of the .exe.
     * Android decodes it (its largest image). A program without one is remembered
     * (`<name>.none`), not asked again at every sync.
     */
    private fun icon(context: Context, rootfs: File, s: Shortcut): String? {
        val name = slug(s.name)
        val path = "/$ICONS/$name.png"
        val png = File(rootfs, path.removePrefix("/"))
        if (png.isFile && png.length() > 0) return path
        png.parentFile?.mkdirs()
        val none = File(png.parentFile, "$name.none")
        if (none.isFile) return null
        val source = iconOnDisk(rootfs, s) ?: return null
        val file = WindowsPrefix.linuxPath(rootfs, source) ?: return null
        if (source.endsWith(".ico", ignoreCase = true)) return if (savePng(File(rootfs, file.removePrefix("/")), png)) path else null
        val ico = File(png.parentFile, "$name.ico")
        val log = File(rootfs, "tmp/handtop-windows-menu.log")
        try {
            val code = DistroCommands.run(context, log, "handtop-windows icon ${shellQuote(file)} ${shellQuote("/$ICONS/$name.ico")}") { _, _ -> }
            if (code != 0 || !ico.isFile) {
                none.writeText("")
                return null
            }
            return if (savePng(ico, png)) path else null
        } catch (e: IOException) {
            Log.w(TAG, "no icon for ${s.name}", e)
            return null
        } finally {
            ico.delete()
        }
    }

    /** [ico] decoded and saved as an [ICON_PX] PNG; false when Android cannot read it. */
    private fun savePng(ico: File, png: File): Boolean {
        val bitmap = BitmapFactory.decodeFile(ico.path) ?: return false
        val scaled = Bitmap.createScaledBitmap(bitmap, ICON_PX, ICON_PX, true)
        png.outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return true
    }

    private fun slug(name: String): String =
        name.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "-").trim('-')
            .ifEmpty { "program-" + Integer.toHexString(name.hashCode()) }

    /** Single-quoted for sh (HandTop runs Exec through sh); `%` doubled for the field codes. */
    private fun quote(text: String) = "'" + shellQuote(text).drop(1).dropLast(1).replace("%", "%%") + "'"

    /** Single-quoted for sh: a quote inside becomes '\'' (close, escaped quote, reopen). */
    private fun shellQuote(text: String) = "'" + text.replace("'", "'\\''") + "'"

    private const val TAG = "WindowsMenu"
}
