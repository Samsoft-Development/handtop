package org.handtop.desktop.music

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.handtop.desktop.R
import android.graphics.drawable.ColorDrawable
import org.handtop.desktop.ui.Palette
import org.handtop.desktop.ui.Themes
import org.handtop.desktop.ui.roundedRect
import org.handtop.desktop.ui.selectionMark
import org.handtop.desktop.ui.dpi
import org.handtop.desktop.ui.setGlyph
import org.handtop.desktop.ui.setThemedIcon
import org.handtop.desktop.widgets.media.MediaTime

/** One line of a page of the Music window. */
sealed class MusicRow {
    /** The page's own header (title, cover, buttons): one view, never recycled. */
    class Header(val view: View) : MusicRow()

    class Section(val label: String) : MusicRow()

    /**
     * A track; a tap plays [list] from [index]. [numbered]: an album's page, with track numbers
     * and the artist only where it is not the album's [albumArtist].
     */
    class TrackLine(
        val track: Track,
        val list: List<Track>,
        val index: Int,
        val numbered: Boolean = false,
        val albumArtist: String? = null,
        /** The entry's position in the playlist shown, or -1. */
        val entryIndex: Int = -1,
    ) : MusicRow()

    /** A playlist entry whose file is not found: dim, skipped when playing, removable. */
    class Missing(val entry: PlaylistEntry, val entryIndex: Int) : MusicRow()

    /** A line of explanation (an empty playlist). */
    class Note(val text: String) : MusicRow()

    class FolderLine(val node: FolderNode) : MusicRow()

    class ArtistLine(val artist: Artist) : MusicRow()

    class AlbumLine(val album: Album) : MusicRow()

    /** A row of album tiles. */
    class Tiles(val albums: List<Album>) : MusicRow()
}

/** Names shown for missing tags. */
object MusicLabels {
    fun artist(context: Context, name: String?): String = name ?: context.getString(R.string.music_unknown_artist)

    fun album(context: Context, title: String?): String = title ?: context.getString(R.string.music_unknown_album)

    fun albumArtist(context: Context, album: Album): String = when {
        album.artist != null -> album.artist
        album.various -> context.getString(R.string.music_various_artists)
        else -> context.getString(R.string.music_unknown_artist)
    }

    fun tracks(context: Context, count: Int): String = context.resources.getQuantityString(R.plurals.music_tracks, count, count)

    /** "12 tracks · 48:10". */
    fun tracksAndTime(context: Context, tracks: List<Track>): String =
        tracks(context, tracks.size) + " · " + MediaTime.format(tracks.sumOf { it.durationMs })

    /** A content URI for covers: the album's first track. */
    fun coverUri(album: Album): Uri? = album.tracks.firstOrNull()?.uri?.let(Uri::parse)
}

/** The rows of the page shown; one adapter for every page, so the list keeps one scroll model. */
class MusicRowAdapter(private val context: Context, private val covers: CoverLoader) : BaseAdapter() {

    var rows: List<MusicRow> = emptyList()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    /** Columns of track rows: 0 title only, 1 with the artist, 2 with the album too. */
    var columns = 2
    var tilesPerRow = 4
    var tileCoverPx = 300
    var onAlbum: (Album) -> Unit = {}
    /** The URI of the track playing now: marked in every list. */
    var playingUri: String? = null
    /** Rows picked (positions), and whether they were picked with a finger (marks shown). */
    var selected: Set<Int> = emptySet()
    var touchMode = false
    /** The row a drag would drop onto (marked), or -1. */
    var dropAt = -1

    override fun getCount() = rows.size
    override fun getItem(position: Int) = rows[position]
    override fun getItemId(position: Int) = position.toLong()
    override fun getViewTypeCount() = 8
    override fun areAllItemsEnabled() = false

    override fun isEnabled(position: Int) = when (rows[position]) {
        is MusicRow.Header, is MusicRow.Section, is MusicRow.Tiles, is MusicRow.Note -> false
        else -> true
    }

