package am.samsoft.handtop.shell

import android.content.Context

/** Settings → Desktop: the processor and battery temperatures on the taskbar may be turned off. */
object TaskbarTemperatures {
    const val KEY = "taskbar_temperatures"

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(SettingsContent.PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)

    fun setEnabled(context: Context, on: Boolean) =
        context.getSharedPreferences(SettingsContent.PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
}
