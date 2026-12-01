package org.handtop.desktop.windows

import java.util.Locale

/**
 * Which installed Windows program opens which kind of file, read from Wine's registry files
 * (`system.reg` for the machine, `user.reg` for the user, which wins): an extension's class
 * (`[Software\\Classes\\.txt] @="txtfile"`) and that class's open command. Only programs
 * installed under Program Files count: Wine's own handlers (Notepad, its browser) would
 * otherwise show for half of the phone's files. HandTop turns them into hidden entries, so
 * Files offers these programs in «Open with».
 */
object WindowsAssociations {

    /** [extension] (lower case, no dot) opens in [exe] (a Windows path), named [name]. */
    data class Association(val extension: String, val exe: String, val name: String)

    private val SECTION = Regex("""^\[(.+?)\](?:\s+\d+)?\s*$""")
    private val DEFAULT = Regex("""^@=(?:str\(2\):)?"(.*)"\s*$""")
    private const val CLASSES = "software\\classes\\"

    fun parse(systemReg: String, userReg: String): List<Association> {
        val defaults = HashMap<String, String>()
        defaults.putAll(defaultValues(systemReg))
        defaults.putAll(defaultValues(userReg))
        val found = ArrayList<Association>()
        for ((key, progId) in defaults) {
            if (!key.startsWith("$CLASSES.") || key.count { it == '\\' } != 2) continue
            val extension = key.removePrefix("$CLASSES.")
            val command = defaults["$CLASSES${progId.lowercase(Locale.ROOT)}\\shell\\open\\command"] ?: continue
            val exe = program(command) ?: continue
            if (!installed(exe)) continue
            found += Association(extension, exe, exe.substringAfterLast('\\').substringBeforeLast('.'))
        }
        return found.sortedBy { it.extension }
    }

    /** One hidden entry per program, with every type it opens. */
    fun desktopEntry(exe: String, name: String, mimeTypes: List<String>): String = buildString {
        append("[Desktop Entry]\n")
        append("Type=Application\n")
        append("Name=").append(name.replace('\n', ' ')).append('\n')
        append("NoDisplay=true\n")
        append("Exec=handtop-windows open '").append(exe.replace("'", "'\\''").replace("%", "%%")).append("' %F\n")
        append("MimeType=").append(mimeTypes.joinToString("") { "$it;" }).append('\n')
        append("Categories=").append(WindowsMenu.CATEGORY).append(";\n")
    }

    /** Key (lower case, single backslashes) → its default value (unescaped). */
    private fun defaultValues(text: String): Map<String, String> {
        val result = HashMap<String, String>()
        var key: String? = null
        for (line in text.lineSequence()) {
            val trimmed = line.trim()
            SECTION.matchEntire(trimmed)?.let {
                key = unescape(it.groupValues[1]).lowercase(Locale.ROOT)
                return@let
            }
            val k = key ?: continue
            DEFAULT.matchEntire(trimmed)?.let { result[k] = unescape(it.groupValues[1]) }
        }
        return result
    }

    /** `\\` → `\`, `\"` → `"` (Wine's registry text escapes). */
    private fun unescape(s: String): String {
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                out.append(s[i + 1])
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    /** The program of an open command: the quoted first part, or everything up to ".exe". */
    private fun program(command: String): String? {
        val c = command.trim()
        val exe = if (c.startsWith("\"")) {
            c.substring(1).substringBefore('"')
        } else {
            val end = c.lowercase(Locale.ROOT).indexOf(".exe")
            if (end < 0) return null
            c.substring(0, end + 4)
        }
        return exe.takeIf { it.lowercase(Locale.ROOT).endsWith(".exe") }
    }

    /** Folders under Program Files where Wine puts its own programs (WordPad, IE, Media Player). */
    private val WINE_FOLDERS = listOf("windows nt\\", "internet explorer\\", "windows media player\\")

    private fun installed(exe: String): Boolean {
        val lower = exe.lowercase(Locale.ROOT)
        val rest = when {
            lower.startsWith("c:\\program files\\") -> lower.removePrefix("c:\\program files\\")
            lower.startsWith("c:\\program files (x86)\\") -> lower.removePrefix("c:\\program files (x86)\\")
            else -> return false
        }
        return WINE_FOLDERS.none { rest.startsWith(it) }
    }
}
