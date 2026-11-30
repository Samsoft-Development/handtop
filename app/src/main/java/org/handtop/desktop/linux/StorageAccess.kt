package org.handtop.desktop.linux

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build

/**
 * How HandTop gets the phone's files (for Files and for Linux as /sdcard). Android 11 and newer
 * have the "All files access" screen; Android 8-10 have no such screen and ask for the storage
 * permission in a dialog instead (Android 10 also needs `requestLegacyExternalStorage`).
 */
object StorageAccess {

    /** The permission dialog's request code; the desktop needs no answer (it refreshes on resume). */
    const val REQUEST_CODE = 5

    /** The runtime permissions that give access on Android [sdk]; empty where "All files access" does. */
    fun permissionsFor(sdk: Int): List<String> =
        if (sdk >= Build.VERSION_CODES.R) emptyList()
        else listOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)

    /** The Activity behind a window's context (views get it wrapped), or null outside one. */
    tailrec fun activityOf(context: Context?): Activity? = when (context) {
        is Activity -> context
        is ContextWrapper -> activityOf(context.baseContext)
        else -> null
    }
}
