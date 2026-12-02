package org.handtop.desktop.windows

import org.handtop.desktop.linux.Distro
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowsPageTest {

    @Test
    fun noLinux() {
        assertEquals(WindowsPageState.NO_LINUX, windowsPageState(null, installing = false, installedVersion = null))
        assertEquals(WindowsPageState.NO_LINUX, windowsPageState(null, installing = true, installedVersion = null))
    }

    @Test
    fun alpine() {
        assertEquals(WindowsPageState.UNSUPPORTED, windowsPageState(Distro.ALPINE, installing = false, installedVersion = null))
    }

    @Test
    fun notInstalled() {
        assertEquals(WindowsPageState.NOT_INSTALLED, windowsPageState(Distro.UBUNTU, installing = false, installedVersion = null))
    }

    @Test
    fun installingWins() {
        assertEquals(WindowsPageState.INSTALLING, windowsPageState(Distro.DEBIAN, installing = true, installedVersion = null))
        assertEquals(WindowsPageState.INSTALLING, windowsPageState(Distro.DEBIAN, installing = true, installedVersion = WindowsPackage.VERSION))
        assertEquals(WindowsPageState.INSTALLING, windowsPageState(Distro.FEDORA, installing = true, installedVersion = "old"))
    }

    @Test
    fun installedCurrent() {
        assertEquals(WindowsPageState.INSTALLED, windowsPageState(Distro.UBUNTU, installing = false, installedVersion = WindowsPackage.VERSION))
    }

    @Test
    fun installedOld() {
        assertEquals(WindowsPageState.UPDATE, windowsPageState(Distro.UBUNTU, installing = false, installedVersion = "11.0-0.4.4-0"))
    }

    @Test
    fun aHalfSetUpPackageCanBeRemoved() {
        assertTrue(windowsRemovable(WindowsPageState.NOT_INSTALLED, packageVersion = "11.0-0.4.4-5"))
        assertFalse(windowsRemovable(WindowsPageState.NOT_INSTALLED, packageVersion = null))
        assertTrue(windowsRemovable(WindowsPageState.INSTALLED, packageVersion = WindowsPackage.VERSION))
        assertTrue(windowsRemovable(WindowsPageState.UPDATE, packageVersion = "11.0-0.4.4-0"))
        assertFalse(windowsRemovable(WindowsPageState.INSTALLING, packageVersion = WindowsPackage.VERSION))
    }

    @Test
    fun defaultsInstallFontsOnly() {
        assertEquals(WindowsSetup.Options(fonts = true, dotnet = false, vcRuntime = false), DEFAULT_OPTIONS)
    }
}
