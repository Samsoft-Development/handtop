package am.samsoft.handtop.windows

import android.content.Context
import am.samsoft.handtop.linux.Distro
import am.samsoft.handtop.linux.LinuxEnv
import java.io.File
import java.io.IOException

/**
 * HandTop's package for Windows programs: box64 (with HandTop's mprotect retry) and Wine for
 * x86_64 in WoW64 mode, built by `native/windows/build-windows.sh` and published as the
 * project release `windows-<VERSION>`. HandTop downloads it on request and unpacks it into
 * the distribution at [DIR].
 */
object WindowsPackage {

    /** Wine version, box64 version, package revision. */
    const val VERSION = "11.0-0.4.4-6"
    const val URL = "https://github.com/Samsoft-Development/handtop/releases/download/windows-$VERSION/handtop-windows-$VERSION-arm64.tar.xz"
    const val SHA256 = "5ab92e74806bbd9cd97fc0515ff0b68a127654bc791f59675decce66f104ebd1"
    const val DOWNLOAD_BYTES = 85_383_068L
    /** The unpacked package (557 MB measured), for the free-space check. */
    const val PACKAGE_BYTES = 560_000_000L
    /** A fresh prefix (~600 MB). */
    const val PREFIX_BYTES = 600_000_000L
    const val INSTALLED_BYTES = PACKAGE_BYTES + PREFIX_BYTES

    /** Inside the root filesystem. */
    const val DIR = "opt/handtop-windows"

    /** Wine for x86_64 needs glibc: not Alpine (musl). */
    fun supports(distro: Distro?): Boolean = when (distro) {
        Distro.DEBIAN, Distro.UBUNTU, Distro.FEDORA -> true
        Distro.ALPINE, null -> false
    }

    /** HandTop writes it into [DIR] once every setup step has finished. */
    private const val READY = "READY"

    /** The unpacked package's version, whether or not its setup finished; null if there is none. */
    fun packageVersion(rootfs: File): String? = try {
        File(rootfs, "$DIR/VERSION").takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
    } catch (_: IOException) {
        null
    }

    /**
     * The version of a package that is set up, or null. A package whose setup stopped (a failed
     * step, HandTop closed) is not installed: the settings page offers to install it again.
     */
    fun installedVersion(rootfs: File): String? =
        packageVersion(rootfs)?.takeIf { File(rootfs, "$DIR/$READY").isFile }

    /** Marks the unpacked package as set up. Unpacking a package replaces [DIR], mark and all. */
    fun markReady(rootfs: File) {
        File(rootfs, "$DIR/$READY").writeText((packageVersion(rootfs) ?: "") + "\n")
    }

    fun isInstalled(context: Context): Boolean =
        LinuxEnv.isInstalled(context) && installedVersion(LinuxEnv.rootfs(context)) != null

    /** An installed package other than the one this HandTop carries the address of. */
    fun updateAvailable(installed: String?): Boolean = installed != null && installed != VERSION
}
