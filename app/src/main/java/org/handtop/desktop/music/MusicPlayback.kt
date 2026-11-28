package org.handtop.desktop.music

import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * The music player as the rest of HandTop sees it: one shared Media3 controller of [MusicService]
 * (kept while the Music window is open), and the session's platform token for the player widget.
 * Main thread only, except [token] listeners, which are called where the token changes (main).
 */
object MusicPlayback {

    /** Opens the Music window (the notification and the lock screen send it to DesktopActivity). */
    const val ACTION_OPEN_MUSIC = "org.handtop.desktop.action.OPEN_MUSIC"

    private val tokenListeners = CopyOnWriteArrayList<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "music-files") }

    /** The running session's platform token, null while the service is not running. */
    var token: android.media.session.MediaSession.Token? = null
        internal set(value) {
            if (field == value) return
            field = value
            tokenListeners.forEach { it() }
        }

    fun addListener(l: () -> Unit) {
        tokenListeners += l
    }

    fun removeListener(l: () -> Unit) {
        tokenListeners -= l
    }

    /** True while a Music window is open: the shared controller stays connected for it. */
    var windowOpen = false
        set(value) {
            field = value
            if (!value) releaseIfIdle()
        }

    private val connectionListeners = CopyOnWriteArrayList<(MediaController?) -> Unit>()

    /** [l] hears the shared controller connect (the controller) and drop (null). */
    fun addConnectionListener(l: (MediaController?) -> Unit) {
        connectionListeners += l
    }

    fun removeConnectionListener(l: (MediaController?) -> Unit) {
        connectionListeners -= l
    }

    /** The shared controller while it is connected. */
    val current: MediaController? get() = controller?.takeIf { it.isConnected }

    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val pending = ArrayList<(MediaController) -> Unit>()

    /**
     * Runs [action] with the connected controller, starting the service and connecting first if
     * needed. With no Music window, the controller is let go right after.
     */
    fun withController(context: Context, action: (MediaController) -> Unit) {
        controller?.let { c ->
            if (c.isConnected) {
                action(c)
                releaseIfIdle()
                return
            }
            releaseShared()
        }
        pending += action
        if (future != null) return
        val app = context.applicationContext
        val f = MediaController.Builder(app, SessionToken(app, ComponentName(app, MusicService::class.java)))
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    if (this@MusicPlayback.controller === controller) {
                        this@MusicPlayback.controller = null
                        future = null
                        connectionListeners.forEach { it(null) }
                    }
                }
            })
            .buildAsync()
        future = f
        f.addListener({
            if (future !== f) return@addListener
            val connected = try {
                f.get()
            } catch (e: Exception) {
                null
            }
            if (connected == null) {
                future = null
                pending.clear()
                return@addListener
            }
            controller = connected
            connectionListeners.forEach { it(connected) }
            val actions = pending.toList()
            pending.clear()
            actions.forEach { it(connected) }
            releaseIfIdle()
        }, ContextCompat.getMainExecutor(app))
    }

    /** Lets the shared controller go (the service then lives on only while it has work). */
    fun releaseShared() {
        pending.clear()
        future?.let { MediaController.releaseFuture(it) }
        future = null
        if (controller != null) {
            controller = null
            connectionListeners.forEach { it(null) }
        }
    }

    private fun releaseIfIdle() {
        if (!windowOpen && pending.isEmpty() && future?.isDone != false) releaseShared()
    }

    /** Replaces the queue with [items] and plays from [startIndex]; [shuffle] sets the mode (null keeps it). */
    fun play(context: Context, items: List<MediaItem>, startIndex: Int, shuffle: Boolean? = null) {
        if (items.isEmpty()) return
        withController(context) { c ->
            if (shuffle != null) c.shuffleModeEnabled = shuffle
            c.setMediaItems(items, startIndex.coerceIn(0, items.size - 1), 0)
            c.prepare()
            c.play()
        }
    }

    /** Plays files opened from Files (their tags are read on a worker thread first). */
    fun playFiles(context: Context, files: List<File>) {
        if (files.isEmpty()) return
        val app = context.applicationContext
        io.execute {
            val items = files.map(MusicItems::ofFile)
            main.post { play(app, items, 0) }
        }
    }

    /** "Exit": stops the music and the service. */
    fun stop(context: Context) {
        MusicService.instance?.stopEverything()
        releaseShared()
    }
}
