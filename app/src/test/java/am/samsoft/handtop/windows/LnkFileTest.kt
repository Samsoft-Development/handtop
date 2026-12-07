package am.samsoft.handtop.windows

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class LnkFileTest {

    private fun fixture(name: String) = File("src/test/resources/windows/$name").readBytes()

    @Test
    fun parsesSevenZipLink() {
        val link = LnkFile.parse(fixture("7-Zip File Manager.lnk"))!!
        assertEquals("C:\\Program Files (x86)\\7-Zip\\7zFM.exe", link.target)
    }

    @Test
    fun parsesNotepadPlusPlusLink() {
        val link = LnkFile.parse(fixture("Notepad++.lnk"))!!
        assertEquals("C:\\Program Files\\Notepad++\\notepad++.exe", link.target)
    }

    @Test
    fun stringsCountingTheirEndingZeroAreRead() {
        // AssaultCube's installer (NSIS under Wine) counts the closing NUL in the icon's length.
        val link = LnkFile.parse(fixture("AssaultCube 1.3.0.2.lnk"))!!
        assertEquals("C:\\Program Files (x86)\\AssaultCube 1.3.0.2\\assaultcube.bat", link.target)
        assertEquals("C:\\Program Files (x86)\\AssaultCube 1.3.0.2\\docs\\images\\favicon.ico", link.iconLocation)
    }

    @Test
    fun garbageIsNull() {
        assertNull(LnkFile.parse(ByteArray(10)))
        assertNull(LnkFile.parse("not a shortcut at all, just some text".toByteArray()))
        assertNull(LnkFile.parse(fixture("Notepad++.lnk").copyOf(100)))
    }
}
