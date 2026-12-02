package org.handtop.desktop.windows

import org.handtop.desktop.windows.WindowsComponents.Component
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class WindowsComponentsTest {

    @Test
    fun everyDownloadIsPinned() {
        for (c in Component.entries) for (d in WindowsComponents.downloads(c)) {
            assertTrue(d.name, Regex("[0-9a-f]{64}").matches(d.sha256))
            assertTrue(d.name, d.bytes > 0)
            assertTrue(d.name, d.url.startsWith("https://"))
        }
    }

    @Test
    fun fontsAreTheElevenCorefonts() {
        val names = WindowsComponents.downloads(Component.FONTS).map { it.name }
        assertEquals(
            listOf("andale32", "arial32", "arialb32", "comic32", "courie32", "georgi32", "impact32", "times32", "trebuc32", "verdan32", "webdin32")
                .map { "$it.exe" },
            names,
        )
        assertTrue(WindowsComponents.downloads(Component.FONTS).all { it.url.startsWith("https://downloads.sourceforge.net/corefonts/") })
    }

    @Test
    fun monoInstallsQuietly() {
        val command = WindowsComponents.installCommand(Component.DOTNET, "/x")
        assertTrue(command, "msiexec /i" in command)
        assertTrue(command, "/qn" in command)
        assertTrue(command, "/x/wine-mono-10.4.1-x86.msi" in command)
    }

    @Test
    fun vcRuntimeHasBothArchitectures() {
        val names = WindowsComponents.downloads(Component.VCRUNTIME).map { it.name }
        assertEquals(listOf("VC_redist.x64.exe", "VC_redist.x86.exe"), names)
        val command = WindowsComponents.installCommand(Component.VCRUNTIME, "/x")
        assertTrue(command, "/x/VC_redist.x64.exe /install /quiet /norestart" in command)
        assertTrue(command, "/x/VC_redist.x86.exe /install /quiet /norestart" in command)
    }

    @Test
    fun vcRuntimeInstallerHangingAfterItsWorkIsEnded() {
        val command = WindowsComponents.installCommand(Component.VCRUNTIME, "/x")
        // Each installer logs where HandTop can read it (Z: is the Linux root)...
        assertTrue(command, "/log 'Z:\\x\\VC_redist.x64.exe.log'" in command)
        assertTrue(command, "/log 'Z:\\x\\VC_redist.x86.exe.log'" in command)
        // ...and once the log has its exit code, an installer still running is ended.
        assertTrue(command, "i007: Exit code:" in command)
        assertTrue(command, "taskkill /f /im VC_redist.x64.exe" in command)
        assertTrue(command, "taskkill /f /im VC_redist.x86.exe" in command)
    }

    @Test
    fun fontsGoIntoWindowsFonts() {
        val command = WindowsComponents.installCommand(Component.FONTS, "/x")
        assertTrue(command, "cabextract" in command)
        assertTrue(command, "/root/.wine/drive_c/windows/Fonts" in command)
    }

    @Test
    fun sizesAddUp() {
        for (c in Component.entries) assertEquals(WindowsComponents.downloads(c).sumOf { it.bytes }, WindowsComponents.bytes(c))
    }

    @Test
    fun stepsMapToComponents() {
        assertEquals(Component.FONTS, WindowsComponents.of(WindowsSetup.Step.FONTS))
        assertEquals(Component.DOTNET, WindowsComponents.of(WindowsSetup.Step.DOTNET))
        assertEquals(Component.VCRUNTIME, WindowsComponents.of(WindowsSetup.Step.VCRUNTIME))
        assertEquals(null, WindowsComponents.of(WindowsSetup.Step.MENU))
    }

    @Test
    fun installedPartsAreFoundInThePrefix() {
        val rootfs = Files.createTempDirectory("rootfs").toFile()
        try {
            assertEquals(emptySet<Component>(), WindowsComponents.installed(rootfs))
            File(rootfs, "root/.wine/drive_c/windows/Fonts").mkdirs()
            File(rootfs, "root/.wine/drive_c/windows/Fonts/arial.ttf").writeText("font")
            File(rootfs, "root/.wine/drive_c/windows/mono/mono-2.0").mkdirs()
            assertEquals(setOf(Component.FONTS, Component.DOTNET), WindowsComponents.installed(rootfs))
            // The Visual C++ runtimes register themselves (their MSI writes «Installed»=1).
            File(rootfs, "root/.wine/system.reg").writeText(
                "WINE REGISTRY Version 2\r\n\r\n" +
                    "[Software\\\\Microsoft\\\\VisualStudio\\\\14.0\\\\VC\\\\Runtimes\\\\x64] 1796179202\r\n" +
                    "#time=1dc63c9f0a2b5e0\r\n\"Bld\"=dword:00009ca5\r\n\"Installed\"=dword:00000001\r\n\r\n" +
                    "[Software\\\\Wine] 1796179202\r\n",
            )
            assertEquals(Component.entries.toSet(), WindowsComponents.installed(rootfs))
        } finally {
            rootfs.deleteRecursively()
        }
    }

    @Test
    fun vcRuntimeNotInstalledWithoutTheFlag() {
        val rootfs = Files.createTempDirectory("rootfs").toFile()
        try {
            File(rootfs, "root/.wine").mkdirs()
            File(rootfs, "root/.wine/system.reg").writeText(
                "[Software\\\\Microsoft\\\\VisualStudio\\\\14.0\\\\VC\\\\Runtimes\\\\x64] 1\r\n\"Installed\"=dword:00000000\r\n\r\n" +
                    "[Software\\\\Other] 1\r\n\"Installed\"=dword:00000001\r\n",
            )
            assertEquals(emptySet<Component>(), WindowsComponents.installed(rootfs))
        } finally {
            rootfs.deleteRecursively()
        }
    }
}
