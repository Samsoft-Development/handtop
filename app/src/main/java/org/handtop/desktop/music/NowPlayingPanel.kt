package org.handtop.desktop.music

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.TextUtils
import android.view.DragEvent
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import org.handtop.desktop.R
import org.handtop.desktop.ui.Bevel
import org.handtop.desktop.ui.MenuEntry
import org.handtop.desktop.ui.Palette
import org.handtop.desktop.ui.Themes
import org.handtop.desktop.ui.bevel
import org.handtop.desktop.ui.dpi
import org.handtop.desktop.ui.pushButton
import org.handtop.desktop.ui.roundedRect
import org.handtop.desktop.ui.selectableBackground
import org.handtop.desktop.ui.setGlyph
import org.handtop.desktop.ui.showPopupMenu

/** The queue in play order (shuffle followed), the current track marked. */
@UnstableApi
class QueueView(context: Context) : ListView(context) {

    private var player: Player? = null
    private var order = IntArray(0)
    private var current = C.INDEX_UNSET
    private val window = Timeline.Window()
    private var rawX = 0f
    private var rawY = 0f
    private var downX = 0f
    private var downY = 0f
    private var pressed = INVALID_POSITION
    private var mouse = false
    private var longPressed = false
    private var dragging = false
    private var dropAt = -1
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    /** The library's track for a queue item's URI (for dragging it onto a playlist). */
    var trackOf: (String) -> Track? = { null }

