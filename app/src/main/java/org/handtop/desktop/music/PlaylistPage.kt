package org.handtop.desktop.music

import android.content.Context
import android.view.View
import org.handtop.desktop.R

/** A playlist's page: its entries found in the library, the missing ones dim, a hint when empty. */
object PlaylistPage {

    /** The entries of [playlist] that can play now, in order. */
    fun playable(playlist: Playlist, library: Library): List<Track> = playlist.entries.mapNotNull { Playlists.resolve(it, library) }

    /** The page's rows: [header] (given what plays), then one row per entry. */
    fun rows(context: Context, playlist: Playlist, library: Library, header: (List<Track>) -> View): List<MusicRow> {
        val resolved = playlist.entries.map { Playlists.resolve(it, library) }
        val playable = resolved.filterNotNull()
        val rows = ArrayList<MusicRow>(resolved.size + 2)
        rows += MusicRow.Header(header(playable))
        if (playlist.entries.isEmpty()) {
            rows += MusicRow.Note(context.getString(R.string.music_playlist_empty))
            return rows
        }
        var played = 0
        resolved.forEachIndexed { i, track ->
            rows += if (track != null) {
                MusicRow.TrackLine(track, playable, played++, entryIndex = i)
            } else {
                MusicRow.Missing(playlist.entries[i], i)
            }
        }
        return rows
    }
}