    override fun getItemViewType(position: Int) = when (rows[position]) {
        is MusicRow.Header -> AdapterView.ITEM_VIEW_TYPE_IGNORE
        is MusicRow.Section -> 0
        is MusicRow.TrackLine -> 1
        is MusicRow.FolderLine -> 2
        is MusicRow.ArtistLine -> 3
        is MusicRow.AlbumLine -> 4
        is MusicRow.Tiles -> 5
        is MusicRow.Missing -> 6
        is MusicRow.Note -> 7
    }

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View = when (val row = rows[position]) {
        is MusicRow.Header -> row.view
        is MusicRow.Section -> ((convertView as? SectionView) ?: SectionView(context)).apply { bind(row.label) }
        is MusicRow.TrackLine -> ((convertView as? TrackView) ?: TrackView(context)).apply {
            bind(row, columns, row.track.uri == playingUri, position in selected, touchMode, position == dropAt)
        }
        is MusicRow.Missing -> ((convertView as? MissingView) ?: MissingView(context)).apply {
            bind(row, position in selected, touchMode, position == dropAt)
        }
        is MusicRow.Note -> ((convertView as? NoteView) ?: NoteView(context)).apply { bind(row.text) }
        is MusicRow.FolderLine -> ((convertView as? FolderView) ?: FolderView(context)).apply { bind(row.node) }
        is MusicRow.ArtistLine -> ((convertView as? ArtistView) ?: ArtistView(context)).apply { bind(row.artist) }
        is MusicRow.AlbumLine -> ((convertView as? AlbumLineView) ?: AlbumLineView(context, covers)).apply { bind(row.album) }
        is MusicRow.Tiles -> {
            val view = (convertView as? TileRowView)?.takeIf { it.size == tilesPerRow } ?: TileRowView(context, covers, tilesPerRow)
            view.bind(row.albums, tileCoverPx, onAlbum)
            view
        }
    }
}

private fun Context.rowText(size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
    textSize = size
    setTextColor(color)
    isSingleLine = true
    ellipsize = TextUtils.TruncateAt.END
    if (bold) setTypeface(typeface, Typeface.BOLD)
}

private class SectionView(context: Context) : LinearLayout(context) {
    private val label = context.rowText(13f, Palette.TEXT_DIM, bold = true)

    init {
        gravity = Gravity.BOTTOM
        setPadding(dpi(16), dpi(16), dpi(16), dpi(6))
        addView(label)
    }

    fun bind(text: String) {
        label.text = text
    }
}

/** A track: (number) · title · artist · album · length; the playing one marked in the accent colour. */
private class TrackView(context: Context) : LinearLayout(context) {
    private val mark = ImageView(context)
    private val number = context.rowText(13f, Palette.TEXT_DIM).apply { gravity = Gravity.END }
    private val title = context.rowText(14f, Palette.TEXT)
    private val artist = context.rowText(13f, Palette.TEXT_DIM)
    private val album = context.rowText(13f, Palette.TEXT_DIM)
    private val length = context.rowText(13f, Palette.TEXT_DIM).apply { gravity = Gravity.END }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dpi(8), 0, dpi(16), 0)
        addView(mark, LayoutParams(dpi(16), dpi(16)).apply { marginEnd = dpi(6) })
        addView(number, LayoutParams(dpi(28), LayoutParams.WRAP_CONTENT).apply { marginEnd = dpi(12) })
        addView(title, LayoutParams(0, LayoutParams.WRAP_CONTENT, 2f).apply { marginEnd = dpi(12) })
        addView(artist, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.3f).apply { marginEnd = dpi(12) })
        addView(album, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.3f).apply { marginEnd = dpi(12) })
        addView(length, LayoutParams(dpi(52), LayoutParams.WRAP_CONTENT))
        layoutParams = AbsListView.LayoutParams(LayoutParams.MATCH_PARENT, dpi(40))
    }

    fun bind(row: MusicRow.TrackLine, columns: Int, playing: Boolean, picked: Boolean, touchMode: Boolean, dropHere: Boolean) {
        val t = row.track
        markRow(this, mark, playing, picked, touchMode, dropHere)
        title.setTextColor(
            when {
                picked -> Palette.SELECTION_TEXT
                playing -> Palette.ACCENT
                else -> Palette.TEXT
            },
        )
        title.setTypeface(null, if (playing) Typeface.BOLD else Typeface.NORMAL)
        val minor = if (picked && Themes.current.bevelled) Palette.SELECTION_TEXT else Palette.TEXT_DIM
        for (v in listOf(number, artist, album, length)) v.setTextColor(minor)
        number.visibility = if (row.numbered) VISIBLE else GONE
        if (row.numbered) number.text = if (t.number > 0) t.number.toString() else ""
        title.text = t.title
        artist.text = MusicLabels.artist(context, t.artist)
        album.text = MusicLabels.album(context, t.album)
        // An album's page names the album above; its tracks show their artist only when it differs.
        artist.visibility = when {
            columns < 1 -> GONE
            row.numbered && t.artist == row.albumArtist -> INVISIBLE
            else -> VISIBLE
        }
        album.visibility = if (columns >= 2 && !row.numbered) VISIBLE else GONE
        length.text = if (t.durationMs > 0) MediaTime.format(t.durationMs) else ""
    }
}

private class FolderView(context: Context) : LinearLayout(context) {
    private val icon = ImageView(context)
    private val name = context.rowText(14f, Palette.TEXT)
    private val count = context.rowText(13f, Palette.TEXT_DIM).apply { gravity = Gravity.END }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dpi(16), 0, dpi(16), 0)
        addView(icon, LayoutParams(dpi(22), dpi(22)).apply { marginEnd = dpi(12) })
        addView(name, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(count, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        layoutParams = AbsListView.LayoutParams(LayoutParams.MATCH_PARENT, dpi(40))
    }

    fun bind(node: FolderNode) {
        icon.setThemedIcon(R.drawable.ic_folder)
        name.text = node.name
        count.text = MusicLabels.tracks(context, node.count)
    }
}

