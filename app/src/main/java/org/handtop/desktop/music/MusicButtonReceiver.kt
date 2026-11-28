package org.handtop.desktop.music

import android.content.Context
import android.content.Intent
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver

/**
 * Media3's play-button receiver (headset, Bluetooth) that starts the music service only when there
 * is something to play: with no saved queue the service would have nothing to put in the
 * foreground, and Android ends an app that starts a foreground service and never shows it.
 */
@UnstableApi
class MusicButtonReceiver : MediaButtonReceiver() {
    override fun shouldStartForegroundService(context: Context, intent: Intent): Boolean =
        MusicService.instance != null || MusicPrefs.queue(context) != null
}