    private val adapter = object : BaseAdapter() {
        override fun getCount() = order.size
        override fun getItem(position: Int) = order[position]
        override fun getItemId(position: Int) = order[position].toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView as? Row ?: Row()
            val index = order[position]
            val meta = player?.currentTimeline?.takeIf { index < it.windowCount }?.getWindow(index, window)?.mediaItem?.mediaMetadata
                ?: MediaMetadata.EMPTY
            row.bind(meta, index == current, position == dropAt)
            return row
        }
    }

    private val events = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_MEDIA_METADATA_CHANGED,
                )
            ) {
                refresh()
            }
        }
    }

    init {
        setAdapter(adapter)
        divider = null
        isFocusable = false
        isFastScrollEnabled = true
        selector = context.selectableBackground() ?: selector
        setOnItemClickListener { _, _, position, _ ->
            player?.let {
                it.seekTo(order[position], 0)
                if (it.playbackState == Player.STATE_IDLE) it.prepare()
                it.play()
            }
        }
        setOnItemLongClickListener { _, _, position, _ ->
            // A mouse gets the menu at once; a finger's waits: a move instead starts a drag.
            if (mouse) menu(position) else longPressed = true
            true
        }
        setOnTouchListener { _, e -> touch(e) }
        setOnDragListener { _, e -> drag(e) }
    }

    private fun touch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                rawX = e.rawX
                rawY = e.rawY
                downX = e.x
                downY = e.y
                pressed = pointToPosition(e.x.toInt(), e.y.toInt())
                longPressed = false
                dragging = false
                mouse = e.isFromSource(InputDevice.SOURCE_MOUSE)
                if (mouse && e.buttonState and MotionEvent.BUTTON_SECONDARY != 0 && pressed != INVALID_POSITION) {
                    menu(pressed)
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging || pressed == INVALID_POSITION) return longPressed
                val moved = Math.hypot((e.x - downX).toDouble(), (e.y - downY).toDouble()) > touchSlop
                if (moved && (longPressed || (mouse && e.buttonState and MotionEvent.BUTTON_PRIMARY != 0))) {
                    startDrag(pressed)
                    return true
                }
                return longPressed
            }
            MotionEvent.ACTION_UP -> if (longPressed && !dragging) {
                longPressed = false
                rawX = e.rawX
                rawY = e.rawY
                menu(pressed)
                return true
            }
            MotionEvent.ACTION_CANCEL -> longPressed = false
        }
        return false
    }

    /** Drags the queue item at [position]: to reorder the queue, or onto a playlist. */
    private fun startDrag(position: Int) {
        val p = player ?: return
        val index = order.getOrNull(position) ?: return
        if (index >= p.mediaItemCount) return
        val item = p.getMediaItemAt(index)
        longPressed = false
        dragging = true
        val label = item.mediaMetadata.title?.toString() ?: ""
        val payload = TrackDrag(listOfNotNull(trackOf(item.mediaId)), fromQueue = index)
        if (!startDragAndDrop(null, TrackDragShadow(context, label), payload, 0)) dragging = false
    }

    /** Tracks dropped here join the queue at that row; a queue item dropped here moves there. */
    private fun drag(e: DragEvent): Boolean {
        val drag = e.localState as? TrackDrag ?: return false
        val p = player ?: return false
        when (e.action) {
            DragEvent.ACTION_DRAG_STARTED -> return true
            DragEvent.ACTION_DRAG_LOCATION -> showDrop(rowAt(e.y))
            DragEvent.ACTION_DRAG_EXITED -> showDrop(-1)
            DragEvent.ACTION_DRAG_ENDED -> {
                showDrop(-1)
                dragging = false
            }
            DragEvent.ACTION_DROP -> {
                val row = rowAt(e.y)
                showDrop(-1)
                val from = drag.fromQueue
                if (from != null) {
                    // In a shuffled queue the list shows the play order: moving would not change it.
                    if (p.shuffleModeEnabled || from >= p.mediaItemCount) return true
                    val to = if (row >= order.size) p.mediaItemCount - 1 else if (row > from) row - 1 else row
                    if (to != from) p.moveMediaItem(from, to)
                } else if (drag.tracks.isNotEmpty()) {
                    val at = when {
                        row >= order.size -> p.mediaItemCount
                        p.shuffleModeEnabled -> order[row]
                        else -> row
                    }
                    p.addMediaItems(at, drag.tracks.map(MusicItems::of))
                }
            }
        }
        return true
    }

    /** The row under [y], or the end of the queue. */
    private fun rowAt(y: Float): Int {
        val position = pointToPosition(width / 2, y.toInt())
        return if (position == INVALID_POSITION) order.size else position
    }

    private fun showDrop(row: Int) {
        val at = if (row >= order.size) -1 else row
        if (at == dropAt) return
        dropAt = at
        adapter.notifyDataSetChanged()
    }

    fun bind(p: Player?) {
        if (p === player) return
        player?.removeListener(events)
        player = p
        p?.addListener(events)
        refresh()
    }

    fun release() = bind(null)

    private fun refresh() {
        val p = player
        val before = current
        val oldOrder = order
        order = p?.let { playOrder(it) } ?: IntArray(0)
        current = p?.currentMediaItemIndex ?: C.INDEX_UNSET
        adapter.notifyDataSetChanged()
        // A new track, or a new order (shuffle on): the current one comes into sight.
        if (current != before || !order.contentEquals(oldOrder)) {
            val at = order.indexOf(current)
            if (at >= 0 && (at < firstVisiblePosition || at > lastVisiblePosition)) setSelectionFromTop(at, dpi(24))
        }
    }

    private fun menu(position: Int) {
        val p = player ?: return
        val index = order.getOrNull(position) ?: return
        showPopupMenu(this, rawX, rawY, listOf(
            MenuEntry(context.getString(R.string.music_remove_from_queue)) { if (index < p.mediaItemCount) p.removeMediaItem(index) },
        ))
    }

    private inner class Row : LinearLayout(this@QueueView.context) {
        private val mark = ImageView(context)
        private val title = TextView(context).apply {
            textSize = 14f
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        private val artist = TextView(context).apply {
            textSize = 12f
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }

        init {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(10), 0, dpi(12), 0)
            addView(mark, LayoutParams(dpi(16), dpi(16)).apply { marginEnd = dpi(8) })
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                addView(title)
                addView(artist)
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            layoutParams = AbsListView.LayoutParams(LayoutParams.MATCH_PARENT, dpi(46))
        }

        fun bind(meta: MediaMetadata, playing: Boolean, dropHere: Boolean) {
            foreground = if (dropHere) roundedRect(0, 0f, Palette.ACCENT, dpi(2)) else null
            title.text = meta.title ?: meta.displayTitle ?: ""
            artist.text = meta.artist ?: context.getString(R.string.music_unknown_artist)
            background = if (playing) ColorDrawable(Palette.SELECTION) else null
            title.setTextColor(if (playing) Palette.SELECTION_TEXT else Palette.TEXT)
            artist.setTextColor(if (playing) Palette.SELECTION_TEXT else Palette.TEXT_DIM)
            mark.visibility = if (playing) VISIBLE else INVISIBLE
            if (playing) mark.setGlyph(R.drawable.player_play, if (Themes.current.bevelled) Palette.SELECTION_TEXT else Palette.ACCENT)
        }
    }

    companion object {
        /** The queue's positions in the order they play (shuffle followed). */
        fun playOrder(p: Player): IntArray {
            val timeline = p.currentTimeline
            if (timeline.isEmpty) return IntArray(0)
            val shuffle = p.shuffleModeEnabled
            val out = IntArray(timeline.windowCount)
            var i = timeline.getFirstWindowIndex(shuffle)
            var k = 0
            while (i != C.INDEX_UNSET && k < out.size) {
                out[k++] = i
                i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, shuffle)
            }
            return out.copyOf(k)
        }
    }
}

