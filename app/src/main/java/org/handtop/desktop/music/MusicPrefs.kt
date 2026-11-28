package org.handtop.desktop.music

import android.content.Context
import org.json.JSONArray
import org.json.JSONException

/** The music player's settings and its saved queue. */
object MusicPrefs {

    const val PREFS = "music"

    /**
     * The playing position, saved every few seconds while playing: its own small file, so the whole
     * queue (thousands of items) is not rewritten each time.
     */
    private const val POSITION_PREFS = "music_position"

    private const val FOLDERS_MODE = "folders_mode"
    private const val FOLDERS = "folders"
    private const val QUEUE = "queue"
    private const val ASKED_ACCESS = "asked_access"
    private const val MODE_ALL = "all"
    private const val MODE_CHOSEN = "chosen"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun position(c: Context) = c.getSharedPreferences(POSITION_PREFS, Context.MODE_PRIVATE)

    fun queue(c: Context): SavedQueue? {
        val q = SavedQueue.fromJson(prefs(c).getString(QUEUE, null)) ?: return null
        val p = position(c)
        val id = p.getString("id", null) ?: return q
        return q.at(id, p.getInt("index", -1), p.getLong("position", 0))
    }

    fun saveQueue(c: Context, q: SavedQueue?) {
        prefs(c).edit().apply { if (q == null) remove(QUEUE) else putString(QUEUE, q.toJson()) }.apply()
        if (q == null) position(c).edit().clear().apply() else savePosition(c, q.uris[q.index], q.index, q.positionMs)
    }

    fun savePosition(c: Context, mediaId: String, index: Int, positionMs: Long) {
        position(c).edit().putString("id", mediaId).putInt("index", index).putLong("position", positionMs).apply()
    }

    /** The chosen folders, or null for all music. */
    fun chosenFolders(c: Context): Set<String>? {
        val p = prefs(c)
        if (p.getString(FOLDERS_MODE, MODE_ALL) != MODE_CHOSEN) return null
        return try {
            val array = JSONArray(p.getString(FOLDERS, "[]"))
            (0 until array.length()).map { array.getString(it) }.toSet()
        } catch (e: JSONException) {
            emptySet()
        }
    }

    fun setChosenFolders(c: Context, folders: Set<String>?) {
        prefs(c).edit().apply {
            if (folders == null) {
                putString(FOLDERS_MODE, MODE_ALL)
            } else {
                putString(FOLDERS_MODE, MODE_CHOSEN)
                putString(FOLDERS, JSONArray(folders.sorted()).toString())
            }
        }.apply()
    }

    fun askedAccess(c: Context): Boolean = prefs(c).getBoolean(ASKED_ACCESS, false)

    fun setAskedAccess(c: Context) = prefs(c).edit().putBoolean(ASKED_ACCESS, true).apply()
}
