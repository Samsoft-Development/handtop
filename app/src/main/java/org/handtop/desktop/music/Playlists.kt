package org.handtop.desktop.music

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.math.abs

/**
 * One playlist line. Keeps enough to find the file again after Android renumbers it ([folder] +
 * [fileName]) or after it moves ([title] + [durationMs]).
 */
data class PlaylistEntry(val id: Long, val folder: String, val fileName: String, val title: String, val durationMs: Long) {
    companion object {
        fun of(t: Track) = PlaylistEntry(t.id, t.folder, t.fileName, t.title, t.durationMs)
    }
}

/** A playlist; [id] is a random UUID string. */
data class Playlist(val id: String, val name: String, val entries: List<PlaylistEntry>)

object Playlists {

    /** How far a moved file's length may drift and still count as the same track. */
    private const val DURATION_SLACK_MS = 1000L

    fun toJson(list: List<Playlist>): String {
        val playlists = JSONArray()
        for (p in list) {
            val entries = JSONArray()
            for (e in p.entries) {
                entries.put(
                    JSONObject()
                        .put("id", e.id)
                        .put("folder", e.folder)
                        .put("file", e.fileName)
                        .put("title", e.title)
                        .put("duration", e.durationMs),
                )
            }
            playlists.put(JSONObject().put("id", p.id).put("name", p.name).put("entries", entries))
        }
        return JSONObject().put("version", 1).put("playlists", playlists).toString()
    }

    fun fromJson(text: String?): List<Playlist> = parse(text) ?: emptyList()

    /** The playlists in [text], or null when it is not a playlists file. */
    internal fun parse(text: String?): List<Playlist>? {
        if (text == null) return null
        return try {
            val playlists = JSONObject(text).getJSONArray("playlists")
            (0 until playlists.length()).map { i ->
                val p = playlists.getJSONObject(i)
                val entries = p.optJSONArray("entries") ?: JSONArray()
                Playlist(
                    p.getString("id"),
                    p.getString("name"),
                    (0 until entries.length()).mapNotNull { j ->
                        val e = entries.optJSONObject(j) ?: return@mapNotNull null
                        PlaylistEntry(
                            e.optLong("id", -1),
                            e.optString("folder"),
                            e.optString("file"),
                            e.optString("title"),
                            e.optLong("duration"),
                        )
                    },
                )
            }
        } catch (e: JSONException) {
            null
        }
    }

    /**
     * The library's track for [entry]: by id while it is still the same file (folder and name:
     * Android renumbers its catalog, and "01.mp3" is in many albums), else by folder and file
     * name, else the one track with the same title and length. Null = not found.
     */
    fun resolve(entry: PlaylistEntry, library: Library): Track? {
        library.track(entry.id)?.let { if (it.fileName == entry.fileName && it.folder == entry.folder) return it }
        library.track(entry.folder, entry.fileName)?.let { return it }
        return library.tracks
            .filter { it.title == entry.title && abs(it.durationMs - entry.durationMs) <= DURATION_SLACK_MS }
            .singleOrNull()
    }

    fun add(p: Playlist, tracks: List<Track>, at: Int = p.entries.size): Playlist {
        val list = p.entries.toMutableList()
        list.addAll(at.coerceIn(0, list.size), tracks.map(PlaylistEntry::of))
        return p.copy(entries = list)
    }

    /** Moves the entry at [from] so that it ends up at [to]. */
    fun move(p: Playlist, from: Int, to: Int): Playlist {
        if (from !in p.entries.indices) return p
        val list = p.entries.toMutableList()
        val e = list.removeAt(from)
        list.add(to.coerceIn(0, list.size), e)
        return p.copy(entries = list)
    }

    /**
     * Moves the entries at [indices] (in their order) to before the entry now at [to], or to the
     * end ([to] = size). Dropped onto one of themselves: nothing changes.
     */
    fun moveAll(p: Playlist, indices: Set<Int>, to: Int): Playlist {
        if (to in indices || indices.isEmpty()) return p
        val moved = p.entries.filterIndexed { i, _ -> i in indices }
        val rest = p.entries.filterIndexed { i, _ -> i !in indices }
        val at = (to - indices.count { it < to }).coerceIn(0, rest.size)
        return p.copy(entries = rest.take(at) + moved + rest.drop(at))
    }

    fun removeAt(p: Playlist, indices: Set<Int>): Playlist =
        p.copy(entries = p.entries.filterIndexed { i, _ -> i !in indices })
}

/** Playlists on disk. Call off the main thread. */
class PlaylistStore(private val file: File) {

    /** The playlists; null when the file is there but cannot be read now (it must not be overwritten). */
    fun load(): List<Playlist>? {
        if (!file.exists()) return emptyList()
        val text = try {
            file.readText()
        } catch (e: IOException) {
            return null
        }
        Playlists.parse(text)?.let { return it }
        // Keep a broken file aside instead of overwriting the user's playlists on the next save.
        val bad = File(file.path + ".bad")
        try {
            Files.move(file.toPath(), bad.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (e: IOException) {
            // Leave it where it is.
        }
        return emptyList()
    }

    fun save(list: List<Playlist>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(Playlists.toJson(list))
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
