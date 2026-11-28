package org.handtop.desktop.shell

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ShortcutsJsonTest {

    @Test
    fun musicShortcutIsReadBack() =
        assertEquals(Shortcut.BuiltIn("music"), Shortcuts.fromJson(JSONObject("""{"type":"builtin","id":"music"}""")))

    @Test
    fun musicIsNotADefault() = assertFalse(Shortcuts.MUSIC in Shortcuts.BUILT_IN)

    @Test
    fun unknownBuiltInIsDropped() = assertNull(Shortcuts.fromJson(JSONObject("""{"type":"builtin","id":"radio"}""")))
}
