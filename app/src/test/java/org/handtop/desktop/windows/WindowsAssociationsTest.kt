package org.handtop.desktop.windows

import org.handtop.desktop.windows.WindowsAssociations.Association
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowsAssociationsTest {

    /** Wine's registry text, as in system.reg (HKLM) or user.reg (HKCU). */
    private val system = """
        WINE REGISTRY Version 2
        ;; All keys relative to \\Machine

        [Software\\Classes\\.txt] 1796165509
        #time=1dd81ce84433ede
        @="txtfile"
        "Content Type"="text/plain"

        [Software\\Classes\\txtfile\\shell\\open\\command] 1796165509
        #time=1dd81ce84433ede
        @="\"C:\\Program Files\\Notepad++\\notepad++.exe\" \"%1\""

        [Software\\Classes\\.7z] 1796165509
        @="7-Zip.7z"

        [Software\\Classes\\7-Zip.7z\\shell\\open\\command] 1796165509
        @="\"C:\\Program Files\\7-Zip\\7zFM.exe\" \"%1\""
    """.trimIndent()

    @Test
    fun readsAnAssociationFromSystemReg() {
        val found = WindowsAssociations.parse(system, "")
        assertTrue(found.toString(), Association("txt", "C:\\Program Files\\Notepad++\\notepad++.exe", "notepad++") in found)
        assertTrue(found.toString(), Association("7z", "C:\\Program Files\\7-Zip\\7zFM.exe", "7zFM") in found)
    }

    @Test
    fun userRegOverridesSystemReg() {
        val user = """
            [Software\\Classes\\.txt] 1796165600
            @="MyEditor.txt"

            [Software\\Classes\\MyEditor.txt\\shell\\open\\command] 1796165600
            @="C:\\Program Files (x86)\\Editor\\editor.exe %1"
        """.trimIndent()
        val txt = WindowsAssociations.parse(system, user).filter { it.extension == "txt" }
        assertEquals(listOf(Association("txt", "C:\\Program Files (x86)\\Editor\\editor.exe", "editor")), txt)
    }

    @Test
    fun wineBuiltinsAreIgnored() {
        val builtin = """
            [Software\\Classes\\.txt] 1
            @="txtfile"

            [Software\\Classes\\txtfile\\shell\\open\\command] 1
            @=str(2):"%SystemRoot%\\system32\\notepad.exe %1"

            [Software\\Classes\\.htm] 1
            @="htmlfile"

            [Software\\Classes\\htmlfile\\shell\\open\\command] 1
            @="\"C:\\windows\\system32\\winebrowser.exe\" -nohome \"%1\""
        """.trimIndent()
        assertEquals(emptyList<Association>(), WindowsAssociations.parse(builtin, ""))
    }

    @Test
    fun wineProgramsInProgramFilesAreIgnored() {
        // Wine installs its own WordPad, Internet Explorer and Media Player under Program Files.
        val wine = """
            [Software\\Classes\\.rtf] 1
            @="rtffile"

            [Software\\Classes\\rtffile\\shell\\open\\command] 1
            @="\"C:\\Program Files\\Windows NT\\Accessories\\wordpad.exe\" \"%1\""

            [Software\\Classes\\.html] 1
            @="htmlfile"

            [Software\\Classes\\htmlfile\\shell\\open\\command] 1
            @="\"C:\\Program Files (x86)\\Internet Explorer\\iexplore.exe\" \"%1\""

            [Software\\Classes\\.wma] 1
            @="WMP.wma"

            [Software\\Classes\\WMP.wma\\shell\\open\\command] 1
            @="\"C:\\Program Files\\Windows Media Player\\wmplayer.exe\" /play \"%1\""
        """.trimIndent()
        assertEquals(emptyList<Association>(), WindowsAssociations.parse(wine, ""))
    }

    @Test
    fun entryIsHiddenAndOpensFiles() {
        val entry = WindowsAssociations.desktopEntry("C:\\Program Files\\Notepad++\\notepad++.exe", "Notepad++", listOf("text/plain", "text/x-c"))
        assertTrue(entry, entry.startsWith("[Desktop Entry]\n"))
        assertTrue(entry, "\nNoDisplay=true\n" in entry)
        assertTrue(entry, "\nName=Notepad++\n" in entry)
        assertTrue(entry, "\nExec=handtop-windows open 'C:\\Program Files\\Notepad++\\notepad++.exe' %F\n" in entry)
        assertTrue(entry, "\nMimeType=text/plain;text/x-c;\n" in entry)
        assertTrue(entry, "\nCategories=X-HandTop-Windows;\n" in entry)
    }
}
