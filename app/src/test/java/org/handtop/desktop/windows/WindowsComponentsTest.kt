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
            // Microsoft's Visual C++ installer adds itself to «Programs and Features».
            File(rootfs, "root/.wine/system.reg").writeText(
                WINE_OWN_VC_KEYS +
                    "[Software\\\\Wow6432Node\\\\Microsoft\\\\Windows\\\\CurrentVersion\\\\Uninstall\\\\{0b5169de-3ba1-4a2f-b1a9-0d8f3a4b2c11}] 1796179300\r\n" +
                    "#time=1dc63c9f0a2b5e0\r\n" +
                    "\"DisplayName\"=\"Microsoft Visual C++ v14 Redistributable (x64) - 14.52.37029\"\r\n" +
                    "\"DisplayVersion\"=\"14.52.37029.0\"\r\n\r\n",
            )
            assertEquals(Component.entries.toSet(), WindowsComponents.installed(rootfs))
        } finally {
            rootfs.deleteRecursively()
        }
    }

    @Test
    fun winesOwnVcRuntimeKeysAreNotMicrosoftsRuntimes() {
        // Every new prefix has them: Wine's wine.inf registers its builtin DLLs as VC++ 14.42.
        val rootfs = Files.createTempDirectory("rootfs").toFile()
        try {
            File(rootfs, "root/.wine").mkdirs()
            File(rootfs, "root/.wine/system.reg").writeText(WINE_OWN_VC_KEYS)
            assertEquals(emptySet<Component>(), WindowsComponents.installed(rootfs))
        } finally {
            rootfs.deleteRecursively()
        }
    }

    @Test
    fun vcRuntimeNotInstalledWithOnlyThe32BitRuntimes() {
        val rootfs = Files.createTempDirectory("rootfs").toFile()
        try {
            File(rootfs, "root/.wine").mkdirs()
            File(rootfs, "root/.wine/system.reg").writeText(
                "[Software\\\\Wow6432Node\\\\Microsoft\\\\Windows\\\\CurrentVersion\\\\Uninstall\\\\{1}] 1\r\n" +
                    "\"DisplayName\"=\"Microsoft Visual C++ v14 Redistributable (x86) - 14.52.37029\"\r\n\r\n" +
                    "[Software\\\\Other] 1\r\n\"DisplayName\"=\"Visual C++ (x64) notes\"\r\n",
            )
            assertEquals(emptySet<Component>(), WindowsComponents.installed(rootfs))
        } finally {
            rootfs.deleteRecursively()
        }
    }

    private companion object {
        /** What a fresh prefix's system.reg holds from Wine 11.0's wine.inf ([VCRuntime.ntamd64] and .ntx86). */
        const val WINE_OWN_VC_KEYS =
            "WINE REGISTRY Version 2\r\n\r\n" +
                "[Software\\\\Microsoft\\\\VisualStudio\\\\14.0\\\\VC\\\\Runtimes\\\\x64] 1796424978\r\n" +
                "#time=1dd8442ac193b0e\r\n\"Bld\"=dword:00008681\r\n\"Installed\"=dword:00000001\r\n" +
                "\"Major\"=dword:0000000e\r\n\"Minor\"=dword:0000002a\r\n\"Rbld\"=dword:00000000\r\n" +
                "\"Version\"=\"14.42.34433.0\"\r\n\r\n" +
                "[Software\\\\Wow6432Node\\\\Microsoft\\\\VisualStudio\\\\14.0\\\\VC\\\\Runtimes\\\\x86] 1796425007\r\n" +
                "#time=1dd8442bd875506\r\n\"Bld\"=dword:00008681\r\n\"Installed\"=dword:00000001\r\n" +
                "\"Version\"=\"14.42.34433.0\"\r\n\r\n"
    }
}
