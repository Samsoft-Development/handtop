package am.samsoft.handtop.windows

import am.samsoft.handtop.linux.Distro
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class WindowsPackageTest {

    @Test
    fun alpineIsNotSupported() {
        assertFalse(WindowsPackage.supports(Distro.ALPINE))
        assertFalse(WindowsPackage.supports(null))
    }

    @Test
    fun glibcDistributionsAreSupported() {
        listOf(Distro.DEBIAN, Distro.UBUNTU, Distro.FEDORA).forEach { assertTrue(WindowsPackage.supports(it)) }
    }

    @Test
    fun updateOnlyWhenInstalledDiffers() {
        assertFalse(WindowsPackage.updateAvailable(null))
        assertFalse(WindowsPackage.updateAvailable(WindowsPackage.VERSION))
        assertTrue(WindowsPackage.updateAvailable("11.0-0.4.4-0"))
    }

    @Test
    fun readsTheInstalledVersion() {
        val rootfs = Files.createTempDirectory("rootfs").toFile()
        try {
            assertNull(WindowsPackage.installedVersion(rootfs))
            File(rootfs, "opt/handtop-windows").mkdirs()
            File(rootfs, "opt/handtop-windows/VERSION").writeText("11.0-0.4.4-1\n")
            WindowsPackage.markReady(rootfs)
            assertEquals("11.0-0.4.4-1", WindowsPackage.installedVersion(rootfs))
        } finally {
            rootfs.deleteRecursively()
        }
    }

    @Test
    fun aPackageWhoseSetupStoppedIsNotInstalled() {
        val rootfs = Files.createTempDirectory("rootfs").toFile()
        try {
            File(rootfs, "opt/handtop-windows").mkdirs()
            File(rootfs, "opt/handtop-windows/VERSION").writeText("11.0-0.4.4-1\n")
            assertEquals("11.0-0.4.4-1", WindowsPackage.packageVersion(rootfs))
            assertNull(WindowsPackage.installedVersion(rootfs))
        } finally {
            rootfs.deleteRecursively()
        }
    }

    @Test
    fun urlPointsAtTheVersionedRelease() {
        val v = WindowsPackage.VERSION
        assertTrue(WindowsPackage.URL.endsWith("/windows-$v/handtop-windows-$v-arm64.tar.xz"))
        assertTrue(WindowsPackage.URL.startsWith("https://github.com/Samsoft-Development/handtop/releases/download/"))
    }

    @Test
    fun downloadIsPinned() {
        assertTrue(Regex("[0-9a-f]{64}").matches(WindowsPackage.SHA256))
        assertTrue(WindowsPackage.SHA256 != "0".repeat(64))
        assertTrue(WindowsPackage.DOWNLOAD_BYTES > 10_000_000)
        assertTrue(WindowsPackage.INSTALLED_BYTES > WindowsPackage.DOWNLOAD_BYTES)
    }
}
