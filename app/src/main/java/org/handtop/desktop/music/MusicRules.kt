package org.handtop.desktop.music

/** The playback service's decisions that need no Android, so JVM tests pin them. */
object MusicRules {

    /** Paused this long with no Music window: save the queue and stop the service. */
    const val IDLE_STOP_MS = 600_000L

    /** While playing, the position is saved this often (in case Android kills the process). */
    const val SAVE_EVERY_MS = 10_000L

    /** Audio types that are lists of other files, or that ExoPlayer cannot decode. */
    private val NOT_PLAYABLE = setOf(
        "audio/x-mpegurl", "audio/mpegurl", "audio/x-scpls", "audio/scpls",
        "audio/midi", "audio/x-midi", "audio/sp-midi", "audio/mid",
    )

    fun shouldStopIdle(playing: Boolean, windowOpen: Boolean, pausedForMs: Long): Boolean =
        !playing && !windowOpen && pausedForMs >= IDLE_STOP_MS

    /**
     * Only HandTop itself may put items into the queue: items carry file and content URIs, and
     * another app must not make HandTop open its private files.
     */
    fun acceptsItems(controllerPackage: String, ownPackage: String): Boolean = controllerPackage == ownPackage

    /**
     * The URIs known to exist, for checking a saved queue: null (check nothing) without the
     * permission, as Android then answers with HandTop's own rows only, or when nothing was read.
     */
    fun knownUris(hasAccess: Boolean, loaded: List<String>?): Set<String>? = if (hasAccess) loaded?.toSet() else null

    /** True for audio files the player opens (not playlists, not MIDI). */
    fun isPlayable(mime: String): Boolean = mime.startsWith("audio/") && mime !in NOT_PLAYABLE
}
