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
