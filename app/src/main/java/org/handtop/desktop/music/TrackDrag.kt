package org.handtop.desktop.music

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.view.View
import org.handtop.desktop.R
import org.handtop.desktop.ui.Palette
import org.handtop.desktop.ui.Themes
import org.handtop.desktop.ui.dp
import org.handtop.desktop.ui.dpi

/**
 * What is dragged in the Music window (a drag's local state): [tracks]; from the queue, the
 * position [fromQueue]; from a playlist, its id and the entries' positions [fromPlaylist].
 */
class TrackDrag(val tracks: List<Track>, val fromQueue: Int? = null, val fromPlaylist: Pair<String, List<Int>>? = null)

/** What follows the pointer: a note and the track's title (or how many), above the finger. */
class TrackDragShadow(private val context: Context, private val label: String) : View.DragShadowBuilder() {
    private val pad = context.dpi(10)
    private val iconSize = context.dpi(22)
    private val lift = context.dpi(20)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = context.dp(14f)
        color = Palette.TEXT
    }
    private val panel = Themes.current.panel(context, 8f)
    private val note = context.getDrawable(R.drawable.player_note)?.mutate()?.apply { setTint(Palette.ACCENT) }
    private val chipWidth = pad * 3 + iconSize + text.measureText(label).toInt().coerceAtMost(context.dpi(240))
    private val chipHeight = iconSize + pad * 2

    override fun onProvideShadowMetrics(size: Point, touch: Point) {
        size.set(chipWidth, chipHeight + lift)
        touch.set(pad + iconSize / 2, chipHeight + lift - 1)
    }

    override fun onDrawShadow(canvas: Canvas) {
        panel.setBounds(0, 0, chipWidth, chipHeight)
        panel.draw(canvas)
        note?.setBounds(pad, pad, pad + iconSize, pad + iconSize)
        note?.draw(canvas)
        val baseline = chipHeight / 2f - (text.descent() + text.ascent()) / 2
        canvas.save()
        canvas.clipRect(0, 0, chipWidth - pad, chipHeight)
        canvas.drawText(label, (pad * 2 + iconSize).toFloat(), baseline, text)
        canvas.restore()
    }
}
