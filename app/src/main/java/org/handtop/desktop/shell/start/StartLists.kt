package org.handtop.desktop.shell.start

import android.content.Context
import org.json.JSONArray

/**
 * The Start menu's favorites and recent programs, as lists of [StartItem.key]s in the app's
 * preferences (file `start`). Favorites start as HandTop's programs; recent keeps the last
 * [RECENT_MAX] Linux programs started anywhere in HandTop, newest first.
 */
object StartLists {

    private const val PREFS = "start"
    private const val KEY_FAVORITES = "favorites"
    private const val KEY_RECENT = "recent"
    const val RECENT_MAX = 10

    val DEFAULT_FAVORITES: List<String> = StartCatalog.HANDTOP_IDS.map { StartItem.BUILTIN + it }

    // ---- pure ----

    /** Stored favorites; nothing stored or anything unreadable is the defaults, an empty list stays empty. */
    fun favoritesFromJson(text: String?): List<String> = read(text) ?: DEFAULT_FAVORITES

    /** Stored recent programs; nothing stored or anything unreadable is none. */
    fun recentFromJson(text: String?): List<String> = read(text) ?: emptyList()

    fun toJson(keys: List<String>): String = JSONArray().apply { keys.forEach { put(it) } }.toString()

    /** [key] added at the end, once. */
    fun pinned(list: List<String>, key: String): List<String> = if (key in list) list else list + key

    fun unpinned(list: List<String>, key: String): List<String> = list - key

    /** [key] moved (or added) to the front, at most [limit] keys. */
    fun recorded(list: List<String>, key: String, limit: Int = RECENT_MAX): List<String> = (listOf(key) + (list - key)).take(limit)

    private fun read(text: String?): List<String>? {
        if (text == null) return null
        return try {
            val array = JSONArray(text)
            List(array.length()) { array.getString(it) }
        } catch (_: Exception) {
            null
        }
    }

    // ---- stored ----

    fun favorites(context: Context): List<String> = favoritesFromJson(prefs(context).getString(KEY_FAVORITES, null))

    fun pin(context: Context, key: String) = save(context, KEY_FAVORITES, pinned(favorites(context), key))

    fun unpin(context: Context, key: String) = save(context, KEY_FAVORITES, unpinned(favorites(context), key))

    fun recent(context: Context): List<String> = recentFromJson(prefs(context).getString(KEY_RECENT, null))

    /** A Linux program was started (from anywhere in HandTop). */
    fun recordLaunch(context: Context, appId: String) =
        save(context, KEY_RECENT, recorded(recent(context), StartItem.LINUX + appId))

    private fun save(context: Context, key: String, keys: List<String>) {
        prefs(context).edit().putString(key, toJson(keys)).apply()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
