package org.handtop.desktop.linux

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StorageAccessTest {

    private val legacy = listOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)

    @Test
    fun belowAndroid11TheStoragePermissionGivesAccess() {
        assertEquals(legacy, StorageAccess.permissionsFor(26))
        assertEquals(legacy, StorageAccess.permissionsFor(29))
    }

    @Test
    fun fromAndroid11AllFilesAccessDoes() {
        assertEquals(emptyList<String>(), StorageAccess.permissionsFor(30))
        assertEquals(emptyList<String>(), StorageAccess.permissionsFor(37))
    }

    @Test
    fun android11AndNewerOpenTheAllFilesScreen() {
        assertEquals(StorageAccess.Request.ALL_FILES_SCREEN, StorageAccess.requestFor(30, askedBefore = true, dialogWouldShow = false))
        assertEquals(StorageAccess.Request.ALL_FILES_SCREEN, StorageAccess.requestFor(37, askedBefore = false, dialogWouldShow = false))
    }

    @Test
    fun belowAndroid11TheDialogAsksUntilRefusedForGood() {
        assertEquals(StorageAccess.Request.PERMISSION_DIALOG, StorageAccess.requestFor(29, askedBefore = false, dialogWouldShow = false))
        assertEquals(StorageAccess.Request.PERMISSION_DIALOG, StorageAccess.requestFor(26, askedBefore = true, dialogWouldShow = true))
    }

    @Test
    fun refusedForGoodOpensHandTopsPageInAndroidSettings() {
        // "Don't ask again": Android shows no dialog any more, the button would do nothing.
        assertEquals(StorageAccess.Request.APP_SETTINGS, StorageAccess.requestFor(29, askedBefore = true, dialogWouldShow = false))
    }

    @Test
    fun musicsRefusalCountsOnlyWhileTheStorageGroupIsRefused() {
        assertEquals(false, StorageAccess.askedBefore(storageAsked = false, musicAsked = false, readGranted = false))
        assertEquals(true, StorageAccess.askedBefore(storageAsked = true, musicAsked = false, readGranted = true))
        // Music asked for the same storage group and was refused: Android may never ask again.
        assertEquals(true, StorageAccess.askedBefore(storageAsked = false, musicAsked = true, readGranted = false))
        // Music's request was granted: asking for the rest of the group grants it without a dialog.
        assertEquals(false, StorageAccess.askedBefore(storageAsked = false, musicAsked = true, readGranted = true))
    }

    @Test
    fun manifestGrantsLegacyStorage() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        fun maxSdkOf(permission: String): Int? =
            Regex("""<uses-permission\s+android:name="$permission"(?:\s+android:maxSdkVersion="(\d+)")?\s*/>""")
                .find(manifest)?.let { it.groupValues[1].toIntOrNull() ?: Int.MAX_VALUE }

        // Android 8-10 ask for these; Android 10 also needs the legacy flag, or scoped storage hides the files.
        assertEquals(29, maxSdkOf(Manifest.permission.WRITE_EXTERNAL_STORAGE))
        assertTrue((maxSdkOf(Manifest.permission.READ_EXTERNAL_STORAGE) ?: 0) >= 29)
        assertTrue(Regex("""<application[^>]*android:requestLegacyExternalStorage="true"""").containsMatchIn(manifest))
    }
}
