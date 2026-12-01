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
        assertTrue(command, command.startsWith("( /opt/handtop-windows/bin/wine regedit /S /tmp/x.reg ); r=$?; "))
        assertTrue(command, command.endsWith("timeout 300 /opt/handtop-windows/bin/wineserver -w; exit ${'$'}r"))
    }

    @Test
    fun refusesWhenSpaceIsShort() {
        assertFalse(WindowsSetup.hasRoom(freeBytes = 1_000_000_000, neededBytes = 1_400_000_000))
        assertTrue(WindowsSetup.hasRoom(freeBytes = 2_000_000_000, neededBytes = 1_400_000_000))
    }
}
