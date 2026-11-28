package org.handtop.desktop.music

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.Cursor
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.MediaStore.Audio.Media

/** Reads the phone's music from Android's media catalog. */
object MediaStoreReader {

    private val AUDIO = Media.EXTERNAL_CONTENT_URI

    /** The permission that shows the phone's music. */
    fun permission(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun hasAccess(context: Context): Boolean =
        context.checkSelfPermission(permission()) == PackageManager.PERMISSION_GRANTED ||
            (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager())

    /** Every music track, or null when HandTop may not read them. Slow: call off the main thread. */
    fun load(context: Context): List<Track>? {
        val columns = ArrayList<String>()
        columns += listOf(Media._ID, Media.TITLE, Media.ARTIST, Media.ALBUM, Media.ALBUM_ID, Media.DURATION, Media.DATE_ADDED, Media.DISPLAY_NAME, Media.MIME_TYPE)
        if (Build.VERSION.SDK_INT >= 30) columns += listOf(Media.ALBUM_ARTIST, Media.CD_TRACK_NUMBER, Media.DISC_NUMBER) else columns += Media.TRACK
        if (Build.VERSION.SDK_INT >= 29) columns += listOf(Media.RELATIVE_PATH, Media.VOLUME_NAME) else columns += Media.DATA
        // A refused or failing catalog is no music now, never a crash (this runs on a worker).
        return try {
            context.contentResolver.query(AUDIO, columns.toTypedArray(), "${Media.IS_MUSIC} != 0", null, null)?.use { readRows(it) }
        } catch (e: RuntimeException) {
            null
        }
    }

    private fun readRows(c: Cursor): List<Track> {
        fun index(name: String) = c.getColumnIndex(name)
        val id = index(Media._ID)
        val title = index(Media.TITLE)
        val artist = index(Media.ARTIST)
        val album = index(Media.ALBUM)
        val albumId = index(Media.ALBUM_ID)
        val duration = index(Media.DURATION)
        val added = index(Media.DATE_ADDED)
        val name = index(Media.DISPLAY_NAME)
        val mime = index(Media.MIME_TYPE)
        val albumArtist = index(Media.ALBUM_ARTIST)
        val cdTrack = if (Build.VERSION.SDK_INT >= 30) index(Media.CD_TRACK_NUMBER) else -1
        val disc = if (Build.VERSION.SDK_INT >= 30) index(Media.DISC_NUMBER) else -1
        val legacyTrack = if (Build.VERSION.SDK_INT < 30) index(Media.TRACK) else -1
        val relative = if (Build.VERSION.SDK_INT >= 29) index(Media.RELATIVE_PATH) else -1
        val volume = if (Build.VERSION.SDK_INT >= 29) index(Media.VOLUME_NAME) else -1
        val data = if (Build.VERSION.SDK_INT < 29) index(Media.DATA) else -1

        fun text(i: Int) = if (i < 0 || c.isNull(i)) null else c.getString(i)

        val tracks = ArrayList<Track>(c.count)
        while (c.moveToNext()) {
            val trackId = c.getLong(id)
            val path = text(data)
            val fileName = text(name) ?: path?.substringAfterLast('/') ?: continue
            val (d, n) = Tags.discAndNumber(text(cdTrack), text(disc), if (legacyTrack < 0 || c.isNull(legacyTrack)) null else c.getInt(legacyTrack))
            tracks += Track(
                id = trackId,
                uri = ContentUris.withAppendedId(AUDIO, trackId).toString(),
                title = Tags.title(text(title), fileName),
                artist = Tags.clean(text(artist)),
                albumArtist = Tags.clean(text(albumArtist)),
                album = Tags.clean(text(album)),
                albumId = if (albumId < 0) 0 else c.getLong(albumId),
                disc = d,
                number = n,
                durationMs = if (duration < 0) 0 else c.getLong(duration),
                dateAdded = if (added < 0) 0 else c.getLong(added),
                fileName = fileName,
                folder = Tags.folder(text(relative), path, text(volume)),
                mime = text(mime),
            )
        }
        return tracks
    }

    /** Calls [onChange] (on the main thread) when music is added, changed or removed. */
    fun observe(context: Context, onChange: () -> Unit): ContentObserver {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = onChange()
        }
        context.contentResolver.registerContentObserver(AUDIO, true, observer)
        return observer
    }

    fun unobserve(context: Context, o: ContentObserver) = context.contentResolver.unregisterContentObserver(o)

    /** The URI of a track's album, for its cover. */
    fun albumUri(albumId: Long) = ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, albumId)
}
