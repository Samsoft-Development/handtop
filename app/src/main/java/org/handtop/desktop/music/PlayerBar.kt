package org.handtop.desktop.music

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import org.handtop.desktop.R
import org.handtop.desktop.ui.Bevel
import org.handtop.desktop.ui.Palette
import org.handtop.desktop.ui.Themes
import org.handtop.desktop.ui.bevel
import org.handtop.desktop.ui.dp
import org.handtop.desktop.ui.dpi
import org.handtop.desktop.ui.roundedRect
import org.handtop.desktop.ui.selectableBackground
import org.handtop.desktop.ui.setGlyph
import org.handtop.desktop.widgets.media.MediaTime

/**
 * The Music window's bottom bar: shuffle, previous, play/pause, next, repeat, the seek bar with
 * times, and the music volume. Without the "Now playing" panel it also names the track and has a
 * queue button ([onQueue]).
 */
@UnstableApi
class PlayerBar(context: Context, private val covers: CoverLoader, private val onQueue: (View) -> Unit) : LinearLayout(context) {

    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private var player: Player? = null
    private var dragging = false
    private var mode = MusicLayout.Mode.FULL

    private val infoCover = ImageView(context)
    private val infoTitle = text(14f, Palette.TEXT, bold = true)
    private val infoArtist = text(12f, Palette.TEXT_DIM)
    private val queueButton = glyphButton(R.drawable.player_queue, R.string.music_queue) { onQueue(it) }
    private val info = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dpi(12), dpi(6), dpi(6), 0)
        addView(infoCover, LayoutParams(dpi(40), dpi(40)).apply { marginEnd = dpi(10) })
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            addView(infoTitle)
            addView(infoArtist)
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(queueButton)
    }

    private val shuffle = glyphButton(R.drawable.player_shuffle, R.string.player_shuffle) { player?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    private val previous = glyphButton(R.drawable.player_prev, R.string.player_previous) { player?.let { skip(it, forward = false) } }
    private val playGlyph = ImageView(context).apply { setColorFilter(0xFFFFFFFF.toInt()) }
    private val playPause = FrameLayout(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Palette.ACCENT)
        }
        foreground = context.selectableBackground(borderless = true)
        contentDescription = context.getString(R.string.player_play_pause)
        tooltipText = contentDescription
        addView(playGlyph, FrameLayout.LayoutParams(dpi(24), dpi(24), Gravity.CENTER))
        setOnClickListener { player?.let { Util.handlePlayPauseButtonAction(it) } }
    }
    private val next = glyphButton(R.drawable.player_next, R.string.player_next) { player?.let { skip(it, forward = true) } }
    private val repeat = glyphButton(R.drawable.player_repeat, R.string.player_repeat) {
        player?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }
    private val elapsed = text(12f, Palette.TEXT_DIM).apply { gravity = Gravity.END }
    private val length = text(12f, Palette.TEXT_DIM)
    private val seek = SeekBar(context).apply { tint(this) }
    private val volumeIcon = glyphButton(R.drawable.player_volume, R.string.player_volume) {
        audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, 0)
        refreshVolume()
    }
    private val volume = SeekBar(context).apply { tint(this) }
    private val volumeGroup = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(volumeIcon)
        addView(volume, LayoutParams(dpi(110), LayoutParams.WRAP_CONTENT))
    }

    private val tick = object : Runnable {
        override fun run() {
            refreshTime()
            if (player?.isPlaying == true && isShown) main.postDelayed(this, TICK_MS)
        }
    }

    private val events = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }

    private val volumeChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refreshVolume()
    }

    init {
        orientation = VERTICAL
        background = if (Themes.current.bevelled) context.bevel(Bevel.RAISED, Palette.BAR_BG) else ColorDrawable(Palette.BAR_BG)
        addView(info, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(8), dpi(4), dpi(12), dpi(4))
            addView(shuffle)
            addView(previous)
            addView(playPause, LayoutParams(dpi(44), dpi(44)).apply { setMargins(dpi(4), 0, dpi(4), 0) })
            addView(next)
            addView(repeat)
            addView(elapsed, LayoutParams(dpi(48), LayoutParams.WRAP_CONTENT).apply { marginStart = dpi(10) })
            addView(seek, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(length, LayoutParams(dpi(48), LayoutParams.WRAP_CONTENT))
            addView(volumeGroup, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = dpi(8) })
        }, LayoutParams(LayoutParams.MATCH_PARENT, dpi(56)))

        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) elapsed.text = MediaTime.format(progress.toLong())
            }

            override fun onStartTrackingTouch(bar: SeekBar) {
                dragging = true
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                dragging = false
                player?.seekTo(bar.progress.toLong())
            }
        })
        volume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) audio?.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0)
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
        setMode(MusicLayout.Mode.FULL)
        refresh()
    }

    /** Follows [p] (null: nothing to control). */
    fun bind(p: Player?) {
        if (p === player) return
        player?.removeListener(events)
        player = p
        p?.addListener(events)
        refresh()
    }

    fun setMode(m: MusicLayout.Mode) {
        mode = m
        info.visibility = if (m == MusicLayout.Mode.FULL) GONE else VISIBLE
        volumeGroup.visibility = if (m == MusicLayout.Mode.NARROW) GONE else VISIBLE
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ContextCompat.registerReceiver(context, volumeChanged, IntentFilter(VOLUME_CHANGED_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
        refresh()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        context.unregisterReceiver(volumeChanged)
        main.removeCallbacks(tick)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) refresh()
    }

    private fun refresh() {
        val p = player
        val empty = p == null || p.mediaItemCount == 0
        for (v in listOf(shuffle, previous, playPause, next, repeat, seek)) {
            v.isEnabled = !empty
            v.alpha = if (empty) 0.4f else 1f
        }
        playGlyph.setImageResource(if (p == null || Util.shouldShowPlayButton(p)) R.drawable.player_play else R.drawable.player_pause)
        toggle(shuffle, R.drawable.player_shuffle, p?.shuffleModeEnabled == true)
        toggle(
            repeat,
            if (p?.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.player_repeat_one else R.drawable.player_repeat,
            p != null && p.repeatMode != Player.REPEAT_MODE_OFF,
        )
        val meta = p?.mediaMetadata ?: MediaMetadata.EMPTY
        infoTitle.text = if (empty) context.getString(R.string.widget_player_nothing) else meta.title ?: meta.displayTitle ?: ""
        infoArtist.text = if (empty) "" else listOfNotNull(meta.artist, meta.albumTitle).joinToString(" · ")
        if (empty) {
            infoCover.tag = null
            infoCover.setPadding(dpi(8), dpi(8), dpi(8), dpi(8))
            infoCover.setGlyph(R.drawable.player_note, Palette.TEXT_DIM)
        } else {
            covers.bind(infoCover, MusicItems.albumId(meta), MusicItems.uri(meta), dpi(40))
        }
        refreshTime()
        refreshVolume()
        main.removeCallbacks(tick)
        if (p?.isPlaying == true && isShown) main.postDelayed(tick, TICK_MS)
    }

    /** Next or previous; after the player stopped on an error, it starts again. */
    private fun skip(p: Player, forward: Boolean) {
        if (forward) p.seekToNext() else p.seekToPrevious()
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
    }

    /** Shuffle or repeat: when on, a glyph on a selection chip (a colour change alone is lost in Classic). */
    private fun toggle(button: ImageButton, @DrawableRes icon: Int, on: Boolean) {
        val bevelled = Themes.current.bevelled
        button.setGlyph(icon, if (!on) Palette.TEXT_SOFT else if (bevelled) Palette.SELECTION_TEXT else Palette.ACCENT)
        button.background = when {
            on && bevelled -> ColorDrawable(Palette.SELECTION)
            on -> roundedRect(Palette.SELECTION, dp(8f))
            bevelled -> Themes.current.toolButton(context)
            else -> context.selectableBackground(borderless = true)
        }
    }

    private fun refreshTime() {
        val p = player
        if (p == null || p.mediaItemCount == 0) {
            elapsed.text = ""
            length.text = ""
            seek.max = 1
            seek.progress = 0
            return
        }
        val duration = p.duration.takeIf { it != C.TIME_UNSET } ?: p.mediaMetadata.durationMs ?: 0L
        length.text = if (duration > 0) MediaTime.format(duration) else ""
        if (dragging) return
        val position = p.currentPosition.coerceIn(0, duration.coerceAtLeast(0))
        seek.max = duration.coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
        seek.progress = position.toInt()
        elapsed.text = MediaTime.format(position)
    }

    private fun refreshVolume() {
        val a = audio ?: return
        volume.max = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        volume.progress = a.getStreamVolume(AudioManager.STREAM_MUSIC)
        val muted = a.isStreamMute(AudioManager.STREAM_MUSIC) || volume.progress == 0
        volumeIcon.alpha = if (muted) 0.45f else 1f
    }

    private fun tint(bar: SeekBar) {
        bar.progressTintList = ColorStateList.valueOf(Palette.ACCENT)
        bar.thumbTintList = ColorStateList.valueOf(Palette.ACCENT)
        bar.progressBackgroundTintList = ColorStateList.valueOf(Palette.TEXT_DIM)
    }

    private fun text(size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        textSize = size
        setTextColor(color)
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun glyphButton(@DrawableRes icon: Int, @StringRes label: Int, onClick: (View) -> Unit) = ImageButton(context).apply {
        setGlyph(icon, Palette.TEXT_SOFT)
        contentDescription = context.getString(label)
        tooltipText = contentDescription
        background = if (Themes.current.bevelled) Themes.current.toolButton(context) else context.selectableBackground(borderless = true)
        isFocusable = false
        setOnClickListener { onClick(it) }
        layoutParams = LayoutParams(dpi(40), dpi(40))
    }

    private companion object {
        const val TICK_MS = 1000L
        const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
    }
}
