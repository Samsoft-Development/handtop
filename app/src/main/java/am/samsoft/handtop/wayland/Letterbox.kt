package am.samsoft.handtop.wayland

/**
 * A fullscreen program's picture on a screen of another shape: as large as fits, centred, in
 * its own proportions, with black bars around it (a 4:3 game on a 16:9 screen).
 */
object Letterbox {

    /** Where content of [contentW] x [contentH] goes in a view of [viewW] x [viewH]; empty content fills it. */
    fun fit(viewW: Int, viewH: Int, contentW: Int, contentH: Int): Box {
        if (contentW <= 0 || contentH <= 0) return Box(0, 0, viewW, viewH)
        val wide = viewW.toLong() * contentH
        val tall = viewH.toLong() * contentW
        return when {
            wide > tall -> { // the view is wider: bars left and right
                val w = Math.round(tall.toDouble() / contentH).toInt()
                val left = (viewW - w) / 2
                Box(left, 0, left + w, viewH)
            }
            wide < tall -> { // the view is taller: bars above and below
                val h = Math.round(wide.toDouble() / contentW).toInt()
                val top = (viewH - h) / 2
                Box(0, top, viewW, top + h)
            }
            else -> Box(0, 0, viewW, viewH)
        }
    }

    /**
     * The point ([x], [y]) of the view in the content's own [surfaceW] x [surfaceH] space,
     * for content drawn into [fit]; null in the bars.
     */
    fun toContent(fit: Box, surfaceW: Int, surfaceH: Int, x: Float, y: Float): Pair<Double, Double>? {
        if (fit.isEmpty || x < fit.left || y < fit.top || x >= fit.right || y >= fit.bottom) return null
        return (x - fit.left).toDouble() * surfaceW / fit.width to (y - fit.top).toDouble() * surfaceH / fit.height
    }
}
