package org.handtop.desktop.windows

import org.handtop.desktop.linux.Distro
import org.handtop.desktop.windows.WindowsSetup.Options
import org.handtop.desktop.windows.WindowsSetup.Step.COMMANDS
import org.handtop.desktop.windows.WindowsSetup.Step.DOTNET
import org.handtop.desktop.windows.WindowsSetup.Step.DOWNLOAD
import org.handtop.desktop.windows.WindowsSetup.Step.FONTS
import org.handtop.desktop.windows.WindowsSetup.Step.LIBRARIES
import org.handtop.desktop.windows.WindowsSetup.Step.MENU
import org.handtop.desktop.windows.WindowsSetup.Step.PREFIX
import org.handtop.desktop.windows.WindowsSetup.Step.UNPACK
import org.handtop.desktop.windows.WindowsSetup.Step.VCRUNTIME
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowsSetupTest {

    @Test
    fun stepsFollowTheOptions() {
        assertEquals(listOf(DOWNLOAD, UNPACK, LIBRARIES, PREFIX, COMMANDS, MENU), WindowsSetup.steps(Options(false, false, false)))
        assertEquals(
            listOf(DOWNLOAD, UNPACK, LIBRARIES, PREFIX, COMMANDS, FONTS, DOTNET, VCRUNTIME, MENU),
            WindowsSetup.steps(Options(true, true, true)),
        )
        assertEquals(listOf(DOWNLOAD, UNPACK, LIBRARIES, PREFIX, COMMANDS, FONTS, MENU), WindowsSetup.steps(Options(true, false, false)))
    }

    @Test
    fun debianFamilyLibraries() {
        assertEquals(
            listOf(
                "libxkbregistry0", "libfreetype6", "libfontconfig1", "libgnutls30t64", "libpulse0", "libgl1", "libegl1",
                "libwayland-client0", "libwayland-egl1", "libxkbcommon0", "libx11-6", "libxext6",
                "cabextract", "icoutils", "libarchive-tools",
            ),
            WindowsSetup.libraries(Distro.UBUNTU),
        )
        assertEquals(WindowsSetup.libraries(Distro.UBUNTU), WindowsSetup.libraries(Distro.DEBIAN))
    }

    @Test
    fun fedoraLibraries() {
        assertEquals(
            listOf(
                "libxkbcommon", "freetype", "fontconfig", "gnutls", "pulseaudio-libs", "libglvnd-glx", "libglvnd-egl",
                "libwayland-client", "libwayland-egl", "libX11", "libXext", "cabextract", "icoutils", "bsdtar",
            ),
            WindowsSetup.libraries(Distro.FEDORA),
        )
    }

    @Test
    fun alpineGetsNoLibraries() {
        assertEquals(emptyList<String>(), WindowsSetup.libraries(Distro.ALPINE))
    }

    @Test
    fun wineCommandsWaitForWine() {
        // proot kills what is left when the command ends: the registry must be saved first.
        val command = WindowsSetup.wineCommand("/opt/handtop-windows/bin/wine regedit /S /tmp/x.reg")
        assertTrue(command, "( /opt/handtop-windows/bin/wine regedit /S /tmp/x.reg ); r=$?; " in command)
        assertTrue(command, command.endsWith("timeout 300 /opt/handtop-windows/bin/wineserver -w; exit ${'$'}r"))
    }

    @Test
    fun addingPartsRunsOnlyTheirSteps() {
        // The package and the prefix are there: only the chosen parts, then the Start menu.
        assertEquals(listOf(DOTNET, MENU), WindowsSetup.addSteps(Options(fonts = false, dotnet = true, vcRuntime = false)))
        assertEquals(listOf(FONTS, VCRUNTIME, MENU), WindowsSetup.addSteps(Options(fonts = true, dotnet = false, vcRuntime = true)))
        val vc = WindowsComponents.bytes(WindowsComponents.Component.VCRUNTIME)
        assertEquals(vc + 4 * vc, WindowsSetup.addBytes(Options(fonts = false, dotnet = false, vcRuntime = true)))
    }

    @Test
    fun wineCommandsHaveATimeLimit() {
        // A Windows installer that never ends must not hold the setup forever: after the limit
        // every Wine process is ended, and the command fails.
        val command = WindowsSetup.wineCommand("/opt/handtop-windows/bin/wine msiexec /i /tmp/x.msi /qn")
        assertTrue(command, "sleep ${WindowsSetup.WINE_STEP_LIMIT_S}; /opt/handtop-windows/bin/wineserver -k" in command)
        assertTrue(WindowsSetup.WINE_STEP_LIMIT_S >= 600)
    }

    @Test
    fun anUpdateNeedsRoomForThePackageOnly() {
        // The prefix stays; the old package is removed before the new one is unpacked.
        val none = Options(fonts = false, dotnet = false, vcRuntime = false)
        assertEquals(WindowsPackage.DOWNLOAD_BYTES, WindowsSetup.downloadBytes(none))
        assertEquals(WindowsPackage.PACKAGE_BYTES, WindowsSetup.diskBytes(none, prefixExists = true))
    }

    @Test
    fun aFreshInstallNeedsThePrefixAndTheChosenParts() {
        val fonts = Options(fonts = true, dotnet = false, vcRuntime = false)
        val fontBytes = WindowsComponents.bytes(WindowsComponents.Component.FONTS)
        assertEquals(WindowsPackage.DOWNLOAD_BYTES + fontBytes, WindowsSetup.downloadBytes(fonts))
        assertEquals(
            WindowsPackage.PACKAGE_BYTES + WindowsPackage.PREFIX_BYTES + 4 * fontBytes,
            WindowsSetup.diskBytes(fonts, prefixExists = false),
        )
    }

    @Test
    fun refusesWhenSpaceIsShort() {
        assertFalse(WindowsSetup.hasRoom(freeBytes = 1_000_000_000, neededBytes = 1_400_000_000))
        assertTrue(WindowsSetup.hasRoom(freeBytes = 2_000_000_000, neededBytes = 1_400_000_000))
    }
}
