package org.handtop.desktop.music

import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.widget.AbsListView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.handtop.desktop.ui.Palette
import org.handtop.desktop.ui.dpi
import org.handtop.desktop.ui.selectableBackground

/**
 * A row of album tiles (cover, title, artist) in the Music window's list: the album grid is
 * rows of [size] tiles, so it scrolls and recycles like every other page.
 */
class TileRowView(context: Context, private val covers: CoverLoader, val size: Int) : LinearLayout(context) {

    private val tiles = List(size) { Tile(context) }

    init {
        orientation = HORIZONTAL
        setPadding(dpi(10), dpi(4), dpi(10), dpi(4))
        for (tile in tiles) addView(tile, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        layoutParams = AbsListView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
    }

    fun bind(albums: List<Album>, coverPx: Int, onAlbum: (Album) -> Unit) {
        tiles.forEachIndexed { i, tile ->
            val album = albums.getOrNull(i)
            tile.visibility = if (album == null) INVISIBLE else VISIBLE
            if (album != null) tile.bind(album, coverPx, onAlbum)
        }
    }

    private inner class Tile(context: Context) : LinearLayout(context) {
        private val cover = object : ImageView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = super.onMeasure(widthMeasureSpec, widthMeasureSpec)
        }
        private val title = TextView(context).apply {
            textSize = 14f
            setTextColor(Palette.TEXT)
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dpi(6), 0, 0)
        }
        private val artist = TextView(context).apply {
            textSize = 12f
            setTextColor(Palette.TEXT_DIM)
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }

        init {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dpi(6), dpi(6), dpi(6), dpi(8))
            foreground = context.selectableBackground()
            addView(cover, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(title, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(artist, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }

        fun bind(album: Album, coverPx: Int, onAlbum: (Album) -> Unit) {
            covers.bind(cover, album.id, MusicLabels.coverUri(album), coverPx)
            title.text = MusicLabels.album(context, album.title)
            artist.text = MusicLabels.albumArtist(context, album)
            contentDescription = title.text
            setOnClickListener { onAlbum(album) }
        }
    }
}