/** The right-hand panel: the big cover, the track, and "Up next" with "Clear queue". */
@UnstableApi
class NowPlayingPanel(context: Context, private val covers: CoverLoader) : LinearLayout(context) {

    private var player: Player? = null
    private val cover = ImageView(context)
    private val title = TextView(context).apply {
        textSize = 17f
        setTextColor(Palette.TEXT)
        setTypeface(typeface, Typeface.BOLD)
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }
    private val subtitle = TextView(context).apply {
        textSize = 13f
        setTextColor(Palette.TEXT_DIM)
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }
    val queue = QueueView(context)
    private val clear = context.pushButton(context.getString(R.string.music_clear_queue)) { player?.clearMediaItems() }

    private val events = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }

    init {
        orientation = VERTICAL
        background = if (Themes.current.bevelled) context.bevel(Bevel.SUNKEN, Palette.FIELD) else ColorDrawable(Palette.SIDEBAR_BG)
        setPadding(dpi(14), dpi(14), dpi(14), dpi(10))
        addView(TextView(context).apply {
            setText(R.string.music_now_playing)
            textSize = 12f
            setTextColor(Palette.TEXT_DIM)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dpi(8))
        })
        addView(cover, LayoutParams(dpi(240), dpi(240)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        addView(title, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dpi(10) })
        addView(subtitle)
        addView(TextView(context).apply {
            setText(R.string.music_up_next)
            textSize = 12f
            setTextColor(Palette.TEXT_DIM)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dpi(14), 0, dpi(4))
        })
        addView(queue, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(clear, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.END
            topMargin = dpi(6)
        })
        refresh()
    }

    /** The cover: as wide as the panel, but at most [COVER_SHARE] of its height, so "Up next" keeps room. */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val side = minOf(w - paddingLeft - paddingRight, (h * COVER_SHARE).toInt()).coerceAtLeast(dpi(64))
        if (cover.layoutParams.width == side) return
        cover.layoutParams = LayoutParams(side, side).apply { gravity = Gravity.CENTER_HORIZONTAL }
        post { refresh() }
    }

    fun bind(p: Player?) {
        if (p === player) return
        player?.removeListener(events)
        player = p
        p?.addListener(events)
        queue.bind(p)
        refresh()
    }

    private fun refresh() {
        val p = player
        val empty = p == null || p.mediaItemCount == 0
        val meta = p?.mediaMetadata ?: MediaMetadata.EMPTY
        title.text = if (empty) context.getString(R.string.widget_player_nothing) else meta.title ?: meta.displayTitle ?: ""
        subtitle.text = if (empty) "" else listOf(
            meta.artist?.toString() ?: context.getString(R.string.music_unknown_artist),
            meta.albumTitle?.toString() ?: context.getString(R.string.music_unknown_album),
        ).joinToString(" · ")
        val size = cover.layoutParams.width
        if (empty) {
            cover.tag = null
            cover.setPadding(size * 3 / 10, size * 3 / 10, size * 3 / 10, size * 3 / 10)
            cover.setGlyph(R.drawable.player_note, Palette.TEXT_DIM)
        } else {
            covers.bind(cover, MusicItems.albumId(meta), MusicItems.uri(meta), size)
        }
        clear.isEnabled = !empty
        clear.alpha = if (empty) 0.5f else 1f
    }

    private companion object {
        const val COVER_SHARE = 0.4f
    }
}
