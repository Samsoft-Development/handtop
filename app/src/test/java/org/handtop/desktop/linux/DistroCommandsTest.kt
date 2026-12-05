package org.handtop.desktop.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DistroCommandsTest {

    @Test
    fun box64sOwnMessagesAreNotShownAsProgress() {
        // box64 prints this (in colour) for every Wine command; it reads like a failure.
        val line = "[\u001B[31mBOX64\u001B[0m] Error initializing native libSDL2-2.0.so.0 (last dlerror is libSDL2-2.0.so.0: cannot open shared object file: No such file or directory)"
        assertNull(DistroCommands.displayLine(line))
    }

    @Test
    fun terminalColoursAreRemoved() {
        assertEquals("Setting up libfoo1 (1.2-3) ...", DistroCommands.displayLine("\u001B[1mSetting up\u001B[0m libfoo1 (1.2-3) ..."))
        assertEquals("Unpacking libfoo1 (1.2-3) ...", DistroCommands.displayLine("Unpacking libfoo1 (1.2-3) ..."))
    }

    @Test
    fun emptyAfterCleaningIsNothing() {
        assertNull(DistroCommands.displayLine("\u001B[0m"))
    }
}
