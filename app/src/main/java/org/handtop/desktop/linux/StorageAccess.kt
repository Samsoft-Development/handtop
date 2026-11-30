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

    /** What the "Allow access" button does. */
    enum class Request {
        /** Android 11+: the "All files access" screen. */
        ALL_FILES_SCREEN,
        /** Android 8-10: the storage permission dialog. */
        PERMISSION_DIALOG,
        /** Android 8-10, refused for good ("Don't ask again"): HandTop's page in Android's settings. */
        APP_SETTINGS,
    }

    /**
     * On Android [sdk]: once HandTop has [askedBefore] and Android no longer shows the dialog
     * ([dialogWouldShow] is false), a request would end at once with nothing on the screen, so the
     * button opens Android's settings instead (as Music does).
     */
    fun requestFor(sdk: Int, askedBefore: Boolean, dialogWouldShow: Boolean): Request = when {
        sdk >= Build.VERSION_CODES.R -> Request.ALL_FILES_SCREEN
        askedBefore && !dialogWouldShow -> Request.APP_SETTINGS
        else -> Request.PERMISSION_DIALOG
    }

    /**
     * Whether Android has already been asked for the storage group: by this button, or by Music
     * (it asks for reading storage on Android 8-10) while that is still refused. Once Music's
     * request was granted, asking for the rest of the group grants it without a dialog.
     */
    fun askedBefore(storageAsked: Boolean, musicAsked: Boolean, readGranted: Boolean): Boolean =
        storageAsked || (musicAsked && !readGranted)

    fun asked(context: Context): Boolean = prefs(context).getBoolean(ASKED, false)

    fun markAsked(context: Context) = prefs(context).edit().putBoolean(ASKED, true).apply()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private const val PREFS = "storage"
    private const val ASKED = "asked"

    /** The Activity behind a window's context (views get it wrapped), or null outside one. */
    tailrec fun activityOf(context: Context?): Activity? = when (context) {
        is Activity -> context
        is ContextWrapper -> activityOf(context.baseContext)
        else -> null
    }
}
