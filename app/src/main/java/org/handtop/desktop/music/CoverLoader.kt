package org.handtop.desktop.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Outline
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import org.handtop.desktop.R
import org.handtop.desktop.ui.Palette
import org.handtop.desktop.ui.Themes
import org.handtop.desktop.ui.dp
import org.handtop.desktop.ui.roundedRect
import org.handtop.desktop.ui.setGlyph
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Album covers for the Music window: decoded on two worker threads at the size shown, kept in a
 * memory cache. A recycled row never shows another album's cover: each view remembers the cover
 * it wants (its tag), and a late result for something else is dropped.
 */
class CoverLoader(context: Context) {

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    /** Covers known to be missing: the note stays, no new attempt. */
    private val missing = HashSet<String>()
    /** How many views want each cover now; a request nobody wants any more is skipped. */
    private val wanted = HashMap<String, Int>()
    private val wantedNow: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val loading = HashSet<String>()
    private val waiting = HashMap<String, MutableList<ImageView>>()
    private var closed = false

    /** Shows the cover of [albumId] (else the picture in [uri]) in [view], [sizePx] across. */
    fun bind(view: ImageView, albumId: Long?, uri: Uri?, sizePx: Int) {
        val key = "${albumId ?: uri}@$sizePx"
        val old = view.tag as? String
        if (old != key) {
            if (old != null) unwant(old)
            want(key)
            view.tag = key
        }
        rounded(view)
        val bitmap = cache.get(key)
        if (bitmap != null) {
            show(view, bitmap)
            return
        }
        placeholder(view, sizePx)
        if (key in missing || closed) return
        waiting.getOrPut(key) { ArrayList() }.let { if (view !in it) it += view }
        if (!loading.add(key)) return
        workers.execute {
            val result = if (key in wantedNow) {
                try {
                    Covers.load(app, albumId, uri, sizePx)
                } catch (e: Exception) {
                    null
                }
            } else {
                null
            }
            val skipped = result == null && key !in wantedNow
            main.post { delivered(key, result, skipped) }
        }
    }

    /** Drops everything (the window closed). */
    fun clear() {
        closed = true
        cache.evictAll()
        missing.clear()
        waiting.clear()
        wanted.clear()
        wantedNow.clear()
        loading.clear()
    }

    private fun delivered(key: String, bitmap: Bitmap?, skipped: Boolean) {
        loading -= key
        val views = waiting.remove(key).orEmpty()
        if (closed) return
        if (bitmap == null) {
            if (!skipped) missing += key
            return
        }
        cache.put(key, bitmap)
        for (view in views) if (view.tag == key) show(view, bitmap)
    }

    private fun show(view: ImageView, bitmap: Bitmap) {
        view.clearColorFilter()
        view.setPadding(0, 0, 0, 0)
        view.scaleType = ImageView.ScaleType.CENTER_CROP
        view.setImageBitmap(bitmap)
    }

    private fun want(key: String) {
        wanted[key] = (wanted[key] ?: 0) + 1
        wantedNow += key
    }

    private fun unwant(key: String) {
        val n = (wanted[key] ?: 1) - 1
        if (n > 0) {
            wanted[key] = n
        } else {
            wanted -= key
            wantedNow -= key
        }
    }

    private fun rounded(view: ImageView) {
        if (view.clipToOutline) return
        val radius = if (Themes.current.bevelled) 0f else view.dp(6f)
        view.background = roundedRect(Palette.CHIP, radius)
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) = outline.setRoundRect(0, 0, v.width, v.height, radius)
        }
        view.clipToOutline = true
    }

    /** No cover: the note on the theme's tile. */
    private fun placeholder(view: ImageView, sizePx: Int) {
        val pad = sizePx * 3 / 10
        view.setPadding(pad, pad, pad, pad)
        view.scaleType = ImageView.ScaleType.FIT_CENTER
        view.setGlyph(R.drawable.player_note, Palette.TEXT_DIM)
    }

    private companion object {
        val workers = Executors.newFixedThreadPool(2) { r -> Thread(r, "music-cover").apply { isDaemon = true } }
    }
}
