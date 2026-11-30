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
 * 50–60 % look wider than that. Tablets and an unfolded Fold lie on their side as before.
 */
object PhoneOrientation {

    private const val KEY = "orientation"
    /** Automatic under Android's rotation lock: how HandTop stood when the lock came on ("portrait" | "landscape"). */
    private const val KEY_HELD = "orientation_held"
    private const val PHONE_MAX_DP = 600

    fun choice(context: Context): OrientationChoice =
        OrientationChoice.fromKey(prefs(context).getString(KEY, null))

    fun setChoice(context: Context, choice: OrientationChoice) {
        prefs(context).edit().putString(KEY, choice.key).apply()
    }

    /** How Automatic holds HandTop while the rotation lock is on: true upright, false on its side, null not held. */
    fun heldPortrait(context: Context): Boolean? = when (prefs(context).getString(KEY_HELD, null)) {
        "portrait" -> true
        "landscape" -> false
        else -> null
    }

    fun setHeld(context: Context, portrait: Boolean?) {
        prefs(context).edit().apply {
            if (portrait == null) remove(KEY_HELD) else putString(KEY_HELD, if (portrait) "portrait" else "landscape")
        }.apply()
    }

    /** The screen is a phone's own: not the desktop display, and its short side under 600 dp. */
    fun isPhoneScreen(desktop: Boolean, shortSidePx: Int, systemDpi: Int): Boolean =
        !desktop && shortSidePx * 160 / systemDpi < PHONE_MAX_DP

    /**
     * The orientation to ask Android for. Automatic follows the phone, but while Android's
     * rotation lock is on it keeps HandTop as it stood ([heldPortrait]; the user's choice «1б») —
     * not Android's LOCKED, which is the display's last rotation (the launcher's, upright). On
     * the desktop display (DeX, a monitor) the system decides; a tablet or an unfolded Fold lies
     * on its side as the manifest always held it.
     */
    fun requested(choice: OrientationChoice, phone: Boolean, desktop: Boolean, rotationLocked: Boolean, heldPortrait: Boolean = false): Int = when {
        desktop -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        !phone -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        choice == OrientationChoice.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        choice == OrientationChoice.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        !rotationLocked -> ActivityInfo.SCREEN_ORIENTATION_USER
        heldPortrait -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    /** The desktop works "like a phone": HandTop is on a phone's screen and stands upright. */
    fun portraitDesktop(phone: Boolean, widthPx: Int, heightPx: Int): Boolean = phone && heightPx > widthPx

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(Themes.PREFS, Context.MODE_PRIVATE)
}
