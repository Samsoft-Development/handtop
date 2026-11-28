# Music Player Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A built-in HandTop music player ("Music" window): library from Android's media catalog (albums, artists, all tracks, folder tree, search), playlists, queue with shuffle/repeat, background playback through a Media3 session that the player widget, the notification shade, the lock screen and Bluetooth buttons control.

**Architecture:** Pure, JVM-tested model in `music/` (`Library`, `Tags`, `Playlists`, `SavedQueue`, `MusicLayout`); a Media3 `MediaSessionService` (`MusicService`) owns the one ExoPlayer; `MusicPlayback` is the in-process entry point (shared controller, platform token for the widget, window-open flag); `MusicContent` is the window (sidebar, pages, "Now playing" panel, player bar). Files, the Start menu and the player widget hook into `MusicPlayback` / `DesktopActivity.openMusic()`.

**Tech Stack:** Kotlin, Android views (ListView/GridView like Files), `androidx.media3:media3-exoplayer` + `media3-session` 1.11.1, MediaStore, JUnit 4 (+ org.json).

**Spec:** `docs/superpowers/specs/2026-11-28-music-player-design.md`

## Global Constraints

- English code/commits/CHANGELOG/README; Russian ROADMAP and spec; every new string in `values/` and `values-ru/`. Commits look like `Music: …` and end with the Co-Authored-By line.
- Media3 **1.11.1** (latest stable on maven.google.com, 2026-11-28): `media3-exoplayer`, `media3-session`. APK size is not a concern.
- Library source: `MediaStore.Audio.Media`, `IS_MUSIC != 0`. Access: `READ_MEDIA_AUDIO` (API 33+) / `READ_EXTERNAL_STORAGE` (API ≤ 32, `maxSdkVersion="32"`), or All files access (API 30+, `LinuxEnv.hasStorageAccess()` — guard the call below API 30).
- Nothing slow on the main thread: MediaStore queries, cover decoding, search over the library, playlist/queue file IO.
- Readability rule in all four themes (Modern, Classic, Soft, Glossy): text ≥ 4.5 : 1, icons ≥ 3 : 1; colours from `Palette`/`Theme` only.
- Music never stops by itself: closing the window, HandTop in the background, screen off, theme change.
- The service does not start with HandTop. Notification only after playback started in this run of the service. Paused > 10 min with no Music window → save and stop the service. "Exit" in Start stops music and the service.
- Prefs file `music` (`MusicPrefs.PREFS`): `folders_mode` (`"all"` | `"chosen"`), `folders` (JSON array of folder paths), `queue` (`SavedQueue` JSON), `asked_access` (Boolean). Playlists: `filesDir/music/playlists.json`.
- Device checks on DeX only (phone screen is off). Music from `/sdcard/Music` (user's permission); before the first window open set `folders_mode=chosen`, `folders=["Music"]` through `run-as`; never screenshot the folder picker (filtered `uiautomator dump` instead); sound only after the user's OK, quiet; generated extras only in `Music/HandTop test`, removed at the end; the user's files are never modified.
- Commit after each task; ask the user before pushing.

## Review Focus

1. A queued or playlisted file deleted or moved (or unreadable) — playback skips to the next track without a crash; the playlist row goes dim with «файл не найден». Pinned by `keepDropsMissingAndFollowsCurrent`, `resolveByPathWhenIdChanged`, `ambiguousTitleIsMissing` (Task 2) and `onPlayerError → next` (Task 3, device check with a deleted test file).
2. Access revoked while the window is open, or never granted — `SecurityException` from MediaStore is caught, the window shows the access state, the playing queue goes on. Pinned by `MediaStoreReader.load` returning `null` on `SecurityException` (Task 4, device check with `pm revoke`).
3. A big library (10 000 tracks) — loading off the main thread, 60 fps scrolling, recycled rows never show another album's cover. Pinned by the tag check in `CoverLoader.bind` (Task 4) and the gfxinfo run (Task 8).
4. Odd tags — `<unknown>`, blank, `"3/12"` track numbers, missing disc, no album artist with several track artists. Pinned by the `Tags`/`Library` tests (Task 1).
5. Activity recreated while playing (theme switch, DeX reconnect) — music goes on, the window comes back, the widget keeps the session. Pinned by `STATE_MUSIC_OPEN` (Task 5) and a theme switch on the device (Task 8).

---

### Task 1: Library model

**Files:**
- Create: `app/src/main/java/org/handtop/desktop/music/Library.kt` (`Track`, `Album`, `Artist`, `FolderNode`, `SearchResult`, `Library`), `music/Tags.kt` (`Tags`, `NaturalOrder`)
- Test: `app/src/test/java/org/handtop/desktop/music/LibraryTest.kt`, `music/TagsTest.kt`

**Interfaces:**
- Produces:
  - `data class Track(val id: Long, val uri: String, val title: String, val artist: String?, val albumArtist: String?, val album: String?, val albumId: Long, val disc: Int, val number: Int, val durationMs: Long, val dateAdded: Long, val fileName: String, val folder: String)` — `artist/albumArtist/album` null = unknown; `folder` like `"Music/Artist/Album"` (no trailing slash; a card's volume name prefixed, `"1234-5678/Music"`).
  - `object Tags { fun clean(raw: String?): String?; fun title(raw: String?, fileName: String): String; fun folder(relativePath: String?, data: String?, volume: String?): String; fun discAndNumber(cdTrack: String?, disc: String?, legacyTrack: Int?): Pair<Int, Int>; fun searchKey(text: String): String }`
  - `object NaturalOrder : Comparator<String>` (digit runs compared as numbers, otherwise case-insensitive `Collator`)
  - `data class Album(val id: Long, val title: String?, val artist: String?, val various: Boolean, val tracks: List<Track>)` — `artist` = first non-null album artist, else the single distinct track artist, else null; `various` = artist null and ≥ 2 distinct track artists.
  - `data class Artist(val name: String?, val albums: List<Album>, val tracks: List<Track>)`
  - `class FolderNode(val path: String, val name: String, val folders: List<FolderNode>, val tracks: List<Track>) { val count: Int; fun allTracks(): List<Track> }` — `allTracks()` = subfolders' tracks (in order) then own tracks.
  - `data class SearchResult(val tracks: List<Track>, val albums: List<Album>, val artists: List<Artist>)`
  - `class Library(all: List<Track>) { val tracks: List<Track>; val albums: List<Album>; val artists: List<Artist>; val folders: List<FolderNode>; fun album(id: Long): Album?; fun artist(name: String?): Artist?; fun folder(path: String): FolderNode?; fun track(id: Long): Track?; fun track(folder: String, fileName: String): Track?; fun search(query: String): SearchResult; fun within(chosen: Set<String>): Library; companion object { fun inFolders(folder: String, chosen: Set<String>): Boolean; val EMPTY: Library } }`
  - Orders: tracks by title; albums by title then artist; artists by name; unknown (null) last everywhere; album tracks by disc, number, title; folder tracks by `NaturalOrder` of file name; folders by `NaturalOrder` of name.
  - Artists list (spec): album artists ∪ track artists; artist page albums = albums whose `artist` == name; tracks = tracks whose `artist` or album's `artist` == name; the null artist gathers tracks with null `artist` and albums with null artist that are not `various`.

- [ ] **Step 1: Write the failing tests**

```kotlin
// TagsTest
@Test fun unknownTagsAreNull() { assertNull(Tags.clean("<unknown>")); assertNull(Tags.clean("  ")); assertNull(Tags.clean(null)); assertEquals("A", Tags.clean(" A ")) }
@Test fun titleFallsBackToFileName() { assertEquals("01 Intro", Tags.title(null, "01 Intro.mp3")); assertEquals("x", Tags.title(" ", "x")); assertEquals("Song", Tags.title("Song", "x.mp3")) }
@Test fun folderFromRelativePath() = assertEquals("Music/Artist/Album", Tags.folder("Music/Artist/Album/", null, "external_primary"))
@Test fun folderOnACardIsPrefixed() = assertEquals("1234-5678/Music", Tags.folder("Music/", null, "1234-5678"))
@Test fun folderFromLegacyData() {
    assertEquals("Music/A", Tags.folder(null, "/storage/emulated/0/Music/A/x.mp3", null))
    assertEquals("1234-5678/Music", Tags.folder(null, "/storage/1234-5678/Music/x.mp3", null))
}
@Test fun discAndNumber() {
    assertEquals(2 to 3, Tags.discAndNumber("3/12", "2/2", null)); assertEquals(0 to 7, Tags.discAndNumber("7", null, null))
    assertEquals(2 to 5, Tags.discAndNumber(null, null, 2005)); assertEquals(0 to 0, Tags.discAndNumber("x", null, null))
}
@Test fun searchKeyIgnoresCaseAndYo() = assertEquals(Tags.searchKey("елка"), Tags.searchKey("ЁЛКА"))
@Test fun naturalOrder() = assertEquals(listOf("1 c.mp3", "2 b.mp3", "10 a.mp3"), listOf("10 a.mp3", "2 b.mp3", "1 c.mp3").sortedWith(NaturalOrder))

// LibraryTest (helper: fun t(id, title, artist = null, albumArtist = null, album = "Al", albumId = 1L, disc = 0, number = 0, folder = "Music", file = "$title.mp3"))
@Test fun albumTracksInDiscAndNumberOrder()      // disc 2 #1, disc 1 #2, disc 1 #1 → [1/1, 1/2, 2/1]
@Test fun albumArtistNamesTheAlbum() {           // albumArtist "Various Artists", track artists A and B
    // album.artist == "Various Artists", various == false; artists names == ["A", "B", "Various Artists"]
    // artist("A")!!.albums.isEmpty(); artist("A")!!.tracks == [trackA]; artist("Various Artists")!!.albums == [album]
}
@Test fun manyArtistsWithoutAlbumArtistIsVarious()   // album.artist == null, various == true; artist(null) has no such album
@Test fun unknownArtistGathersUntaggedAndSortsLast()  // artists.last().name == null; its tracks are the artist-less ones
@Test fun folderTree() {   // Music/A/x.mp3, Music/A/B/y.mp3, Download/z.mp3
    // folders.map { it.name } == ["Download", "Music"]; folder("Music")!!.count == 2
    // folder("Music/A")!!.folders.single().path == "Music/A/B"; folder("Music/A")!!.allTracks().map { it.fileName } == ["y.mp3", "x.mp3"]
}
@Test fun chosenFoldersIncludeSubfolders() {
    assertTrue(Library.inFolders("Music/A/B", setOf("Music"))); assertTrue(Library.inFolders("Music", setOf("Music")))
    assertFalse(Library.inFolders("MusicBox/x", setOf("Music")))
}
@Test fun withinKeepsOnlyChosen()        // within(setOf("Music")) drops Download/z; albums/artists/folders rebuilt
@Test fun searchFindsTracksAlbumsArtists() // "ёлка" finds title "Елка"; "mira" finds artist "Mira Sol" and her tracks; "" finds nothing
@Test fun trackByIdAndByPath()           // track(5) and track("Music/A", "x.mp3")
```

- [ ] **Step 2: Run to verify failure.** `./gradlew :app:testDebugUnitTest --tests 'org.handtop.desktop.music.*'` → compilation FAILS (no `music` package).
- [ ] **Step 3: Implement `Tags`, `NaturalOrder`, the data classes and `Library`** as in Interfaces. `Library` builds its lists once in the constructor (grouping by `albumId`, maps for id/path lookups). Use `java.text.Collator.getInstance()` with `PRIMARY` strength for name comparisons.
- [ ] **Step 4: Run tests.** `./gradlew :app:testDebugUnitTest` → PASS (all, including the existing 232).
- [ ] **Step 5: Commit** — `Music: library model (albums, artists, folders, search)`.

---

### Task 2: Playlists and the saved queue

**Files:**
- Create: `music/Playlists.kt` (`PlaylistEntry`, `Playlist`, `Playlists`, `PlaylistStore`), `music/SavedQueue.kt`
- Test: `music/PlaylistsTest.kt`, `music/SavedQueueTest.kt`

**Interfaces:**
- Consumes: `Track`, `Library.track(id)`, `Library.track(folder, fileName)`, `Library.tracks` (Task 1).
- Produces:
  - `data class PlaylistEntry(val id: Long, val folder: String, val fileName: String, val title: String, val durationMs: Long) { companion object { fun of(t: Track): PlaylistEntry } }`
  - `data class Playlist(val id: String, val name: String, val entries: List<PlaylistEntry>)` (`id` = random UUID string)
  - `object Playlists { fun toJson(list: List<Playlist>): String; fun fromJson(text: String?): List<Playlist>; fun resolve(entry: PlaylistEntry, library: Library): Track?; fun add(p: Playlist, tracks: List<Track>, at: Int = p.entries.size): Playlist; fun move(p: Playlist, from: Int, to: Int): Playlist; fun removeAt(p: Playlist, indices: Set<Int>): Playlist }`
  - `resolve`: by `id` when that track's `fileName` matches; else by `folder` + `fileName`; else the single track with the same title and duration within ±1000 ms; else null.
  - `class PlaylistStore(private val file: File) { fun load(): List<Playlist>; fun save(list: List<Playlist>) }` — save writes `file.tmp` then renames; a broken file loads as empty and is kept aside as `playlists.json.bad`.
  - `data class SavedQueue(val uris: List<String>, val index: Int, val positionMs: Long, val shuffle: Boolean, val repeat: Int) { fun toJson(): String; fun keep(exists: (String) -> Boolean): SavedQueue?; companion object { fun fromJson(text: String?): SavedQueue? } }` — `keep`: drops missing URIs; if the current one is gone, the next surviving one becomes current (else the last), position 0; nothing left → null.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun playlistsRoundTrip()          // two playlists, entries with Cyrillic names → toJson/fromJson equal
@Test fun badJsonIsEmpty() { assertTrue(Playlists.fromJson("{oops").isEmpty()); assertTrue(Playlists.fromJson(null).isEmpty()) }
@Test fun resolveById()
@Test fun resolveByPathWhenIdChanged()   // entry id 5, library has the same folder+file under id 9 → track 9
@Test fun resolveByTitleAndDuration()   // moved file, same title, duration 180_400 vs 180_000 → found
@Test fun ambiguousTitleIsMissing()     // two tracks with that title and duration → null
@Test fun missingEntryStaysInPlaylist() // resolve null; entries unchanged after a JSON round trip
@Test fun addMoveRemove()               // add 3 → move(0, 2) → removeAt(setOf(1)) gives the expected order
@Test fun storeSavesAndLoads()          // TemporaryFolder; save, load equal; no .tmp left
@Test fun brokenStoreLoadsEmptyAndKeepsTheFile() // garbage file → load() empty, playlists.json.bad exists
@Test fun queueRoundTrip()
@Test fun keepDropsMissingAndFollowsCurrent() {
    val q = SavedQueue(listOf("a", "b", "c"), index = 1, positionMs = 5000, shuffle = false, repeat = 0)
    assertEquals(SavedQueue(listOf("a", "c"), 1, 0, false, 0), q.keep { it != "b" })
    assertEquals(SavedQueue(listOf("b", "c"), 0, 5000, false, 0), q.keep { it != "a" })
}
@Test fun keepEmptyIsNull() = assertNull(SavedQueue(listOf("a"), 0, 0, false, 0).keep { false })
@Test fun garbageQueueIsNull() = assertNull(SavedQueue.fromJson("[1,2"))
```

- [ ] **Step 2: Run to verify failure.** `./gradlew :app:testDebugUnitTest --tests 'org.handtop.desktop.music.*'` → compilation FAILS.
- [ ] **Step 3: Implement** as in Interfaces (`org.json`, as `Widgets` does).
- [ ] **Step 4: Run tests.** `./gradlew :app:testDebugUnitTest` → PASS.
- [ ] **Step 5: Commit** — `Music: playlists and the saved queue`.

---

### Task 3: Playback service, and Files plays audio in it

**Files:**
- Modify: `gradle/libs.versions.toml` (`media3 = "1.11.1"`, `androidx-media3-exoplayer`, `androidx-media3-session`), `app/build.gradle.kts` (two `implementation` lines)
- Modify: `app/src/main/AndroidManifest.xml` — `READ_MEDIA_AUDIO`; `READ_EXTERNAL_STORAGE` `maxSdkVersion="32"`; `FOREGROUND_SERVICE_MEDIA_PLAYBACK`; `WAKE_LOCK`; `<service android:name=".music.MusicService" android:exported="true" android:foregroundServiceType="mediaPlayback">` with `<intent-filter><action android:name="androidx.media3.session.MediaSessionService"/></intent-filter>`
- Create: `music/MusicService.kt`, `music/MusicPlayback.kt`, `music/MusicItems.kt`, `music/MusicPrefs.kt`, `music/MusicRules.kt`, `music/Covers.kt` (blocking part), `music/CoverBitmapLoader.kt`
- Test: `music/MusicRulesTest.kt`
- Modify: `files/FilesContent.kt` (`Actions.playAudio`, `open`, `itemMenu`), `DesktopActivity.kt` (`openFiles` actions; `ACTION_OPEN_MUSIC` constant)
- Strings: `files_play_in_music` (en "Play in Music", ru «Играть в «Музыке»»)

**Interfaces:**
- Consumes: `SavedQueue` (Task 2), `Track` (Task 1).
- Produces:
  - `object MusicItems { fun of(t: Track): MediaItem; fun ofFile(file: File): MediaItem; fun albumId(m: MediaMetadata): Long? }` — `mediaId` = URI string; metadata title, artist, albumTitle, albumArtist, track/disc numbers, durationMs; album id in `MediaMetadata.extras["album_id"]`; a file gets its name without extension as a provisional title (ExoPlayer fills tags).
  - `object MusicPrefs { const val PREFS = "music"; fun queue(c: Context): SavedQueue?; fun saveQueue(c: Context, q: SavedQueue?); fun chosenFolders(c: Context): Set<String>?` (null = all music)`; fun setChosenFolders(c: Context, folders: Set<String>?); fun askedAccess(c: Context): Boolean; fun setAskedAccess(c: Context) }`
  - `object Covers { fun load(context: Context, albumId: Long?, uri: Uri?, sizePx: Int): Bitmap? }` — worker thread only: API 29+ `loadThumbnail` of the album URI, then of the track URI; API 26–28 `Albums.ALBUM_ART` decoded with `inSampleSize`; then `MediaMetadataRetriever.embeddedPicture`; else null.
  - `class CoverBitmapLoader(context: Context) : BitmapLoader` (Media3, `@UnstableApi`) — `loadBitmapFromMetadata` uses `MusicItems.albumId` + `Covers.load` on a single background executor; Guava futures.
  - `object MusicPlayback { val token: android.media.session.MediaSession.Token?; fun addListener(l: () -> Unit); fun removeListener(l: () -> Unit); var windowOpen: Boolean; fun withController(context: Context, action: (MediaController) -> Unit); fun releaseShared(); fun play(context: Context, items: List<MediaItem>, startIndex: Int); fun playFiles(context: Context, files: List<File>); fun stop(context: Context) }` — `withController` connects one shared Media3 `MediaController` (async, main thread) and keeps it while `windowOpen`; one-off calls with no window release it after the action. `stop` = `MusicService.instance?.stopEverything()`.
  - `class MusicService : MediaSessionService()` with `companion object { var instance: MusicService? }` and `fun stopEverything()`.
  - `object MusicRules { const val IDLE_STOP_MS = 600_000L; const val SAVE_EVERY_MS = 10_000L; fun shouldStopIdle(playing: Boolean, windowOpen: Boolean, pausedForMs: Long): Boolean; fun acceptsItems(controllerPackage: String, ownPackage: String): Boolean }`
  - `DesktopActivity.ACTION_OPEN_MUSIC = "org.handtop.desktop.action.OPEN_MUSIC"` (handled in Task 5).
  - `FilesContent.Actions.playAudio(files: List<File>)`.

- [ ] **Step 1: Write the failing tests** — `MusicRulesTest.idleStopOnlyWhenPausedWithoutWindow`: `assertTrue(MusicRules.shouldStopIdle(playing = false, windowOpen = false, pausedForMs = 600_000))`, `assertFalse(… pausedForMs = 599_999)`, `assertFalse(MusicRules.shouldStopIdle(true, false, 900_000))`, `assertFalse(MusicRules.shouldStopIdle(false, true, 900_000))`; `MusicRulesTest.acceptsItemsOnlyFromHandTop`: `assertTrue(MusicRules.acceptsItems("org.handtop.desktop", "org.handtop.desktop"))`, `assertFalse(MusicRules.acceptsItems("com.other", "org.handtop.desktop"))`.
- [ ] **Step 2: Run to verify failure.** `./gradlew :app:testDebugUnitTest --tests 'org.handtop.desktop.music.*'` → compilation FAILS.
- [ ] **Step 3: Implement `MusicRules`, add Media3 and the manifest entries, then `MusicService`:**
  - ExoPlayer: `setAudioAttributes(AudioAttributes(C.USAGE_MEDIA, C.AUDIO_CONTENT_TYPE_MUSIC), handleAudioFocus = true)`, `setHandleAudioBecomingNoisy(true)`, `setWakeMode(C.WAKE_MODE_LOCAL)`.
  - Session: `setSessionActivity` = `PendingIntent.getActivity` of `DesktopActivity` with `ACTION_OPEN_MUSIC` (`FLAG_IMMUTABLE`); `setBitmapLoader(CoverBitmapLoader(this))`; `MusicPlayback.token = session.platformToken` (+ listeners) in `onCreate`, null in `onDestroy`.
  - Callback: `onAddMediaItems` rebuilds items with `setUri(mediaId)` only when `MusicRules.acceptsItems(controller.packageName, packageName)`, else fails the future; `onPlaybackResumption` returns `MusicPrefs.queue()` kept by existence (content URI → MediaStore query count; file URI → `File.exists`).
  - On create: the saved queue (kept) is set and prepared paused at its position, with shuffle/repeat.
  - Saving: on media item transition, `isPlaying` false, position discontinuity, shuffle/repeat change, every `SAVE_EVERY_MS` while playing, and in `onDestroy`.
  - Notification gate: `playedThisRun` set on `isPlaying` true; `onUpdateNotification(session, startInForegroundRequired)` calls super only when `playedThisRun`.
  - `onPlayerError`: skip to the next item if there is one and play on; else pause.
  - Idle: a main-thread check each minute; `MusicRules.shouldStopIdle(...)` → save and `pauseAllPlayersAndStopSelf()`.
  - `stopEverything()`: pause, save, `pauseAllPlayersAndStopSelf()`.
- [ ] **Step 4: Files** — `open(entry)`: `entry.mime.startsWith("audio/")` → `actions.playAudio(listOf(resolved file))` before the Linux/Android rule; `itemMenu`: several selected, all `audio/*` → first entry `files_play_in_music` → `actions.playAudio(selected in list order)`. "Open in Android app" and Linux programs stay. `DesktopActivity.openFiles` implements `playAudio` with `MusicPlayback.playFiles(this, files)`.
- [ ] **Step 5: Run tests and build.** `./gradlew :app:testDebugUnitTest` → PASS; `./gradlew :app:assembleDebug` → BUILD SUCCESSFUL.
- [ ] **Step 6: Device check (DeX).** Generate `Music/HandTop test` (tagged tones: mp3, flac, ogg, m4a, wav, one untagged; push with `adb push`). With the user's OK for quiet sound: Files → a test mp3 → it plays; `dumpsys media_session` shows HandTop's session playing; notification present; pause; delete a queued test file → the queue skips it. No notification before the first play.
- [ ] **Step 7: Commit** — `Music: playback service (Media3), Files plays audio in it`.

---

### Task 4: The Music window: library browsing

**Files:**
- Create: `music/MediaStoreReader.kt`, `music/CoverLoader.kt`, `music/MusicContent.kt`, `music/TrackRows.kt` (track list adapter + row), `music/AlbumGrid.kt`, `music/FolderPicker.kt` (settings dialog)
- Create: `res/drawable/ic_music.xml`, `res/drawable/classic_ic_music.xml` (`ClassicIconsTest.everyIconHasAClassicCounterpart`)
- Modify: `DesktopActivity.kt` — `openMusic()`, Start menu item between Files and Settings, `requestMusicAccess`, `REQUEST_MUSIC = 4`
- Strings (en / ru): `music_title` Music / Музыка; `music_search` Search / Поиск; `music_library` Library / Библиотека; `music_albums` Albums / Альбомы; `music_artists` Artists / Исполнители; `music_all_tracks` All tracks / Все треки; `music_playlists` Playlists / Плейлисты; `music_folders` Folders / Папки; `music_unknown_artist` Unknown artist / Неизвестный исполнитель; `music_unknown_album` Unknown album / Неизвестный альбом; `music_various_artists` Various artists / Разные исполнители; `music_play` Play / Играть; `music_shuffle` Shuffle / Перемешать; plurals `music_tracks` (%d track(s) / %d трек, трека, треков); `music_artist_tracks` All tracks of the artist / Все треки исполнителя; `music_access_text` "To show the phone's music, HandTop needs the “Music and audio” permission." / «Чтобы показать музыку телефона, нужно разрешение „Музыка и аудио“.»; `music_access_button` Allow… / Разрешить…; `music_empty` No music found / Музыка не найдена; `music_empty_hint` "Android looks for music in the phone's storage and on a card (for example in Music). Check the chosen folders in the player's settings." / «Android ищет музыку в памяти телефона и на карте (например, в папке Music). Проверьте выбранные папки в настройках плеера.»; `music_search_nothing` Nothing found / Ничего не найдено; `music_settings` Player settings / Настройки плеера; `music_folders_all` All music / Вся музыка; `music_folders_chosen` Only the chosen folders / Только выбранные папки

**Interfaces:**
- Consumes: `Library`, `Tags`, `Track` (Task 1); `MusicPrefs`, `Covers`, `MusicItems`, `MusicPlayback.play/withController/windowOpen` (Task 3).
- Produces:
  - `object MediaStoreReader { fun permission(): String; fun hasAccess(context: Context): Boolean; fun load(context: Context): List<Track>?` (null on `SecurityException`)`; fun observe(context: Context, onChange: () -> Unit): ContentObserver; fun unobserve(context: Context, o: ContentObserver) }` — projection by API level (`ALBUM_ARTIST`, `CD_TRACK_NUMBER`, `DISC_NUMBER` on 30+; `RELATIVE_PATH`, `VOLUME_NAME` on 29+; `DATA`, `TRACK` below); rows → `Track` via `Tags`.
  - `class CoverLoader(context: Context) { fun bind(view: ImageView, albumId: Long?, uri: Uri?, sizePx: Int); fun clear() }` — `LruCache` (1/8 of max memory), 2 worker threads; the view's tag holds the request key and a late result for a recycled view is dropped; placeholder = `player_note` glyph on a `Palette.CHIP` tile.
  - `class MusicContent(context: Context, actions: MusicContent.Actions) : LinearLayout(context), WindowContent` with `interface Actions { fun requestAccess(onResult: (Boolean) -> Unit); fun openFolder(dir: File) }`; `fun showPage(page: MusicPage)`; `sealed class MusicPage { Albums, Artists, Tracks, Album(id), Artist(name), Folder(path), Playlist(id), Search(query) }` (back steps through visited pages: `takesBack`/`back()`).
  - `DesktopActivity.openMusic()` — the one window (`area.windows.firstOrNull { it.content is MusicContent }` → activate), title `music_title`, icon `ic_music`.

- [ ] **Step 1: Implement `MediaStoreReader`, `CoverLoader`, the window** (sidebar: search field, Library sections, Playlists heading placeholder for Task 6, Folders tree roots; centre pages: album grid (cover, title, artist), artists list, artist page (album grid + "All tracks of the artist"), all tracks list (title, artist, album, duration), album page (header with cover, title, artist, count, total time, Play, Shuffle + tracks), folder page (subfolders, then tracks; Play/Shuffle take `allTracks()`), search page (tracks, albums, artists)). Loading on a background thread, result posted to the main thread; `observe` while the window is attached, reload keeps the page and scroll position. Library is `Library(all).within(chosen)` when `MusicPrefs.chosenFolders` is set. Tapping a track → `MusicPlayback.play(context, shownList.map(MusicItems::of), index)`. Gear `TitleAction(R.drawable.ic_settings, R.string.music_settings)` → `FolderPicker` (All music / Only the chosen folders + a tree of checkboxes built from `Library(all).folders`). Access: not granted and `!askedAccess` → `actions.requestAccess` once on attach, then `setAskedAccess`; otherwise the access message + Allow… (`requestAccess`; if Android will not show the dialog any more — `shouldShowRequestPermissionRationale` false after a refusal — open `Settings.ACTION_APPLICATION_DETAILS_SETTINGS`). Empty library → `music_empty` + hint. `MusicPlayback.windowOpen` true on attach, false in `onClosed`.
- [ ] **Step 2: Start menu and activity** — item `ic_music`/`music_title` after Files; `requestMusicAccess` like `requestLocation` (`REQUEST_MUSIC`), answering through `onRequestPermissionsResult`.
- [ ] **Step 3: Run tests and build.** `./gradlew :app:testDebugUnitTest` → PASS (incl. `ClassicIconsTest`); `./gradlew :app:assembleDebug` → BUILD SUCCESSFUL.
- [ ] **Step 4: Device check (DeX).** Preset prefs (`folders_mode=chosen`, `folders=["Music"]`) via `run-as`, then Start → Music: albums with covers, artists (Various Artists rule with the generated compilation), all tracks, folder tree, search (`ёлка`-style match), album page Play plays (quiet, with OK). Access state: `pm revoke org.handtop.desktop android.permission.READ_MEDIA_AUDIO` only if All files access is off (else skip and note) — message shown, no crash. Folder picker checked by `uiautomator dump | grep -E "Music|HandTop test"` only.
- [ ] **Step 5: Commit** — `Music: the window, library browsing`.

---

### Task 5: Now playing, the player bar, the queue

**Files:**
- Create: `music/NowPlayingPanel.kt`, `music/PlayerBar.kt`, `music/MusicLayout.kt`; drawables `player_shuffle.xml`, `player_repeat.xml`, `player_repeat_one.xml`, `player_volume.xml`, `player_queue.xml`
- Modify: `music/MusicContent.kt`, `music/TrackRows.kt` (track menu), `DesktopActivity.kt` (`ACTION_OPEN_MUSIC` in `onCreate` and a new `onNewIntent`; `STATE_MUSIC_OPEN = "music_open"` in `onSaveInstanceState`/`onCreate`; `playAudio` also calls `openMusic()`)
- Test: `music/MusicLayoutTest.kt`
- Strings: `music_now_playing` Now playing / Сейчас играет; `music_up_next` Up next / Далее в очереди; `music_play_next` Play next / Играть следующим; `music_add_to_queue` Add to queue / Добавить в очередь; `music_go_album` Go to album / Перейти к альбому; `music_go_artist` Go to artist / Перейти к исполнителю; `music_show_in_folder` Show in folder / Показать в папке; `music_remove_from_queue` Remove from queue / Убрать из очереди; `music_clear_queue` Clear queue / Очистить очередь; `music_queue` Queue / Очередь; `player_shuffle` Shuffle / Перемешать; `player_repeat` Repeat / Повтор; `player_volume` Volume / Громкость

**Interfaces:**
- Consumes: `MusicContent`, `MusicPage`, `TrackRows` (Task 4); `MusicPlayback.withController` (Task 3).
- Produces: `object MusicLayout { const val PANEL_MIN_DP = 860; const val SIDEBAR_MIN_DP = 520; enum class Mode { FULL, NO_PANEL, NARROW }; fun mode(widthDp: Int): Mode }`.

- [ ] **Step 1: Write the failing test** — `MusicLayoutTest.modes`: `assertEquals(FULL, mode(860))`, `assertEquals(NO_PANEL, mode(859))`, `assertEquals(NO_PANEL, mode(520))`, `assertEquals(NARROW, mode(519))`.
- [ ] **Step 2: Run to verify failure.** `./gradlew :app:testDebugUnitTest --tests 'org.handtop.desktop.music.MusicLayoutTest'` → FAILS.
- [ ] **Step 3: Implement `MusicLayout`, the panel and the bar.** Panel: big cover (`CoverLoader`), title, "artist · album", "Up next" = the queue in play order (respects shuffle: follow `currentTimeline.getNextWindowIndex`), current row in `Palette.SELECTION`, row menu Remove from queue, footer Clear queue. Bar: shuffle, ⏮, ⏯ (circle `Palette.ACCENT`, glyph `Palette.ON_ACCENT`), ⏭, repeat (off → all → one), seek bar with elapsed/length (`MediaTime.format`, ticking once a second only while playing and the window is shown), volume = `AudioManager.STREAM_MUSIC` (`setStreamVolume(…, 0)`; refreshed from `android.media.VOLUME_CHANGED_ACTION` while attached), queue button shown only in `NO_PANEL`/`NARROW` (queue as a popup over the list). `NARROW` hides the sidebar; its sections go to a ☰ menu as in Files. Track menu (Task 4 rows): Play next, Add to queue, Go to album, Go to artist, Show in folder (`actions.openFolder` with the storage dir of `track.folder`). The playing track is marked in every list (accent text + `player_play` glyph). Keys: Space = play/pause unless the search field has focus; Ctrl+F = focus search.
- [ ] **Step 4: Activity** — `ACTION_OPEN_MUSIC` (from the notification / lock screen) opens or raises the window on HandTop's display; theme switch reopens it (`STATE_MUSIC_OPEN`); Files' `playAudio` raises it.
- [ ] **Step 5: Run tests and build.** `./gradlew :app:testDebugUnitTest` → PASS; `./gradlew :app:assembleDebug` → BUILD SUCCESSFUL.
- [ ] **Step 6: Device check (DeX).** Bar and panel follow playback; shuffle/repeat; seek; volume slider moves with volume keys; resize the window across 860/520 dp; Play next/Add to queue; close the window → music goes on; tap the notification → window back; theme switch while playing → music on, window back.
- [ ] **Step 7: Commit** — `Music: now playing panel, player bar, queue`.

---

### Task 6: Playlists in the window, multi-select, drag and drop

**Files:**
- Create: `music/PlaylistPage.kt`; `ui/Dialogs.kt`: `fun Context.askName(@StringRes title: Int, initial: String, @StringRes confirm: Int, onName: (String) -> Unit)` (single-line field, IME Done confirms, no fullscreen keyboard — as Files' `nameField`)
- Modify: `music/MusicContent.kt` (sidebar playlists, drop targets), `music/TrackRows.kt` (selection with `FileSelection<Track>`, drag start), `music/NowPlayingPanel.kt` (drop target, reorder)
- Strings: `music_new_playlist` New playlist… / Новый плейлист…; `music_new_playlist_name` New playlist / Новый плейлист; `music_create` Create / Создать; `music_rename` Rename… / Переименовать…; `music_delete_playlist` Delete playlist / Удалить плейлист; `music_delete_playlist_ask` Delete the playlist “%s”? / Удалить плейлист «%s»?; `music_add_to_playlist` Add to playlist… / Добавить в плейлист…; `music_remove_from_playlist` Remove from playlist / Убрать из плейлиста; `music_missing` file not found / файл не найден; `music_playlist_empty` "Add tracks from a track's menu or drag them here" / «Добавьте треки через меню трека или перетащите их сюда»

**Interfaces:**
- Consumes: `Playlists`, `PlaylistStore`, `PlaylistEntry` (Task 2); `FileSelection<T>` (`files/FileSelection.kt`); `MusicPage.Playlist(id)` (Task 4).
- Produces: `class TrackDrag(val tracks: List<Track>, val fromQueue: Int? = null, val fromPlaylist: Pair<String, Int>? = null)` — the drag's `localState`.

- [ ] **Step 1: Implement.** Store at `File(filesDir, "music/playlists.json")`, read/written on a background thread. Sidebar: playlists by name + "New playlist…" (`askName`); row menu Rename…/Delete playlist (confirm with `music_delete_playlist_ask`). Playlist page: header (name, count, total time, Play, Shuffle), entries via `Playlists.resolve` (unresolved: dim row + «файл не найден», skipped when playing, removable), empty hint. Track menu gains "Add to playlist…" (a second popup: playlists + "New playlist…"), and in a playlist "Remove from playlist". Selection like Files (Ctrl/Shift click, long press to start touch selection); menu actions apply to all selected. Drag like Files' gesture (mouse: press and move; finger: long press then move past touch slop; no move → menu on release) with `startDragAndDrop(null, shadow, TrackDrag, 0)`: drop on a sidebar playlist → add; on the panel → add to queue at the drop row; inside a playlist or the queue → move.
- [ ] **Step 2: Run tests and build.** `./gradlew :app:testDebugUnitTest` → PASS; `./gradlew :app:assembleDebug` → BUILD SUCCESSFUL.
- [ ] **Step 3: Device check (DeX).** Create, rename, add (menu + drag, several selected), reorder, remove, delete; delete a test file that is in a playlist → dim «файл не найден», play skips it; restart HandTop → playlists intact.
- [ ] **Step 4: Commit** — `Music: playlists, selection, drag and drop`.

---

### Task 7: The widget and Exit

**Files:**
- Modify: `widgets/WidgetView.kt` (`WidgetHost.openMusic()`), `DesktopActivity.kt` (implements it; `exitAll` calls `MusicPlayback.stop(this)` first), `widgets/media/MediaPick.kt`, `widgets/media/MediaSessions.kt`, `widgets/PlayerWidget.kt`
- Test: `widgets/media/MediaPickTest.kt`
- Strings: `widget_player_open` Open player / Открыть плеер

**Interfaces:**
- Consumes: `MusicPlayback.token`, `addListener/removeListener` (Task 3); `DesktopActivity.openMusic()` (Task 4).
- Produces: `MediaPick.merge(system: List<SessionInfo>, own: SessionInfo?): List<SessionInfo>` (own appended unless its id is already there); `MediaPick.state(granted: Boolean, sessions: List<SessionInfo>): MediaPick.State` with `enum class State { NO_ACCESS, NOTHING, SHOW }` (`SHOW` when the list is not empty, whatever `granted`; else `NO_ACCESS` if not granted, else `NOTHING`).

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun mergeAddsOwnOnce() {
    val own = SessionInfo("own", "org.handtop.desktop", playing = false)
    assertEquals(listOf(yt, own), MediaPick.merge(listOf(yt), own)); assertEquals(listOf(own, yt), MediaPick.merge(listOf(own, yt), own))
    assertEquals(listOf(yt), MediaPick.merge(listOf(yt), null))
}
@Test fun ownSessionShowsWithoutAccess() = assertEquals(MediaPick.State.SHOW, MediaPick.state(false, listOf(SessionInfo("own", "org.handtop.desktop", false))))
@Test fun noAccessAndNothingOwn() = assertEquals(MediaPick.State.NO_ACCESS, MediaPick.state(false, emptyList()))
@Test fun nothingPlaying() = assertEquals(MediaPick.State.NOTHING, MediaPick.state(true, emptyList()))
```

- [ ] **Step 2: Run to verify failure.** `./gradlew :app:testDebugUnitTest --tests 'org.handtop.desktop.widgets.media.*'` → compilation FAILS.
- [ ] **Step 3: Implement.** `MediaSessions` also watches HandTop's own session: a platform `MediaController(context, MusicPlayback.token)` while the token exists (listener), with the same callback, deduplicated by `idOf`; `start` still returns false without access, but the own session is watched regardless. `PlayerWidget` uses `MediaPick.state(...)`: `NO_ACCESS` → the access message + Allow… + Open player; `NOTHING` → note + «Ничего не играет» + Open player (`host.openMusic()`); a tap on an own session's cover/title → `host.openMusic()` instead of `sessionActivity`.
- [ ] **Step 4: Run tests and build.** `./gradlew :app:testDebugUnitTest` → PASS; `./gradlew :app:assembleDebug` → BUILD SUCCESSFUL.
- [ ] **Step 5: Device check (DeX).** HandTop start: widget «Ничего не играет» + Open player, no notification; Open player → window; play → widget shows the track, controls work, tap → window; Exit → music stops, notification gone. Without notification access is the user's switch — skip unless already off; note it.
- [ ] **Step 6: Commit** — `Music: player widget link, Exit stops music`.

---

### Task 8: Docs, the full check, cleanup

**Files:**
- Modify: `CHANGELOG.md` (Unreleased: Music player), `README.md` (features), `docs/ROADMAP.md` (step 3 done, video next as its own step), spec «Как вышло» section; memory `handtop-next-steps.md`

- [ ] **Step 1: Full device run (DeX, four themes).** Everything from the spec's «Проверка» list with `/sdcard/Music` (chosen folders = Music): sections, folders, search, playlists, queue, shuffle/repeat, gapless between two generated tracks, close window → plays, widget, notification, theme switch, HandTop restart → queue restored paused, Files (phone and a Linux file) plays. Readability in each theme (screenshots of the window; never the folder picker).
- [ ] **Step 2: Speed.** If `/sdcard/Music` has fewer than a few thousand tracks: generate 10 000 tiny tagged files (with covers on some albums) in `Music/HandTop test/big`, choose it, then `dumpsys gfxinfo org.handtop.desktop reset` → fling all tracks and the album grid → janky frames ≤ 5%, no frame ≥ 32 ms in steady scrolling.
- [ ] **Step 3: Cleanup.** Delete `Music/HandTop test` (only it), restore `folders_mode=all`, leave the user's `Music` untouched; confirm the MediaStore entries are gone (`content query --uri content://media/external/audio/media --where "relative_path LIKE 'Music/HandTop test%'"` → none).
- [ ] **Step 4: Docs.** CHANGELOG, README, ROADMAP, spec «Как вышло» (what differed, rulings), memory.
- [ ] **Step 5: Commit** — `Docs: music player`. Ask the user before pushing.
