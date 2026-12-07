package am.samsoft.handtop.linux

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class GpuDriversTest {

    private val rootfs: File = Files.createTempDirectory("rootfs").toFile()
    private val settings get() = File(rootfs, "opt/handtop-mesa/share/drirc.d/10-handtop.conf")

    @After
    fun clean() {
        rootfs.deleteRecursively()
    }

    private fun installMesa() {
        File(rootfs, "opt/handtop-mesa/share/drirc.d").mkdirs()
        File(rootfs, "opt/handtop-mesa/VERSION").writeText("26.3.1-3\n")
    }

    /** Whether the file's setting applies to [program], as Mesa matches it (regexec: a search). */
    private fun appliesTo(xml: String, program: String): Boolean {
        val pattern = Regex("executable_regexp=\"([^\"]*)\"").find(xml)!!.groupValues[1]
        return Regex(pattern).containsMatchIn(program)
    }

    @Test
    fun windowsProgramsDrawWithoutGlthread() {
        // With glthread, AssaultCube's level loading kept GBs of texture uploads in GPU memory
        // (the phone's RAM) until Android killed HandTop.
        installMesa()
        GpuDrivers.writeSettings(rootfs)
        val xml = settings.readText()
        assertTrue(xml, "<option name=\"mesa_glthread_app_profile\" value=\"0\"/>" in xml)
        assertTrue(appliesTo(xml, "ac_client.exe"))
        assertTrue(appliesTo(xml, "QUAKE3.EXE"))
        assertFalse(appliesTo(xml, "glmark2-es2-wayland"))
        assertFalse(appliesTo(xml, "firefox-esr"))
        assertFalse(appliesTo(xml, "explorer.exe.so"))
    }

    @Test
    fun settingsAreWrittenAgainWhenChanged() {
        installMesa()
        settings.writeText("<driconf/>")
        GpuDrivers.writeSettings(rootfs)
        assertTrue("mesa_glthread_app_profile" in settings.readText())
    }

    @Test
    fun nothingIsWrittenWithoutTheMesaPackage() {
        GpuDrivers.writeSettings(rootfs)
        assertFalse(File(rootfs, "opt/handtop-mesa").exists())
        assertEquals(0, rootfs.listFiles()!!.size)
    }
}
