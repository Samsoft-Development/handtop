package org.handtop.desktop.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size

/** Album covers. Blocking: call on a worker thread only. */
object Covers {

    /**
     * The cover of [albumId] (MediaStore's album art), else the picture inside the file at [uri],
     * about [sizePx] on its short side. Null when there is none.
     */
    fun load(context: Context, albumId: Long?, uri: Uri?, sizePx: Int): Bitmap? {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= 29) {
            val size = Size(sizePx, sizePx)
            if (albumId != null && albumId > 0) quietly { resolver.loadThumbnail(MediaStoreReader.albumUri(albumId), size, null) }?.let { return it }
            if (uri?.scheme == "content") quietly { resolver.loadThumbnail(uri, size, null) }?.let { return it }
        } else if (albumId != null && albumId > 0) {
            albumArtPath(context, albumId)?.let { path -> quietly { decodeFile(path, sizePx) } }?.let { return it }
        }
        return uri?.let { quietly { embedded(context, it, sizePx) } }
    }

    @Suppress("DEPRECATION")
    private fun albumArtPath(context: Context, albumId: Long): String? = quietly {
        context.contentResolver.query(
            MediaStoreReader.albumUri(albumId), arrayOf(MediaStore.Audio.Albums.ALBUM_ART), null, null, null,
        )?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null }
    }

    private fun embedded(context: Context, uri: Uri, sizePx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        try {
            if (uri.scheme == "file") retriever.setDataSource(uri.path) else retriever.setDataSource(context, uri)
            val bytes = retriever.embeddedPicture ?: return null
            return decode(sizePx, { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) })
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                // Nothing to free.
            }
        }
    }

    private fun decodeFile(path: String, sizePx: Int): Bitmap? = decode(sizePx, { BitmapFactory.decodeFile(path, it) })

    /** Decodes with [read], sampled down so the short side stays at least [sizePx]. */
    private fun decode(sizePx: Int, read: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        read(bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= sizePx) sample *= 2
        return read(BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** A cover that cannot be read is no cover. */
    private inline fun <T> quietly(block: () -> T?): T? = try {
        block()
    } catch (e: Exception) {
        null
    }
}
