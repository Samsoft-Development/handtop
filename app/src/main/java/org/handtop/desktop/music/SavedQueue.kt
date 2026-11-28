package org.handtop.desktop.music

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * The play queue as it is saved between runs: item URIs, the current one, its position, and the
 * shuffle and repeat modes ([repeat] is Media3's REPEAT_MODE_*: 0 off, 1 one, 2 all).
 */
data class SavedQueue(val uris: List<String>, val index: Int, val positionMs: Long, val shuffle: Boolean, val repeat: Int) {

    fun toJson(): String = JSONObject()
        .put("uris", JSONArray(uris))
        .put("index", index)
        .put("position", positionMs)
        .put("shuffle", shuffle)
        .put("repeat", repeat)
        .toString()

    /**
     * The queue at a later point of playback, saved on its own (cheap) while playing: applies only
     * when the item at [index] is still [mediaId].
     */
    fun at(mediaId: String, index: Int, positionMs: Long): SavedQueue =
        if (uris.getOrNull(index) == mediaId) copy(index = index, positionMs = positionMs.coerceAtLeast(0)) else this

    /**
     * The queue without the items [exists] rejects. When the current item is gone, the next
     * surviving one becomes current (else the last one), from its start. Nothing left: null.
     */
    fun keep(exists: (String) -> Boolean): SavedQueue? {
        val alive = uris.map(exists)
        val kept = uris.filterIndexed { i, _ -> alive[i] }
        if (kept.isEmpty()) return null
        val before = (0 until index.coerceIn(0, uris.size)).count { alive[it] }
        return if (alive.getOrElse(index) { false }) {
            copy(uris = kept, index = before)
        } else {
            copy(uris = kept, index = before.coerceAtMost(kept.size - 1), positionMs = 0)
        }
    }

    companion object {
        fun fromJson(text: String?): SavedQueue? {
            if (text == null) return null
            return try {
                val o = JSONObject(text)
                val array = o.getJSONArray("uris")
                val uris = (0 until array.length()).map { array.getString(it) }
                if (uris.isEmpty()) return null
                SavedQueue(
                    uris,
                    o.optInt("index").coerceIn(0, uris.size - 1),
                    o.optLong("position").coerceAtLeast(0),
                    o.optBoolean("shuffle"),
                    o.optInt("repeat").coerceIn(0, 2),
                )
            } catch (e: JSONException) {
                null
            }
        }
    }
}
