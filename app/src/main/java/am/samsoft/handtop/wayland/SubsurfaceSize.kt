package am.samsoft.handtop.wayland

/**
 * The size a sub-surface is drawn at. Wine draws a game's 3D picture into a sub-surface over
 * its window. When it scales a game's display mode to the screen (Quake III's 640x480 on
 * 1920x986), its rounding can leave that sub-surface a pixel narrower or shorter than the
 * window, and the window's own buffer, white, shows through as a thin line. A sub-surface at
 * its parent's corner that falls short of the parent by a pixel is drawn at the parent's size.
 */
object SubsurfaceSize {

    /** Width and height to draw a [w] x [h] sub-surface at ([x], [y]) in a [parentW] x [parentH] parent. */
    fun drawn(x: Int, y: Int, w: Int, h: Int, parentW: Int, parentH: Int): Pair<Int, Int> {
        if (x != 0 || y != 0 || w <= 0 || h <= 0) return w to h
        return snap(w, parentW) to snap(h, parentH)
    }

    private fun snap(size: Int, parent: Int) = if (parent - size == 1) parent else size
}
