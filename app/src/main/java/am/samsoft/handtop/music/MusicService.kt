package am.samsoft.handtop.music

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import am.samsoft.handtop.DesktopActivity
import java.io.File
import java.util.Random
import java.util.concurrent.Executors

/**
 * Plays the music: the one ExoPlayer and its media session. Lives while something uses it (the
 * Music window, playback, a paused queue for up to [MusicRules.IDLE_STOP_MS]); never started with
 * HandTop itself. The queue is saved and comes back paused on the next start.
 */
@OptIn(UnstableApi::class)
class MusicService : MediaSessionService() {

    companion object {
        /** The running service (one per process), for "Exit". */
        var instance: MusicService? = null
            private set

        private const val IDLE_CHECK_MS = 60_000L
    }

    private lateinit var player: ExoPlayer
    private lateinit var covers: CoverBitmapLoader
    private var session: MediaSession? = null
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "music-queue") }

    /** Playback has started since this service was created: only then a notification. */
    private var playedThisRun = false
    /** The saved queue was read back (or replaced): from now on the queue may be saved. */
    private var restored = false
    private var pausedSince = SystemClock.elapsedRealtime()
    private var errorsInARow = 0
    /** A controller has just replaced the queue: shuffle it from the track it starts with. */
    private var freshQueue = false

    override fun onCreate() {
        super.onCreate()
        instance = this
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.setShuffleOrder(MusicShuffleOrder(IntArray(0), Random()))
        player.addListener(events)
        covers = CoverBitmapLoader(this)
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, DesktopActivity::class.java)
                .setAction(MusicPlayback.ACTION_OPEN_MUSIC)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val s = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setBitmapLoader(CacheBitmapLoader(covers))
            .setCallback(callback)
            .build()
        session = s
        MusicPlayback.token = s.platformToken
        restore()
        main.postDelayed(idleCheck, IDLE_CHECK_MS)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        // A paused queue brought back by opening the window is no reason for a notification.
        if (playedThisRun || startInForegroundRequired) super.onUpdateNotification(session, startInForegroundRequired)
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        saveAll()
        MusicPlayback.token = null
        instance = null
        session?.run {
            player.release()
            release()
        }
        session = null
        covers.release()
        io.shutdown()
        super.onDestroy()
    }

    /** "Exit": pause, save, stop the service and its notification. */
    fun stopEverything() {
        player.pause()
        saveAll()
        pauseAllPlayersAndStopSelf()
    }

    // ---- the queue between runs ----

    private class Saved(val queue: SavedQueue, val items: List<MediaItem>)

    /** The saved queue without the files that are gone, as items. Worker thread. */
    private fun loadSaved(context: Context): Saved? {
        val saved = MusicPrefs.queue(context) ?: return null
        val tracks = MediaStoreReader.load(context)
        val library = tracks?.associateBy { it.uri }
        // Without the permission Android shows HandTop none of the music: nothing is checked.
        val known = MusicRules.knownUris(MediaStoreReader.hasAccess(context), tracks?.map { it.uri })
        val queue = saved.keep { uri ->
            when {
                uri.startsWith("file:") -> File(Uri.parse(uri).path.orEmpty()).exists()
                // Nothing to check against: keep it; the player skips what it cannot open.
                known == null -> true
                else -> uri in known
            }
        } ?: return null
        val items = queue.uris.map { uri ->
            library?.get(uri)?.let(MusicItems::of)
                ?: if (uri.startsWith("file:")) MusicItems.ofFile(File(Uri.parse(uri).path.orEmpty()))
                else MediaItem.Builder().setMediaId(uri).setUri(uri).build()
        }
        return Saved(queue, items)
    }

    private fun restore() {
        val app = applicationContext
        io.execute {
            val saved = loadSaved(app)
            main.post {
                if (session == null) return@post
                if (saved != null && player.mediaItemCount == 0) {
                    player.setMediaItems(saved.items, saved.queue.index, saved.queue.positionMs)
                    player.shuffleModeEnabled = saved.queue.shuffle
                    player.repeatMode = saved.queue.repeat
                    player.prepare()
                }
                restored = true
            }
        }
    }

    private fun currentQueue(): SavedQueue? {
        val count = player.mediaItemCount
        if (count == 0) return null
        return SavedQueue(
            (0 until count).map { player.getMediaItemAt(it).mediaId },
            player.currentMediaItemIndex.coerceIn(0, count - 1),
            player.currentPosition.coerceAtLeast(0),
            player.shuffleModeEnabled,
            player.repeatMode,
        )
    }

    /** Saves the whole queue (when it or its modes changed). */
    private fun saveAll() {
        if (!restored) return
        val queue = currentQueue()
        val app = applicationContext
        io.execute { MusicPrefs.saveQueue(app, queue) }
    }

    /** Saves only where in the queue playback is (cheap; often). */
    private fun savePosition() {
        if (!restored || player.mediaItemCount == 0) return
        val id = player.currentMediaItem?.mediaId ?: return
        val index = player.currentMediaItemIndex
        val position = player.currentPosition.coerceAtLeast(0)
        val app = applicationContext
        io.execute { MusicPrefs.savePosition(app, id, index, position) }
    }

    private val saveTick = object : Runnable {
        override fun run() {
            savePosition()
            if (player.isPlaying) main.postDelayed(this, MusicRules.SAVE_EVERY_MS)
        }
    }

    private val idleCheck = object : Runnable {
        override fun run() {
            val state = player.playbackState
            val playing = player.playWhenReady && (state == Player.STATE_READY || state == Player.STATE_BUFFERING)
            if (MusicRules.shouldStopIdle(playing, MusicPlayback.windowOpen, SystemClock.elapsedRealtime() - pausedSince)) {
                stopEverything()
                return
            }
            main.postDelayed(this, IDLE_CHECK_MS)
        }
    }

    private val events = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            main.removeCallbacks(saveTick)
            if (isPlaying) {
                playedThisRun = true
                errorsInARow = 0
                main.postDelayed(saveTick, MusicRules.SAVE_EVERY_MS)
            } else {
                pausedSince = SystemClock.elapsedRealtime()
                savePosition()
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady) playedThisRun = true
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
            restored = true
            if (freshQueue) {
                freshQueue = false
                if (player.shuffleModeEnabled) reshuffle()
            }
            saveAll()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = savePosition()

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) = savePosition()

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (shuffleModeEnabled) reshuffle()
            saveAll()
        }

        override fun onRepeatModeChanged(repeatMode: Int) = saveAll()

        override fun onPlayerError(error: PlaybackException) {
            // A file that is gone or unreadable: go on with the next one, as long as some can play.
            errorsInARow++
            if (errorsInARow < player.mediaItemCount && player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
            } else {
                errorsInARow = 0
                player.pause()
            }
        }
    }

    /** A new shuffled order that starts with the current track, so none is skipped. */
    private fun reshuffle() {
        val count = player.mediaItemCount
        if (count > 1) player.setShuffleOrder(MusicShuffleOrder.shuffled(count, player.currentMediaItemIndex))
    }

    // ---- what controllers may do ----

    private val callback = object : MediaSession.Callback {
        /**
         * Android's own session (notification, lock screen, Bluetooth, the widget) gets everything but
         * the queue: copying thousands of tracks into it on every change stalled the main thread, and
         * none of them shows the queue.
         */
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            if (!session.isMediaNotificationController(controller)) return super.onConnect(session, controller)
            val commands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon().remove(Player.COMMAND_GET_TIMELINE).build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller).setAvailablePlayerCommands(commands).build()
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            if (!MusicRules.acceptsItems(controller.packageName, packageName)) {
                return Futures.immediateFailedFuture(UnsupportedOperationException("Only HandTop adds music"))
            }
            // The URI travels with the item only inside HandTop's process; otherwise it is the media id.
            return Futures.immediateFuture(
                mediaItems.map { if (it.localConfiguration != null) it else it.buildUpon().setUri(it.mediaId).build() }.toMutableList(),
            )
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            freshQueue = true
            return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val result = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            val app = applicationContext
            io.execute {
                val saved = loadSaved(app)
                if (saved == null) {
                    result.setException(UnsupportedOperationException("Nothing to resume"))
                    return@execute
                }
                main.post {
                    freshQueue = true
                    player.shuffleModeEnabled = saved.queue.shuffle
                    player.repeatMode = saved.queue.repeat
                    result.set(MediaSession.MediaItemsWithStartPosition(saved.items, saved.queue.index, saved.queue.positionMs))
                }
            }
            return result
        }
    }
}
