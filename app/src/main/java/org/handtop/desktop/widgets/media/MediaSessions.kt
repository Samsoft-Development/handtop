package org.handtop.desktop.widgets.media

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import org.handtop.desktop.music.MusicPlayback
import org.handtop.desktop.service.NotificationsService

/**
 * What plays through Android's media sessions, watched while the player widget is shown. Apps'
 * sessions are visible to HandTop through its notification listener (the access the
 * notification center uses); HandTop's own music player is seen through its session's token,
 * with or without that access. Nothing is watched between [start] and [stop].
 */
class MediaSessions(context: Context) {

    private val app = context.applicationContext
    private val manager = app.getSystemService(MediaSessionManager::class.java)
    private val component = ComponentName(app, NotificationsService::class.java)
    private val main = Handler(Looper.getMainLooper())

    /** The sessions now, in Android's order (recent first). */
    var controllers: List<MediaController> = emptyList()
        private set

    private var onChange: ((String?) -> Unit)? = null
    private val callbacks = HashMap<MediaController, MediaController.Callback>()
    private val playing = HashMap<MediaController, Boolean>()

    /** Android's sessions (with notification access) and HandTop's own player's, if it runs. */
    private var system: List<MediaController> = emptyList()
    private var own: MediaController? = null

    private val listListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        system = list.orEmpty()
        rebuild()
    }

    /** HandTop's player started or stopped. */
    private val tokenListener: () -> Unit = {
        main.post {
            if (onChange != null) {
                watchOwn()
                rebuild()
            }
        }
    }

    /**
     * Starts watching; [onChange] hears of every change, with the app that just started playing
     * (or null). False when Android's sessions are out of reach (no notification access): then
     * only HandTop's own player is watched.
     */
    fun start(onChange: (startedPlaying: String?) -> Unit): Boolean {
        stop()
        this.onChange = onChange
        MusicPlayback.addListener(tokenListener)
        watchOwn()
        val granted = try {
            val list = manager?.getActiveSessions(component)
            if (list == null) {
                false
            } else {
                manager.addOnActiveSessionsChangedListener(listListener, component, main)
                system = list
                true
            }
        } catch (_: SecurityException) {
            false
        }
        rebuild()
        return granted
    }

    fun stop() {
        runCatching { manager?.removeOnActiveSessionsChangedListener(listListener) }
        MusicPlayback.removeListener(tokenListener)
        unwatchAll()
        system = emptyList()
        own = null
        controllers = emptyList()
        onChange = null
    }

    private fun watchOwn() {
        own = MusicPlayback.token?.let { runCatching { MediaController(app, it) }.getOrNull() }
    }

    /** Android's sessions, then HandTop's own unless Android listed it already. */
    private fun rebuild() {
        val list = system.toMutableList()
        own?.let { o -> if (list.none { idOf(it) == idOf(o) }) list += o }
        watch(list)
    }

    /** The sessions for choosing ([MediaPick.choose]). */
    fun infos(): List<SessionInfo> = controllers.map { SessionInfo(idOf(it), it.packageName, isPlaying(it)) }

    private fun watch(list: List<MediaController>) {
        // One callback per session: the old ones go first.
        unwatchAll()
        controllers = list
        for (c in list) {
            playing[c] = isPlaying(c)
            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    val was = playing[c] == true
                    val now = isPlaying(c)
                    playing[c] = now
                    onChange?.invoke(if (!was && now) c.packageName else null)
                }

                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    onChange?.invoke(null)
                }

                override fun onSessionDestroyed() {
                    onChange?.invoke(null)
                }
            }
            runCatching { c.registerCallback(callback, main) }.onSuccess { callbacks[c] = callback }
        }
        onChange?.invoke(null)
    }

    private fun unwatchAll() {
        for ((c, callback) in callbacks) runCatching { c.unregisterCallback(callback) }
        callbacks.clear()
        playing.clear()
    }

    companion object {
        /** A session's identity: its token, the same for every controller of that session. */
        fun idOf(c: MediaController): String = runCatching { c.sessionToken.hashCode().toString() }.getOrDefault(c.packageName)

        fun isPlaying(c: MediaController): Boolean = runCatching {
            val state = c.playbackState?.state
            state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
        }.getOrDefault(false)
    }
}
