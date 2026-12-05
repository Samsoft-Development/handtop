package org.handtop.desktop.windows

import java.io.File
import java.io.IOException
import java.util.Locale

/** What Files does with Windows files: run programs and installers, unpack disc images. */
object WindowsFiles {

    enum class Kind { PROGRAM, DISC_IMAGE }

    private val PROGRAMS = setOf("exe", "msi", "bat", "cmd", "lnk")

    fun kind(fileName: String): Kind? {
        val dot = fileName.lastIndexOf('.')
        if (dot <= 0) return null
        return when (fileName.substring(dot + 1).lowercase(Locale.ROOT)) {
            in PROGRAMS -> Kind.PROGRAM
            "iso" -> Kind.DISC_IMAGE
            else -> null
        }
    }

    /** Where [iso] is unpacked: a folder named after it next to it, numbered if that exists. */
    fun extractTarget(iso: File, exists: (File) -> Boolean): File {
        val parent = iso.parentFile
        val base = iso.nameWithoutExtension
        var candidate = File(parent, base)
        var n = 2
        while (exists(candidate)) candidate = File(parent, "$base (${n++})")
        return candidate
    }

    /**
     * The installer of an unpacked disc in [dir]: what `autorun.inf` opens, else `setup.exe`,
     * else the only program at the top; null when it is not clear.
     */
    fun setupIn(dir: File): File? {
        val top = dir.listFiles()?.toList() ?: return null
        top.firstOrNull { it.isFile && it.name.equals("autorun.inf", ignoreCase = true) }?.let { inf ->
            autorunTarget(dir, inf)?.let { return it }
        }
        top.firstOrNull { it.isFile && it.name.equals("setup.exe", ignoreCase = true) }?.let { return it }
        return top.filter { it.isFile && it.name.endsWith(".exe", ignoreCase = true) }.singleOrNull()
    }

    /** `open=` of `[autorun]`: the program part (up to ".exe"), found whatever its letter case. */
    private fun autorunTarget(dir: File, inf: File): File? {
        val text = try {
            inf.readText()
        } catch (_: IOException) {
            return null
        }
        val line = text.lineSequence().map { it.trim() }.firstOrNull { it.lowercase(Locale.ROOT).startsWith("open=") } ?: return null
        val value = line.substringAfter('=').trim().trim('"')
        val end = value.lowercase(Locale.ROOT).indexOf(".exe")
        if (end < 0) return null
        var file: File = dir
        for (part in value.substring(0, end + 4).split('\\', '/').filter { it.isNotEmpty() }) {
            file = file.listFiles()?.firstOrNull { it.name.equals(part, ignoreCase = true) } ?: return null
        }
        return file.takeIf { it.isFile }
    }
}