private class ArtistView(context: Context) : LinearLayout(context) {
    private val initial = context.rowText(16f, Palette.TEXT, bold = true).apply { gravity = Gravity.CENTER }
    private val name = context.rowText(14f, Palette.TEXT)
    private val count = context.rowText(13f, Palette.TEXT_DIM).apply { gravity = Gravity.END }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dpi(16), 0, dpi(16), 0)
        addView(initial, LayoutParams(dpi(34), dpi(34)).apply { marginEnd = dpi(12) })
        addView(name, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(count, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        layoutParams = AbsListView.LayoutParams(LayoutParams.MATCH_PARENT, dpi(48))
    }

    fun bind(artist: Artist) {
        initial.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(Palette.CHIP)
        }
        val label = MusicLabels.artist(context, artist.name)
        initial.text = if (artist.name == null) "?" else label.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
        name.text = label
        count.text = MusicLabels.tracks(context, artist.tracks.size)
    }
}

/**
 * How a track row is marked: picked rows in the selection colour (with a mark when picked with a
 * finger), the playing one with ▶, the row a drag would drop onto outlined in the accent colour.
 */
private fun markRow(row: View, mark: ImageView, playing: Boolean, picked: Boolean, touchMode: Boolean, dropHere: Boolean) {
    val context = row.context
    row.background = if (picked) ColorDrawable(Palette.SELECTION) else null
    row.foreground = if (dropHere) roundedRect(0, 0f, Palette.ACCENT, context.dpi(2)) else null
    when {
        touchMode -> {
            mark.visibility = View.VISIBLE
            mark.clearColorFilter()
            mark.setImageDrawable(context.selectionMark(picked))
        }
        playing -> {
            mark.visibility = View.VISIBLE
            mark.setGlyph(R.drawable.player_play, if (picked && Themes.current.bevelled) Palette.SELECTION_TEXT else Palette.ACCENT)
        }
        else -> mark.visibility = View.INVISIBLE
    }
}

/** A playlist entry whose file is gone: its title, dim, and «file not found». */
private class MissingView(context: Context) : LinearLayout(context) {
    private val mark = ImageView(context)
    private val title = context.rowText(14f, Palette.TEXT_DIM)
    private val note = context.rowText(13f, Palette.TEXT_DIM).apply { setTypeface(typeface, Typeface.ITALIC) }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dpi(8), 0, dpi(16), 0)
        addView(mark, LayoutParams(dpi(16), dpi(16)).apply { marginEnd = dpi(6) })
        addView(title, LayoutParams(0, LayoutParams.WRAP_CONTENT, 2f).apply { marginEnd = dpi(12) })
        addView(note, LayoutParams(0, LayoutParams.WRAP_CONTENT, 2.6f))
        layoutParams = AbsListView.LayoutParams(LayoutParams.MATCH_PARENT, dpi(40))
    }

    fun bind(row: MusicRow.Missing, picked: Boolean, touchMode: Boolean, dropHere: Boolean) {
        markRow(this, mark, false, picked, touchMode, dropHere)
        title.text = row.entry.title
        note.text = context.getString(R.string.music_missing)
        val color = if (picked) Palette.SELECTION_TEXT else Palette.TEXT_DIM
        title.setTextColor(color)
        note.setTextColor(color)
    }
}

private class NoteView(context: Context) : LinearLayout(context) {
    private val text = TextView(context).apply {
        textSize = 14f
        setTextColor(Palette.TEXT_DIM)
    }

    init {
        setPadding(dpi(16), dpi(14), dpi(16), dpi(14))
        addView(text)
    }

    fun bind(value: String) {
        text.text = value
    }
}

/** An album in search results: a small cover, the title and the artist. */
private class AlbumLineView(context: Context, private val covers: CoverLoader) : LinearLayout(context) {
    private val cover = ImageView(context)
    private val title = context.rowText(14f, Palette.TEXT)
    private val artist = context.rowText(13f, Palette.TEXT_DIM)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dpi(16), 0, dpi(16), 0)
        addView(cover, LayoutParams(dpi(36), dpi(36)).apply { marginEnd = dpi(12) })
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            addView(title)
            addView(artist)
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        layoutParams = AbsListView.LayoutParams(LayoutParams.MATCH_PARENT, dpi(52))
    }

    fun bind(album: Album) {
        covers.bind(cover, album.id, MusicLabels.coverUri(album), dpi(36))
        title.text = MusicLabels.album(context, album.title)
        artist.text = MusicLabels.albumArtist(context, album)
    }
}
