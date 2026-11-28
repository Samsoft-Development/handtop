package org.handtop.desktop.music

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.io.File

/** Media3 items for library tracks and plain files. */
object MusicItems {

    private const val ALBUM_ID = "album_id"
    private const val URI = "uri"

    fun of(t: Track): MediaItem = MediaItem.Builder()
        .setMediaId(t.uri)
        .setUri(t.uri)
        .setMimeType(t.mime)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(t.title)
                .setArtist(t.artist)
                .setAlbumTitle(t.album)
                .setAlbumArtist(t.albumArtist)
                .setTrackNumber(t.number.takeIf { it > 0 })
                .setDiscNumber(t.disc.takeIf { it > 0 })
                .setDurationMs(t.durationMs.takeIf { it > 0 })
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setExtras(Bundle().apply { putLong(ALBUM_ID, t.albumId); putString(URI, t.uri) })
                .build(),
        )
        .build()

    /**
     * An item for a file opened from Files. Reads the file's tags (call off the main thread):
     * the item's own metadata wins over what ExoPlayer finds in the file, so it must be right.
     */
    fun ofFile(file: File): MediaItem {
        val uri = Uri.fromFile(file).toString()
        val meta = MediaMetadata.Builder()
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setExtras(Bundle().apply { putString(URI, uri) })
        var title: String? = null
        var mime: String? = null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            fun tag(key: Int) = Tags.clean(retriever.extractMetadata(key))
            title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE)
            mime = tag(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
            meta.setArtist(tag(MediaMetadataRetriever.METADATA_KEY_ARTIST))
                .setAlbumTitle(tag(MediaMetadataRetriever.METADATA_KEY_ALBUM))
                .setAlbumArtist(tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))
            val (disc, number) = Tags.discAndNumber(
                tag(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER),
                tag(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER),
                null,
            )
            meta.setTrackNumber(number.takeIf { it > 0 }).setDiscNumber(disc.takeIf { it > 0 })
            tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { meta.setDurationMs(it) }
        } catch (e: RuntimeException) {
            // Not readable here: ExoPlayer still tries, the title is the file name.
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                // Nothing to free.
            }
        }
        meta.setTitle(Tags.title(title, file.name))
        return MediaItem.Builder().setMediaId(uri).setUri(uri).setMimeType(mime).setMediaMetadata(meta.build()).build()
    }

    /** The album of a library item (MediaStore's album id), null for a plain file. */
    fun albumId(m: MediaMetadata): Long? = m.extras?.takeIf { it.containsKey(ALBUM_ID) }?.getLong(ALBUM_ID)

    /** The item's file or content URI, for covers. */
    fun uri(m: MediaMetadata): Uri? = m.extras?.getString(URI)?.let(Uri::parse)
}
