package org.handtop.desktop.shell

import android.content.Context
import android.content.pm.ActivityInfo
import org.handtop.desktop.ui.Themes

/** How HandTop stands on the phone's own screen (Settings → Display). */
enum class OrientationChoice(val key: String) {
    LANDSCAPE("landscape"),
    PORTRAIT("portrait"),
    AUTO("auto");

    companion object {
        /** The stored choice; nothing stored or anything unknown is landscape, as HandTop always was. */
        fun fromKey(key: String?): OrientationChoice = entries.firstOrNull { it.key == key } ?: LANDSCAPE
    }
}

/**
 * The orientation of HandTop on the phone's own screen, and when the desktop is in portrait
 * mode. Only a real phone counts: the built-in screen (not DeX, not a monitor) whose short side
 * is under 600 dp by the system's own density — HandTop's interface scale would make a phone at
 * 50–60 % look wider than that. Tablets and an unfolded Fold are left to Android.
 */
object PhoneOrientation {

    private const val KEY = "orientation"
    private const val PHONE_MAX_DP = 600

    fun choice(context: Context): OrientationChoice =
        OrientationChoice.fromKey(prefs(context).getString(KEY, null))

    fun setChoice(context: Context, choice: OrientationChoice) {
        prefs(context).edit().putString(KEY, choice.key).apply()
    }

    /** The screen is a phone's own: not the desktop display, and its short side under 600 dp. */
    fun isPhoneScreen(desktop: Boolean, shortSidePx: Int, systemDpi: Int): Boolean =
        !desktop && shortSidePx * 160 / systemDpi < PHONE_MAX_DP

    /**
     * The orientation to ask Android for. Automatic follows the phone, but while Android's
     * rotation lock is on it stays as it is (the user's choice, «1б»). Anywhere but a phone
     * the system decides, as it always did.
     */
    fun requested(choice: OrientationChoice, phone: Boolean, rotationLocked: Boolean): Int = when {
        !phone -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        choice == OrientationChoice.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        choice == OrientationChoice.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        rotationLocked -> ActivityInfo.SCREEN_ORIENTATION_LOCKED
        else -> ActivityInfo.SCREEN_ORIENTATION_USER
    }

    /** The desktop works "like a phone": HandTop is on a phone's screen and stands upright. */
    fun portraitDesktop(phone: Boolean, widthPx: Int, heightPx: Int): Boolean = phone && heightPx > widthPx

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(Themes.PREFS, Context.MODE_PRIVATE)
}
