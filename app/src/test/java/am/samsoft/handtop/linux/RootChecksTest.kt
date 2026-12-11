package am.samsoft.handtop.linux

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RootChecksTest {
    private val rootfs: File = Files.createTempDirectory("rootfs").toFile().apply { deleteOnExit() }
    private val vlc = RootChecks.PATCHES.single { it.path == "usr/bin/vlc" }

    /** The start of an arm64 ELF and a dynamic string table holding [names], as in a linked program. */
    private fun elf(vararg names: String): ByteArray =
        byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 2, 1, 1, 0) +
            ("\u0000" + names.joinToString("\u0000") + "\u0000").toByteArray(Charsets.ISO_8859_1)

    private fun program(path: String, bytes: ByteArray) =
        File(rootfs, path).apply { parentFile!!.mkdirs(); writeBytes(bytes) }

    @Test
    fun vlcRootCheckIsSwitchedOff() {
        val bytes = elf("libc.so.6", "geteuid", "printf", "GLIBC_2.17")
        assertTrue(RootChecks.patch(bytes, vlc))
        assertArrayEquals(elf("libc.so.6", "getppid", "printf", "GLIBC_2.17"), bytes)
    }

    @Test
    fun programWithoutTheCheckIsLeftAlone() {
        val bytes = elf("libc.so.6", "printf")
        assertFalse(RootChecks.patch(bytes, vlc))
        assertArrayEquals(elf("libc.so.6", "printf"), bytes)
    }

    @Test
    fun longerNamesAreLeftAlone() {
        val bytes = elf("my_geteuid", "geteuid32")
        assertFalse(RootChecks.patch(bytes, vlc))
        assertArrayEquals(elf("my_geteuid", "geteuid32"), bytes)
    }

    @Test
    fun filesThatAreNotProgramsAreLeftAlone() {
        val text = "#!/bin/sh\n\u0000geteuid\u0000\n".toByteArray(Charsets.ISO_8859_1)
        assertFalse(RootChecks.patch(text.copyOf(), vlc))
    }

    @Test
    fun installedProgramIsPatchedOnce() {
        val file = program("usr/bin/vlc", elf("libc.so.6", "geteuid"))
        RootChecks.install(rootfs, Distro.FEDORA)
        assertArrayEquals(elf("libc.so.6", "getppid"), file.readBytes())
        RootChecks.install(rootfs, Distro.FEDORA)
        assertArrayEquals(elf("libc.so.6", "getppid"), file.readBytes())
    }

    @Test
    fun programInstalledLaterIsPatchedOnTheNextStart() {
        RootChecks.install(rootfs, Distro.ALPINE)
        val file = program("usr/bin/vlc", elf("geteuid"))
        RootChecks.install(rootfs, Distro.ALPINE)
        assertArrayEquals(elf("getppid"), file.readBytes())
    }

    @Test
    fun missingProgramsAreFine() {
        RootChecks.install(rootfs, Distro.FEDORA)
        assertFalse(File(rootfs, "usr/bin/vlc").exists())
    }

    @Test
    fun aptDistributionsPatchRightAfterInstalling() {
        for (distro in listOf(Distro.DEBIAN, Distro.UBUNTU)) {
            RootChecks.install(rootfs, distro)
            val hook = File(rootfs, "etc/apt/apt.conf.d/99handtop-root-checks").readText()
            assertTrue(hook, hook.contains("DPkg::Post-Invoke") && hook.contains("/usr/local/lib/handtop/root-checks"))
            val script = File(rootfs, "usr/local/lib/handtop/root-checks")
            assertTrue(script.canExecute())
            val text = script.readText()
            assertTrue(text, text.contains("/usr/bin/vlc") && text.contains("s/\\x00geteuid\\x00/\\x00getppid\\x00/"))
        }
    }

    @Test
    fun otherDistributionsGetNoAptHook() {
        for (distro in listOf(Distro.ALPINE, Distro.FEDORA)) {
            RootChecks.install(rootfs, distro)
            assertFalse(File(rootfs, "etc/apt").exists())
            assertFalse(File(rootfs, "usr/local/lib/handtop/root-checks").exists())
        }
    }

    @Test
    fun replacementsKeepTheLength() {
        for (patch in RootChecks.PATCHES) assertTrue(patch.toString(), patch.from.length == patch.to.length)
    }
}
