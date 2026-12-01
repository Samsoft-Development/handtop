package org.handtop.desktop.windows

import android.content.Context
import org.handtop.desktop.linux.Distro
import org.handtop.desktop.linux.LinuxEnv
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
    const val VERSION = "11.0-0.4.4-3"
    const val URL = "https://github.com/nokiastore9/handtop/releases/download/windows-$VERSION/handtop-windows-$VERSION-arm64.tar.xz"
    const val SHA256 = "b6f6326358b047e7c8a12098045286245f028cf4b96d55006e7f60c222f49813"
    const val DOWNLOAD_BYTES = 84_977_108L
    /** The unpacked package (557 MB measured) and a fresh prefix (~600 MB), for the free-space check. */
    const val INSTALLED_BYTES = 560_000_000L + 600_000_000L

    /** Inside the root filesystem. */
    const val DIR = "opt/handtop-windows"

    /** Wine for x86_64 needs glibc: not Alpine (musl). */
    fun supports(distro: Distro?): Boolean = when (distro) {
        Distro.DEBIAN, Distro.UBUNTU, Distro.FEDORA -> true
        Distro.ALPINE, null -> false
    }

    fun installedVersion(rootfs: File): String? = try {
        File(rootfs, "$DIR/VERSION").takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
    } catch (_: IOException) {
        null
    }

    fun isInstalled(context: Context): Boolean =
        LinuxEnv.isInstalled(context) && installedVersion(LinuxEnv.rootfs(context)) != null

    /** An installed package other than the one this HandTop carries the address of. */
    fun updateAvailable(installed: String?): Boolean = installed != null && installed != VERSION
}
