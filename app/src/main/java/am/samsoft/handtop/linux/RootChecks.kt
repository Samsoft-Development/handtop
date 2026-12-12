package am.samsoft.handtop.linux

import android.util.Log
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * Programs that refuse to run as root, while HandTop's Linux runs everything as (fake) root:
 * their check is switched off in the installed program, by renaming the function it calls to one
 * of the same length that never answers "root" (the fix Linux-on-Android projects use for VLC).
 *
 * Done at every Linux start, so programs installed or updated since are covered on every
 * distribution; on Debian and Ubuntu an apt hook also does it right after apt installs them, so
 * a program can start from the same terminal it was installed in.
 */
object RootChecks {

    /** In the program at [path] (inside the distribution), calls to [from] become calls to [to]. */
    data class Patch(val path: String, val from: String, val to: String)

    val PATCHES = listOf(
        // "VLC is not supposed to be run as root. Sorry." comes from geteuid() == 0; getppid()
        // is never 0 inside Linux.
        Patch("usr/bin/vlc", "geteuid", "getppid"),
    )

    private const val TAG = "HandTopRootChecks"
    private const val APT_HOOK = "etc/apt/apt.conf.d/99handtop-root-checks"
    private const val SCRIPT = "usr/local/lib/handtop/root-checks"
    private val ELF = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte())

    /** Switches the checks off in the installed programs; for apt, also after each install. */
    fun install(rootfs: File, distro: Distro) {
        for (patch in PATCHES) patchFile(File(rootfs, patch.path), patch)
        if (distro == Distro.DEBIAN || distro == Distro.UBUNTU) {
            write(File(rootfs, SCRIPT), script(), executable = true)
            write(File(rootfs, APT_HOOK), APT_HOOK_TEXT, executable = false)
        }
    }

    /**
     * Renames [Patch.from] to [Patch.to] in a program's [bytes]: whole names only, as the dynamic
     * string table holds them (between NULs). Returns whether anything changed.
     */
    internal fun patch(bytes: ByteArray, patch: Patch): Boolean {
        if (bytes.size < ELF.size || !ELF.indices.all { bytes[it] == ELF[it] }) return false
        val from = nulDelimited(patch.from)
        val to = nulDelimited(patch.to)
        var changed = false
        var i = indexOf(bytes, from, 0)
        while (i >= 0) {
            to.copyInto(bytes, i)
            changed = true
            i = indexOf(bytes, from, i + from.size - 1)
        }
        return changed
    }

    private fun patchFile(file: File, patch: Patch) {
        if (!file.isFile) return
        try {
            val bytes = file.readBytes()
            if (!patch(bytes, patch)) return
            // In place: the program keeps its owner, mode and links.
            RandomAccessFile(file, "rw").use { it.write(bytes) }
            Log.i(TAG, "${patch.from} -> ${patch.to} in /${patch.path}")
        } catch (e: IOException) {
            Log.w(TAG, "cannot patch $file", e)
        }
    }

    private fun nulDelimited(name: String) = "\u0000$name\u0000".toByteArray(Charsets.ISO_8859_1)

    private fun indexOf(bytes: ByteArray, part: ByteArray, from: Int): Int {
        outer@ for (i in from..bytes.size - part.size) {
            for (j in part.indices) if (bytes[i + j] != part[j]) continue@outer
            return i
        }
        return -1
    }

    private fun write(file: File, text: String, executable: Boolean) {
        try {
            if (!file.isFile || file.readText() != text) {
                file.parentFile?.mkdirs()
                file.writeText(text)
            }
            if (executable && !file.canExecute()) file.setExecutable(true, false)
        } catch (e: IOException) {
            Log.w(TAG, "cannot write $file", e)
        }
    }

    /** The same patches for apt's hook, with GNU sed (Debian and Ubuntu have it). */
    private fun script(): String = buildString {
        append("#!/bin/sh\n")
        append("# Switches off root checks in programs apt has just installed: HandTop's Linux runs\n")
        append("# everything as root. Written by HandTop; changes are overwritten.\n")
        for (patch in PATCHES) {
            val path = "/" + patch.path
            append("if [ -f $path ] && grep -q ${patch.from} $path; then\n")
            append("    sed -i 's/\\x00${patch.from}\\x00/\\x00${patch.to}\\x00/' $path\n")
            append("fi\n")
        }
        append("exit 0\n")
    }

    private val APT_HOOK_TEXT = """
        // Written by HandTop; changes are overwritten. Programs that refuse to run as root get
        // their check switched off right after apt installs or updates them.
        DPkg::Post-Invoke { "[ ! -x /$SCRIPT ] || /$SCRIPT"; };
    """.trimIndent() + "\n"
}
