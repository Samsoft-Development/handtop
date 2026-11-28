package org.handtop.desktop.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.io.IOException
import java.util.concurrent.Executors

/**
 * Covers for the media session (notification, lock screen, the player widget): MediaStore's album
 * art, else the picture in the file. One background thread; [release] when the service ends.
 */
@UnstableApi
class CoverBitmapLoader(context: Context) : BitmapLoader {

    private val app = context.applicationContext
    private val executor = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor { r -> Thread(r, "music-covers") })

    override fun supportsMimeType(mimeType: String): Boolean = Util.isBitmapFactorySupportedMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = executor.submit<Bitmap> { decode(data) }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> =
        executor.submit<Bitmap> { Covers.load(app, null, uri, SIZE_PX) ?: throw IOException("No cover") }

    override fun loadBitmapFromMetadata(metadata: MediaMetadata): ListenableFuture<Bitmap>? {
        val albumId = MusicItems.albumId(metadata)
        val uri = MusicItems.uri(metadata)
        val data = metadata.artworkData
        if (albumId == null && uri == null) return data?.let { decodeBitmap(it) }
        return executor.submit<Bitmap> {
            Covers.load(app, albumId, uri, SIZE_PX) ?: data?.let { decode(it) } ?: throw IOException("No cover")
        }
    }

    fun release() = executor.shutdownNow()

    private fun decode(data: ByteArray): Bitmap =
        BitmapFactory.decodeByteArray(data, 0, data.size) ?: throw IOException("Not a picture")

    private companion object {
        /** Big enough for the lock screen and the notification. */
        const val SIZE_PX = 512
    }
}
