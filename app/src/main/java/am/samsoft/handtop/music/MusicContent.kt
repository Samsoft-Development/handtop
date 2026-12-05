package am.samsoft.handtop.music

import android.content.Context
import android.database.ContentObserver
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.os.Environment
import android.view.DragEvent
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.KeyEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ImageButton
import android.widget.ListView
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import am.samsoft.handtop.R
import am.samsoft.handtop.files.FileSelection
import am.samsoft.handtop.ui.Bevel
import am.samsoft.handtop.ui.MenuEntry
import am.samsoft.handtop.ui.applyTheme
import am.samsoft.handtop.ui.askName
import am.samsoft.handtop.ui.dialogBuilder
import am.samsoft.handtop.ui.showDialog
import am.samsoft.handtop.ui.Palette
import am.samsoft.handtop.ui.Themes
import am.samsoft.handtop.ui.bevel
import am.samsoft.handtop.ui.dp
import am.samsoft.handtop.ui.dpi
import am.samsoft.handtop.ui.pushButton
import am.samsoft.handtop.ui.roundedRect
import am.samsoft.handtop.ui.selectableBackground
import am.samsoft.handtop.ui.setGlyph
import am.samsoft.handtop.ui.setThemedIcon
import am.samsoft.handtop.ui.showPopupMenu
import am.samsoft.handtop.ui.styleField
import am.samsoft.handtop.wm.TitleAction
import am.samsoft.handtop.wm.WindowContent
import am.samsoft.handtop.wm.WindowHost
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.random.Random

/** A page of the Music window. */
sealed class MusicPage {
    data object Albums : MusicPage()
    data object Artists : MusicPage()
    data object Tracks : MusicPage()
    data class Album(val id: Long) : MusicPage()
    data class Artist(val name: String?) : MusicPage()
    data class Folder(val path: String) : MusicPage()
    data class Playlist(val id: String) : MusicPage()
    data class Search(val query: String) : MusicPage()
}

/**
 * The Music window: the phone's music as albums, artists, all tracks and folders, and search.
 * It only shows and asks: playback lives in [MusicService], reached through [MusicPlayback].
 */
@OptIn(UnstableApi::class)
class MusicContent(context: Context, private val actions: Actions) : LinearLayout(context), WindowContent {

    interface Actions {
        /** Asks for the music permission (or opens HandTop's page in Android's settings). */
        fun requestAccess(onResult: (Boolean) -> Unit)

        /** A Files window on [dir]. */
        fun openFolder(dir: File)
    }

    private enum class State { LOADING, NO_ACCESS, READY }

    /** A page left, and where its list was. */
    private class Visit(val page: MusicPage, val first: Int, val top: Int)

    override val view: View get() = this

    private val main = Handler(Looper.getMainLooper())
    private val app = context.applicationContext
    private val covers = CoverLoader(context)
    private val adapter = MusicRowAdapter(context, covers)
    private val list = ListView(context)
    private val message = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        visibility = GONE
        setPadding(dpi(32), 0, dpi(32), dpi(24))
    }
    private val searchField = EditText(context)
    private val sections = LinearLayout(context).apply { orientation = VERTICAL; setPadding(0, 0, 0, dpi(8)) }
    private val sidebar = LinearLayout(context).apply { orientation = VERTICAL }
    /** In a narrow window: the sections' menu and the search field, above the list. */
    private val narrowTop = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = GONE
    }
    private val panel = NowPlayingPanel(context, covers)
    private val bar = PlayerBar(context, covers) { showQueuePopup(it) }
    private var queuePopup: PopupWindow? = null
    private var mode = MusicLayout.Mode.FULL
    private var player: Player? = null
    private val playerEvents = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED)) markPlaying()
        }
    }
    private val connection: (MediaController?) -> Unit = { bindPlayer(it) }
    private var rawX = 0f
    private var rawY = 0f

    private val store = PlaylistStore(File(context.filesDir, "music/playlists.json"))
    private var playlists: List<Playlist> = emptyList()
    /** The playlists file was read: before that (or if it cannot be read) nothing is written over it. */
    private var playlistsLoaded = false

    /** Picked rows (positions in the list); like Files: Ctrl, Shift, a long press. */
    private val selection = FileSelection<Int>()
    private var mouse = false
    private var ctrl = false
    private var shift = false
    private var downX = 0f
    private var downY = 0f
    private var pressed = ListView.INVALID_POSITION
    private var longPressed = false
    private var dragging = false
    private var lastClick = -1
    private var lastClickTime = 0L
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var host: WindowHost? = null
    private var state = State.LOADING
    private var everything = Library.EMPTY
    private var library = Library.EMPTY
    private var page: MusicPage = MusicPage.Albums
    private val history = ArrayList<Visit>()
    private var beforeSearch: Visit? = null
    private var searchResult: Pair<String, SearchResult>? = null
    private var loadGeneration = 0
    private var searchGeneration = 0
    private var observer: ContentObserver? = null
    private var closed = false
    private var listWidth = 0
    /** The search field is being cleared by the window itself: no page change from it. */
    private var quietQuery = false
    private val reload = Runnable { load() }
    private val runSearch = Runnable { search() }
    private val bevelled get() = Themes.current.bevelled

    override val titleActions = listOf(TitleAction(R.drawable.ic_settings, R.string.music_settings) { openSettings() })

    init {
        orientation = VERTICAL
        setBackgroundColor(Palette.WINDOW_BG)
        isFocusable = true
        isFocusableInTouchMode = true
        defaultFocusHighlightEnabled = false
        descendantFocusability = FOCUS_BEFORE_DESCENDANTS

        searchField.apply {
            hint = context.getString(R.string.music_search)
            setSingleLine()
            textSize = 14f
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
            setTextColor(Palette.TEXT)
            setHintTextColor(Palette.TEXT_DIM)
            if (bevelled) styleField() else {
                background = roundedRect(Palette.FIELD_BG, dp(8f))
                setPadding(dpi(10), 0, dpi(10), 0)
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(text: Editable?) = queryChanged()
            })
            setOnEditorActionListener { _, _, _ ->
                hideKeyboard()
                true
            }
            setOnKeyListener { _, keyCode, event ->
                if (keyCode == KeyEvent.KEYCODE_ESCAPE && event.action == KeyEvent.ACTION_DOWN && text.isNotEmpty()) {
                    setText("")
                    true
                } else {
                    false
                }
            }
        }
        sidebar.apply {
            background = if (bevelled) context.bevel(Bevel.SUNKEN, Palette.FIELD) else ColorDrawable(Palette.SIDEBAR_BG)
            addView(searchField, LayoutParams(LayoutParams.MATCH_PARENT, dpi(36)).apply { setMargins(dpi(10), dpi(10), dpi(10), dpi(6)) })
            addView(ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
                addView(sections)
            }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }

        list.adapter = adapter
        list.divider = null
        list.isFocusable = false
        list.isFastScrollEnabled = true
        list.selector = context.selectableBackground() ?: list.selector
        list.setOnItemClickListener { _, _, position, _ -> rowClicked(position) }
        list.addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
            if (right - left != listWidth) {
                listWidth = right - left
                post { widthChanged() }
            }
        }
        adapter.onAlbum = { showPage(MusicPage.Album(it.id)) }

        val centre = FrameLayout(context).apply {
            if (bevelled) background = context.bevel(Bevel.SUNKEN, Palette.FIELD)
            addView(list, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            addView(message, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        narrowTop.apply {
            setPadding(dpi(4), dpi(4), dpi(8), dpi(4))
            setBackgroundColor(Palette.BAR_BG)
            addView(ImageButton(context).apply {
                setThemedIcon(R.drawable.ic_more, Palette.TEXT_SOFT)
                contentDescription = context.getString(R.string.music_library)
                tooltipText = contentDescription
                background = if (bevelled) Themes.current.toolButton(context) else context.selectableBackground(borderless = true)
                isFocusable = false
                setOnClickListener { v ->
                    val at = IntArray(2).also { v.getLocationOnScreen(it) }
                    sectionsMenu(at[0].toFloat(), at[1] + v.height.toFloat())
                }
            }, LayoutParams(dpi(38), dpi(38)))
        }
        val centreColumn = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(narrowTop, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(centre, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }
        val body = LinearLayout(context).apply {
            orientation = HORIZONTAL
            val gap = if (bevelled) dpi(4) else 0
            addView(sidebar, LayoutParams(dpi(220), LayoutParams.MATCH_PARENT).apply { setMargins(gap, gap, 0, gap) })
            addView(centreColumn, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { setMargins(gap, gap, gap, gap) })
            addView(panel, LayoutParams(dpi(300), LayoutParams.MATCH_PARENT).apply { setMargins(0, gap, gap, gap) })
        }
        addView(body, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(bar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        list.setOnItemLongClickListener { _, _, position, _ -> rowLongPressed(position) }
        list.setOnTouchListener { _, e -> listTouch(e) }
        list.setOnDragListener { _, e -> listDrag(e) }
        panel.queue.trackOf = { trackOf(it) }
        buildSections()
    }

    // ---- WindowContent ----

    override fun attach(host: WindowHost) {
        this.host = host
        MusicPlayback.windowOpen = true
        MusicPlayback.addConnectionListener(connection)
        // The window brings the player up (its paused queue comes back), so the bar has something to show.
        MusicPlayback.withController(context) { bindPlayer(it) }
        loadPlaylists()
        observer = MediaStoreReader.observe(context) {
            main.removeCallbacks(reload)
            main.postDelayed(reload, RELOAD_DELAY_MS)
        }
        if (!MediaStoreReader.hasAccess(context) && !MusicPrefs.askedAccess(context)) {
            // The first time only, Android's permission dialog comes by itself.
            state = State.NO_ACCESS
            render()
            actions.requestAccess { granted -> if (granted) load() }
            MusicPrefs.setAskedAccess(context)
        } else {
            load()
        }
    }

    /** The music plays on; a re-created desktop opens the window again. */
    override fun onDesktopDestroyed() = onClosed()

    override fun onClosed() {
        if (closed) return
        closed = true
        main.removeCallbacksAndMessages(null)
        observer?.let { MediaStoreReader.unobserve(context, it) }
        observer = null
        queuePopup?.dismiss()
        MusicPlayback.removeConnectionListener(connection)
        bindPlayer(null)
        covers.clear()
        MusicPlayback.windowOpen = false
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val m = MusicLayout.mode((w / resources.displayMetrics.density).toInt())
        if (m == mode && oldw != 0) return
        mode = m
        post { applyMode() }
    }

    /** The panel goes first, then the sidebar (its sections into a menu, the search above the list). */
    private fun applyMode() {
        panel.visibility = if (mode == MusicLayout.Mode.FULL) VISIBLE else GONE
        sidebar.visibility = if (mode == MusicLayout.Mode.NARROW) GONE else VISIBLE
        narrowTop.visibility = if (mode == MusicLayout.Mode.NARROW) VISIBLE else GONE
        val home = if (mode == MusicLayout.Mode.NARROW) narrowTop else sidebar
        if (searchField.parent !== home) {
            (searchField.parent as? ViewGroup)?.removeView(searchField)
            if (home === sidebar) {
                sidebar.addView(searchField, 0, LayoutParams(LayoutParams.MATCH_PARENT, dpi(36)).apply { setMargins(dpi(10), dpi(10), dpi(10), dpi(6)) })
            } else {
                narrowTop.addView(searchField, LayoutParams(0, dpi(34), 1f).apply { marginStart = dpi(4) })
            }
        }
        bar.setMode(mode)
        if (mode == MusicLayout.Mode.FULL) queuePopup?.dismiss()
    }

    private fun bindPlayer(p: Player?) {
        if (p === player) return
        player?.removeListener(playerEvents)
        player = p
        p?.addListener(playerEvents)
        bar.bind(p)
        panel.bind(p)
        (queuePopup?.contentView as? QueueView)?.bind(p)
        markPlaying()
    }

    private fun markPlaying() {
        val uri = player?.currentMediaItem?.mediaId
        if (uri == adapter.playingUri) return
        adapter.playingUri = uri
        adapter.notifyDataSetChanged()
    }

    /** The queue over the list, when there is no room for the panel. */
    private fun showQueuePopup(anchor: View) {
        queuePopup?.let {
            it.dismiss()
            return
        }
        val view = QueueView(context)
        view.trackOf = { trackOf(it) }
        view.bind(player)
        val width = minOf(dpi(380), this.width - dpi(16))
        val height = minOf(dpi(460), (this.height * 0.7f).toInt())
        val popup = PopupWindow(view, width, height, true)
        popup.applyTheme(context, Themes.current.panel(context, 8f), 8f)
        popup.setOnDismissListener {
            view.release()
            queuePopup = null
        }
        queuePopup = popup
        val at = IntArray(2).also { anchor.getLocationOnScreen(it) }
        popup.showAtLocation(this, Gravity.NO_GRAVITY, (at[0] + anchor.width - width).coerceAtLeast(0), (at[1] - height).coerceAtLeast(0))
    }

    // ---- keys ----

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.keyCode == KeyEvent.KEYCODE_F && event.isCtrlPressed) {
                searchField.requestFocus()
                searchField.selectAll()
                return true
            }
            if (!searchField.hasFocus() && event.keyCode == KeyEvent.KEYCODE_ESCAPE && selection.size > 0) {
                clearSelection()
                return true
            }
            if (!searchField.hasFocus() && event.keyCode == KeyEvent.KEYCODE_A && event.isCtrlPressed) {
                selection.selectAll(pickable())
                selectionChanged()
                return true
            }
            if (event.keyCode == KeyEvent.KEYCODE_SPACE && !searchField.hasFocus() && event.repeatCount == 0) {
                player?.let { Util.handlePlayPauseButtonAction(it) }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onActivated() {
        if (!searchField.hasFocus()) requestFocus()
    }

    override val takesBack: Boolean get() = selection.touchMode || page is MusicPage.Search || history.isNotEmpty()

    /** Back ends picking tracks, then leaves the search, else goes to the page before. */
    override fun back() {
        when {
            selection.touchMode -> clearSelection()
            page is MusicPage.Search -> searchField.setText("")
            else -> goBack()
        }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        // Back from Android's settings with the permission given.
        if (hasWindowFocus && state == State.NO_ACCESS && MediaStoreReader.hasAccess(context)) load()
    }

    // ---- the library ----

    private fun load() {
        main.removeCallbacks(reload)
        if (!MediaStoreReader.hasAccess(context)) {
            state = State.NO_ACCESS
            render()
            return
        }
        val generation = ++loadGeneration
        worker.execute {
            val tracks = MediaStoreReader.load(app)
            val chosen = MusicPrefs.chosenFolders(app)
            val all = tracks?.let(::Library)
            val shown = if (all != null && chosen != null) all.within(chosen) else all
            main.post {
                if (closed || generation != loadGeneration) return@post
                if (all == null || shown == null) {
                    state = State.NO_ACCESS
                    render()
                    return@post
                }
                everything = all
                library = shown
                state = State.READY
                searchResult = null
                history.removeAll { !exists(it.page) }
                if (!exists(page)) page = MusicPage.Albums
                if (page is MusicPage.Search) search() else render(keepScroll = true)
                buildSections()
            }
        }
    }

    private fun exists(p: MusicPage): Boolean = when (p) {
        is MusicPage.Album -> library.album(p.id) != null
        is MusicPage.Artist -> library.artist(p.name) != null
        is MusicPage.Folder -> library.folder(p.path) != null
        is MusicPage.Playlist -> playlists.any { it.id == p.id }
        else -> true
    }

    private fun requestAccess() = actions.requestAccess { granted -> if (granted) load() }

    private fun openSettings() {
        FolderPicker.show(context, everything.folders, MusicPrefs.chosenFolders(context)) { chosen ->
            MusicPrefs.setChosenFolders(context, chosen)
            history.clear()
            load()
        }
    }

    // ---- pages ----

    /** Shows [target], remembering the page left for Back. */
    fun showPage(target: MusicPage) {
        if (target == page) return
        history += Visit(page, list.firstVisiblePosition, list.getChildAt(0)?.top ?: 0)
        page = target
        render()
        buildSections()
    }

    private fun goBack() {
        val visit = history.removeLastOrNull() ?: return
        page = visit.page
        if (page is MusicPage.Search && searchResult?.first != (page as MusicPage.Search).query) {
            search()
            return
        }
        render(scroll = visit.first to visit.top)
        buildSections()
    }

    /** A section of the sidebar: leaves the search, then shows [target]. */
    private fun showSection(target: MusicPage) {
        if (searchField.text.isNotEmpty()) {
            quietQuery = true
            searchField.setText("")
            quietQuery = false
            beforeSearch = null
            hideKeyboard()
        }
        showPage(target)
    }

    private fun render(keepScroll: Boolean = false, scroll: Pair<Int, Int>? = null) {
        message.removeAllViews()
        message.visibility = GONE
        when {
            state == State.LOADING -> adapter.rows = emptyList()
            state == State.NO_ACCESS -> {
                adapter.rows = emptyList()
                showMessage(R.string.music_access_text, null, R.string.music_access_button) { requestAccess() }
            }
            library.tracks.isEmpty() -> {
                adapter.rows = emptyList()
                showMessage(R.string.music_empty, R.string.music_empty_hint)
            }
            else -> {
                val at = scroll ?: if (keepScroll) list.firstVisiblePosition to (list.getChildAt(0)?.top ?: 0) else null
                // The same page read again keeps its picked rows; another page starts with none.
                val keep = if (keepScroll) selection.items.mapNotNull { rowKey(adapter.rows.getOrNull(it)) }.toSet() else emptySet()
                val rows = rowsOf(page)
                selection.clear()
                val again = rows.indices.filter { rowKey(rows[it]) in keep }
                if (again.isNotEmpty()) selection.selectAll(again)
                adapter.selected = selection.items.toSet()
                adapter.touchMode = false
                adapter.rows = rows
                if (rows.isEmpty() && page is MusicPage.Search) showMessage(R.string.music_search_nothing, null)
                if (at != null) list.setSelectionFromTop(at.first, at.second) else list.setSelection(0)
            }
        }
    }

    private fun rowsOf(p: MusicPage): List<MusicRow> = when (p) {
        MusicPage.Albums -> listOf(MusicRow.Header(header(context.getString(R.string.music_albums), null))) + tiles(library.albums)
        MusicPage.Artists -> listOf(MusicRow.Header(header(context.getString(R.string.music_artists), null))) +
            library.artists.map { MusicRow.ArtistLine(it) }
        MusicPage.Tracks -> listOf(
            MusicRow.Header(header(context.getString(R.string.music_all_tracks), MusicLabels.tracksAndTime(context, library.tracks), play = library.tracks)),
        ) + trackLines(library.tracks)
        is MusicPage.Album -> albumRows(library.album(p.id))
        is MusicPage.Artist -> artistRows(library.artist(p.name))
        is MusicPage.Folder -> folderRows(library.folder(p.path))
        // A playlist finds its tracks in all music, whatever folders the library shows.
        is MusicPage.Playlist -> playlists.firstOrNull { it.id == p.id }?.let { playlist ->
            PlaylistPage.rows(context, playlist, everything) { playable ->
                header(playlist.name, MusicLabels.tracksAndTime(context, playable), play = playable)
            }
        } ?: emptyList()
        is MusicPage.Search -> searchRows(searchResult?.takeIf { it.first == p.query }?.second)
    }

    private fun tiles(albums: List<Album>) = albums.chunked(adapter.tilesPerRow).map { MusicRow.Tiles(it) }

    private fun trackLines(tracks: List<Track>, numbered: Boolean = false, albumArtist: String? = null) =
        tracks.mapIndexed { i, t -> MusicRow.TrackLine(t, tracks, i, numbered, albumArtist) }

    private fun albumRows(album: Album?): List<MusicRow> {
        if (album == null) return emptyList()
        val artistLink = album.artist?.let { name -> name to { showPage(MusicPage.Artist(name)) } }
        val head = header(
            MusicLabels.album(context, album.title),
            MusicLabels.tracksAndTime(context, album.tracks),
            cover = album,
            play = album.tracks,
            link = artistLink ?: (MusicLabels.albumArtist(context, album) to null),
        )
        return listOf(MusicRow.Header(head)) + trackLines(album.tracks, numbered = true, albumArtist = album.artist)
    }

    private fun artistRows(artist: Artist?): List<MusicRow> {
        if (artist == null) return emptyList()
        val rows = ArrayList<MusicRow>()
        rows += MusicRow.Header(header(MusicLabels.artist(context, artist.name), MusicLabels.tracksAndTime(context, artist.tracks), play = artist.tracks))
        if (artist.albums.isNotEmpty()) {
            rows += MusicRow.Section(context.getString(R.string.music_albums))
            rows += tiles(artist.albums)
        }
        rows += MusicRow.Section(context.getString(R.string.music_artist_tracks))
        rows += trackLines(artist.tracks)
        return rows
    }

    private fun folderRows(node: FolderNode?): List<MusicRow> {
        if (node == null) return emptyList()
        val everythingInside = node.allTracks()
        val head = header(node.name, MusicLabels.tracksAndTime(context, everythingInside), play = everythingInside, link = node.path to null)
        return listOf(MusicRow.Header(head)) + node.folders.map { MusicRow.FolderLine(it) } + trackLines(node.tracks)
    }

    private fun searchRows(result: SearchResult?): List<MusicRow> {
        if (result == null) return emptyList()
        val rows = ArrayList<MusicRow>()
        if (result.artists.isNotEmpty()) {
            rows += MusicRow.Section(context.getString(R.string.music_artists))
            rows += result.artists.map { MusicRow.ArtistLine(it) }
        }
        if (result.albums.isNotEmpty()) {
            rows += MusicRow.Section(context.getString(R.string.music_albums))
            rows += result.albums.map { MusicRow.AlbumLine(it) }
        }
        if (result.tracks.isNotEmpty()) {
            rows += MusicRow.Section(context.getString(R.string.music_tracks_heading))
            rows += trackLines(result.tracks)
        }
        return rows
    }

    /**
     * A page's header: [title], an optional [link] line (the album's artist: tapping it opens
     * the artist when it has an action), [subtitle], the [cover] of an album, Play and Shuffle.
     */
    private fun header(
        title: String,
        subtitle: String?,
        cover: Album? = null,
        play: List<Track>? = null,
        link: Pair<String, (() -> Unit)?>? = null,
    ): View = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dpi(16), dpi(16), dpi(16), dpi(10))
        if (cover != null) {
            val size = dpi(136)
            addView(ImageView(context).also { covers.bind(it, cover.id, MusicLabels.coverUri(cover), size) },
                LayoutParams(size, size).apply { marginEnd = dpi(18) })
        }
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            addView(TextView(context).apply {
                text = title
                textSize = 22f
                setTextColor(Palette.TEXT)
                setTypeface(typeface, Typeface.BOLD)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            })
            if (link != null) addView(TextView(context).apply {
                text = link.first
                textSize = 15f
                setTextColor(Palette.TEXT)
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.MIDDLE
                setPadding(0, dpi(2), 0, dpi(2))
                link.second?.let { action ->
                    paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
                    background = context.selectableBackground()
                    setOnClickListener { action() }
                }
            }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            if (subtitle != null) addView(TextView(context).apply {
                text = subtitle
                textSize = 13f
                setTextColor(Palette.TEXT_DIM)
                setPadding(0, dpi(2), 0, 0)
            })
            if (!play.isNullOrEmpty()) addView(LinearLayout(context).apply {
                orientation = HORIZONTAL
                setPadding(0, dpi(10), 0, 0)
                addView(context.pushButton(context.getString(R.string.music_play)) { play(play, 0, shuffle = false) })
                addView(context.pushButton(context.getString(R.string.music_shuffle)) { play(play, Random.nextInt(play.size), shuffle = true) },
                    LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = dpi(8) })
            })
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        layoutParams = AbsListView.LayoutParams(AbsListView.LayoutParams.MATCH_PARENT, AbsListView.LayoutParams.WRAP_CONTENT)
    }

    private fun showMessage(@StringRes text: Int, @StringRes hint: Int?, @StringRes button: Int? = null, onButton: (() -> Unit)? = null) {
        message.removeAllViews()
        message.visibility = VISIBLE
        message.addView(TextView(context).apply {
            setText(text)
            textSize = 16f
            setTextColor(Palette.TEXT)
            gravity = Gravity.CENTER
        })
        if (hint != null) message.addView(TextView(context).apply {
            setText(hint)
            textSize = 13f
            setTextColor(Palette.TEXT_DIM)
            gravity = Gravity.CENTER
            setPadding(0, dpi(8), 0, 0)
        })
        if (button != null && onButton != null) {
            message.addView(context.pushButton(context.getString(button)) { onButton() },
                LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dpi(14) })
        }
    }

    /**
     * A finger tap plays a track (or picks it while picking); a mouse click selects (Ctrl adds,
     * Shift a range) and a double click plays. Other rows open their page.
     */
    private fun rowClicked(position: Int) {
        val row = adapter.rows.getOrNull(position)
        if (row !is MusicRow.TrackLine && row !is MusicRow.Missing) {
            when (row) {
                is MusicRow.FolderLine -> showPage(MusicPage.Folder(row.node.path))
                is MusicRow.ArtistLine -> showPage(MusicPage.Artist(row.artist.name))
                is MusicRow.AlbumLine -> showPage(MusicPage.Album(row.album.id))
                else -> Unit
            }
            return
        }
        val rows = pickable()
        val index = rows.indexOf(position)
        if (!mouse) {
            if (selection.tap(rows, index)) selectionChanged() else if (row is MusicRow.TrackLine) play(row.list, row.index)
            return
        }
        val now = SystemClock.uptimeMillis()
        val double = position == lastClick && now - lastClickTime < DOUBLE_CLICK_MS && !ctrl && !shift
        lastClick = position
        lastClickTime = now
        if (double) {
            if (row is MusicRow.TrackLine) play(row.list, row.index)
            return
        }
        selection.click(rows, index, add = ctrl, range = shift)
        selectionChanged()
    }

    private fun rowLongPressed(position: Int): Boolean {
        if (!isPickable(position)) return false
        if (selection.touchMode) {
            if (position !in selection) selection.tap(pickable(), pickable().indexOf(position))
        } else if (position !in selection) {
            selection.click(pickable(), pickable().indexOf(position), add = false, range = false)
        }
        selectionChanged()
        // A mouse gets the menu at once; a finger's waits: a move instead starts a drag.
        if (mouse) trackMenu(position) else longPressed = true
        return true
    }

    /** The list's touches: what is pressed, drags after a long press or with a mouse, the right click. */
    private fun listTouch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                rawX = e.rawX
                rawY = e.rawY
                pressed = list.pointToPosition(e.x.toInt(), e.y.toInt())
                longPressed = false
                dragging = false
                mouse = e.isFromSource(InputDevice.SOURCE_MOUSE)
                ctrl = e.metaState and KeyEvent.META_CTRL_ON != 0
                shift = e.metaState and KeyEvent.META_SHIFT_ON != 0
                if (!searchField.hasFocus()) requestFocus()
                if (mouse && e.buttonState and MotionEvent.BUTTON_SECONDARY != 0 && isPickable(pressed)) {
                    if (pressed !in selection) {
                        selection.click(pickable(), pickable().indexOf(pressed), add = false, range = false)
                        selectionChanged()
                    }
                    trackMenu(pressed)
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging || !isPickable(pressed)) return longPressed
                val moved = Math.hypot((e.x - downX).toDouble(), (e.y - downY).toDouble()) > touchSlop
                if (moved && (longPressed || (mouse && e.buttonState and MotionEvent.BUTTON_PRIMARY != 0))) {
                    startDrag(pressed)
                    return true
                }
                return longPressed // after a long press the list does not scroll
            }
            MotionEvent.ACTION_UP -> if (longPressed && !dragging) {
                longPressed = false
                rawX = e.rawX
                rawY = e.rawY
                trackMenu(pressed)
                return true
            }
            MotionEvent.ACTION_CANCEL -> longPressed = false
        }
        return false
    }

    private fun isPickable(position: Int) = adapter.rows.getOrNull(position).let { it is MusicRow.TrackLine || it is MusicRow.Missing }

    /** The positions of the rows that can be picked (tracks, a playlist's missing entries). */
    private fun pickable(): List<Int> = adapter.rows.indices.filter { isPickable(it) }

    private fun selectionChanged() {
        adapter.selected = selection.items.toSet()
        adapter.touchMode = selection.touchMode
        adapter.notifyDataSetChanged()
    }

    private fun clearSelection() {
        selection.clear()
        selectionChanged()
    }

    /** The rows an action takes: the picked ones (in list order) when [position] is one of them. */
    private fun chosenRows(position: Int): List<MusicRow> =
        if (position in selection) selection.items.sorted().mapNotNull { adapter.rows.getOrNull(it) } else listOfNotNull(adapter.rows.getOrNull(position))

    /** Keeps a picked row across a reload of the same page. */
    private fun rowKey(row: MusicRow?): String? = when (row) {
        is MusicRow.TrackLine -> "${row.track.uri}#${row.index}#${row.entryIndex}"
        is MusicRow.Missing -> "missing#${row.entryIndex}"
        else -> null
    }

    /** The library's track behind a queue item's URI. */
    private fun trackOf(uri: String): Track? =
        uri.substringAfterLast('/').toLongOrNull()?.let { everything.track(it) }?.takeIf { it.uri == uri }

    /** Plays [tracks] from [index]; [shuffle] sets the mode (null keeps it). The items are built on a worker. */
    private fun play(tracks: List<Track>, index: Int, shuffle: Boolean? = null) {
        worker.execute {
            val items = tracks.map(MusicItems::of)
            main.post { if (!closed) MusicPlayback.play(app, items, index, shuffle) }
        }
    }

    private fun widthChanged() {
        if (listWidth <= 0 || closed) return
        val widthDp = listWidth / resources.displayMetrics.density
        val columns = when {
            widthDp >= 640 -> 2
            widthDp >= 420 -> 1
            else -> 0
        }
        val inner = listWidth - dpi(20)
        val perRow = (inner / dpi(170)).coerceAtLeast(2)
        val coverPx = inner / perRow - dpi(12)
        if (columns == adapter.columns && perRow == adapter.tilesPerRow && coverPx == adapter.tileCoverPx) return
        adapter.columns = columns
        adapter.tilesPerRow = perRow
        adapter.tileCoverPx = coverPx
        if (state == State.READY) render(keepScroll = true)
    }

    // ---- menus ----

    /** The menu of a track (long press or right click), for all picked tracks when it is one of them. */
    private fun trackMenu(position: Int): Boolean {
        if (!isPickable(position)) return false
        val rows = chosenRows(position)
        val tracks = rows.filterIsInstance<MusicRow.TrackLine>().map { it.track }
        val entries = ArrayList<MenuEntry?>()
        if (!mouse && !selection.touchMode && rows.size == 1) {
            entries += MenuEntry(context.getString(R.string.files_select)) {
                selection.startTouch(pickable(), pickable().indexOf(position))
                selectionChanged()
            }
        }
        if (tracks.isNotEmpty()) {
            val items = tracks.map(MusicItems::of)
            entries += MenuEntry(context.getString(R.string.music_play_next)) { addToQueue(items, next = true) }
            entries += MenuEntry(context.getString(R.string.music_add_to_queue)) { addToQueue(items, next = false) }
            entries += MenuEntry(context.getString(R.string.music_add_to_playlist)) { playlistMenu(tracks) }
        }
        val shown = page as? MusicPage.Playlist
        if (shown != null) {
            val indices = rows.mapNotNull {
                when (it) {
                    is MusicRow.TrackLine -> it.entryIndex
                    is MusicRow.Missing -> it.entryIndex
                    else -> null
                }
            }.filter { it >= 0 }.toSet()
            if (indices.isNotEmpty()) {
                entries += MenuEntry(context.getString(R.string.music_remove_from_playlist)) { editPlaylist(shown.id) { Playlists.removeAt(it, indices) } }
            }
        }
        val single = tracks.singleOrNull()?.takeIf { rows.size == 1 }
        if (single != null) {
            entries += null
            if (library.album(single.albumId) != null) {
                entries += MenuEntry(context.getString(R.string.music_go_album)) { showSection(MusicPage.Album(single.albumId)) }
            }
            if (library.artist(single.artist) != null) {
                entries += MenuEntry(context.getString(R.string.music_go_artist)) { showSection(MusicPage.Artist(single.artist)) }
            }
            entries += MenuEntry(context.getString(R.string.music_show_in_folder), R.drawable.ic_folder) {
                @Suppress("DEPRECATION")
                val root = Environment.getExternalStorageDirectory().path
                actions.openFolder(File(Tags.storagePath(single.folder, root)))
            }
        }
        if (entries.isEmpty()) return false
        showPopupMenu(this, rawX, rawY, entries)
        return true
    }

    /** "Add to playlist…": the playlists, and a new one. */
    private fun playlistMenu(tracks: List<Track>) {
        val entries = ArrayList<MenuEntry?>()
        for (p in playlists.sortedWith(compareBy(NaturalOrder) { it.name })) {
            entries += MenuEntry(p.name) { editPlaylist(p.id) { Playlists.add(it, tracks) } }
        }
        if (entries.isNotEmpty()) entries += null
        entries += MenuEntry(context.getString(R.string.music_new_playlist)) { newPlaylist(tracks) }
        showPopupMenu(this, rawX, rawY, entries)
    }

    // ---- playlists ----

    private fun loadPlaylists() {
        worker.execute {
            val loaded = store.load()
            main.post {
                if (closed || loaded == null) return@post
                playlistsLoaded = true
                playlists = loaded
                buildSections()
                if (page is MusicPage.Playlist) render(keepScroll = true)
            }
        }
    }

    /** Shows [list] at once and writes it to disk in the background. */
    private fun savePlaylists(list: List<Playlist>) {
        if (!playlistsLoaded) return
        playlists = list
        buildSections()
        if (page is MusicPage.Playlist) render(keepScroll = true)
        worker.execute {
            try {
                store.save(list)
            } catch (e: java.io.IOException) {
                // Kept in memory; the next change tries again.
            }
        }
    }

    private fun editPlaylist(id: String, change: (Playlist) -> Playlist) =
        savePlaylists(playlists.map { if (it.id == id) change(it) else it })

    private fun newPlaylist(tracks: List<Track> = emptyList()) {
        context.askName(R.string.music_new_playlist_name, context.getString(R.string.music_new_playlist_name), R.string.music_create) { name ->
            val created = Playlists.add(Playlist(UUID.randomUUID().toString(), name, emptyList()), tracks)
            savePlaylists(playlists + created)
            if (tracks.isEmpty()) showSection(MusicPage.Playlist(created.id))
        }
    }

    private fun playlistRowMenu(p: Playlist, x: Float, y: Float) {
        showPopupMenu(this, x, y, listOf(
            MenuEntry(context.getString(R.string.music_rename)) {
                context.askName(R.string.music_rename_title, p.name, R.string.music_rename_button) { name -> editPlaylist(p.id) { it.copy(name = name) } }
            },
            MenuEntry(context.getString(R.string.music_delete_playlist), tint = Palette.CLOSE_HOVER) { confirmDelete(p) },
        ))
    }

    private fun confirmDelete(p: Playlist) {
        showDialog(
            context.dialogBuilder()
                .setMessage(context.getString(R.string.music_delete_playlist_ask, p.name))
                .setPositiveButton(R.string.music_delete_playlist) { _, _ ->
                    savePlaylists(playlists.filter { it.id != p.id })
                    if ((page as? MusicPage.Playlist)?.id == p.id) {
                        history.removeAll { (it.page as? MusicPage.Playlist)?.id == p.id }
                        page = MusicPage.Albums
                        render()
                        buildSections()
                    }
                }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    // ---- drag and drop ----

    /** Drags the track at [position], with the other picked ones if it is one of them. */
    private fun startDrag(position: Int) {
        if (position !in selection) {
            selection.click(pickable(), pickable().indexOf(position), add = false, range = false)
            selectionChanged()
        }
        val rows = chosenRows(position)
        val tracks = rows.filterIsInstance<MusicRow.TrackLine>().map { it.track }
        // Entries of the playlist shown move inside it.
        val shown = page as? MusicPage.Playlist
        val entries = rows.mapNotNull {
            when (it) {
                is MusicRow.TrackLine -> it.entryIndex
                is MusicRow.Missing -> it.entryIndex
                else -> null
            }
        }.filter { it >= 0 }
        val fromPlaylist = if (shown != null && entries.isNotEmpty()) shown.id to entries else null
        if (tracks.isEmpty() && fromPlaylist == null) return
        longPressed = false
        dragging = true
        val label = tracks.singleOrNull()?.title ?: MusicLabels.tracks(context, tracks.size)
        if (!list.startDragAndDrop(null, TrackDragShadow(context, label), TrackDrag(tracks, fromPlaylist = fromPlaylist), 0)) dragging = false
    }

    /** On a playlist's page: tracks dropped join it at that row; its own entry moves there. */
    private fun listDrag(e: DragEvent): Boolean {
        val drag = e.localState as? TrackDrag ?: return false
        val shown = page as? MusicPage.Playlist
        when (e.action) {
            DragEvent.ACTION_DRAG_STARTED -> return true
            DragEvent.ACTION_DRAG_LOCATION -> showDrop(if (shown != null) list.pointToPosition(e.x.toInt(), e.y.toInt()) else -1)
            DragEvent.ACTION_DRAG_EXITED -> showDrop(-1)
            DragEvent.ACTION_DRAG_ENDED -> {
                showDrop(-1)
                dragging = false
            }
            DragEvent.ACTION_DROP -> {
                showDrop(-1)
                if (shown == null) return false
                val playlist = playlists.firstOrNull { it.id == shown.id } ?: return false
                val at = when (val row = adapter.rows.getOrNull(list.pointToPosition(e.x.toInt(), e.y.toInt()))) {
                    is MusicRow.TrackLine -> row.entryIndex.takeIf { it >= 0 } ?: playlist.entries.size
                    is MusicRow.Missing -> row.entryIndex
                    else -> playlist.entries.size
                }
                val from = drag.fromPlaylist
                if (from != null && from.first == shown.id) {
                    editPlaylist(shown.id) { Playlists.moveAll(it, from.second.toSet(), at) }
                } else if (drag.tracks.isNotEmpty()) {
                    editPlaylist(shown.id) { Playlists.add(it, drag.tracks, at) }
                }
                clearSelection()
            }
        }
        return true
    }

    private fun showDrop(position: Int) {
        val at = if (isPickable(position)) position else -1
        if (at == adapter.dropAt) return
        adapter.dropAt = at
        adapter.notifyDataSetChanged()
    }

    /** "Play next" right after the current track, or "Add to queue" at the end; an empty queue starts playing. */
    private fun addToQueue(items: List<MediaItem>, next: Boolean) {
        MusicPlayback.withController(context) { c ->
            if (c.mediaItemCount == 0) {
                c.setMediaItems(items)
                c.prepare()
                c.play()
            } else {
                c.addMediaItems(if (next) c.currentMediaItemIndex + 1 else c.mediaItemCount, items)
            }
        }
    }

    /** A narrow window's sections: the sidebar's rows ([MusicSections]) as a menu. */
    private fun sectionsMenu(x: Float, y: Float) {
        val entries = ArrayList<MenuEntry?>()
        var group: Class<*>? = null
        for (item in MusicSections.of(playlists, library.folders)) {
            val kind = if (item is MusicSections.Item.NewPlaylist) MusicSections.Item.PlaylistRow::class.java else item.javaClass
            if (group != null && kind != group) entries += null
            group = kind
            entries += when (item) {
                is MusicSections.Item.Page -> MenuEntry(pageLabel(item.page)) { showSection(item.page) }
                is MusicSections.Item.PlaylistRow -> MenuEntry(item.playlist.name) { showSection(MusicPage.Playlist(item.playlist.id)) }
                MusicSections.Item.NewPlaylist -> MenuEntry(context.getString(R.string.music_new_playlist)) { newPlaylist() }
                is MusicSections.Item.FolderRow -> MenuEntry(item.node.name, R.drawable.ic_folder) { showSection(MusicPage.Folder(item.node.path)) }
            }
        }
        showPopupMenu(this, x, y, entries)
    }

    private fun pageLabel(p: MusicPage): String = context.getString(
        when (p) {
            MusicPage.Artists -> R.string.music_artists
            MusicPage.Tracks -> R.string.music_all_tracks
            else -> R.string.music_albums
        },
    )

    // ---- search ----

    private fun queryChanged() {
        main.removeCallbacks(runSearch)
        if (quietQuery) return
        if (searchField.text.isBlank()) endSearch() else main.postDelayed(runSearch, SEARCH_DELAY_MS)
    }

    private fun search() {
        val query = searchField.text.toString()
        if (query.isBlank() || state != State.READY) return
        val lib = library
        val generation = ++searchGeneration
        worker.execute {
            val result = lib.search(query)
            main.post {
                if (closed || generation != searchGeneration || lib !== library) return@post
                searchResult = query to result
                if (page !is MusicPage.Search) beforeSearch = Visit(page, list.firstVisiblePosition, list.getChildAt(0)?.top ?: 0)
                page = MusicPage.Search(query)
                render()
                buildSections()
            }
        }
    }

    private fun endSearch() {
        searchGeneration++
        if (page !is MusicPage.Search) return
        val visit = beforeSearch
        beforeSearch = null
        page = visit?.page ?: MusicPage.Albums
        render(scroll = visit?.let { it.first to it.top })
        buildSections()
    }

    private fun hideKeyboard() {
        context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(searchField.windowToken, 0)
        searchField.clearFocus()
    }

    // ---- the sidebar ----

    private fun buildSections() {
        sections.removeAllViews()
        heading(R.string.music_library)
        val onAlbums = page == MusicPage.Albums || page is MusicPage.Album
        val onArtists = page == MusicPage.Artists || page is MusicPage.Artist
        sideRow(R.drawable.music_albums, context.getString(R.string.music_albums), null, onAlbums, glyph = true) { showSection(MusicPage.Albums) }
        sideRow(R.drawable.music_artists, context.getString(R.string.music_artists), null, onArtists, glyph = true) { showSection(MusicPage.Artists) }
        sideRow(R.drawable.music_tracks, context.getString(R.string.music_all_tracks), null, page == MusicPage.Tracks, glyph = true) {
            showSection(MusicPage.Tracks)
        }
        heading(R.string.music_playlists)
        val openList = (page as? MusicPage.Playlist)?.id
        for (p in playlists.sortedWith(compareBy(NaturalOrder) { it.name })) {
            val row = sideRow(R.drawable.player_queue, p.name, p.entries.size.toString(), p.id == openList, glyph = true) {
                showSection(MusicPage.Playlist(p.id))
            }
            var x = 0f
            var y = 0f
            row.setOnTouchListener { _, e ->
                if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                    x = e.rawX
                    y = e.rawY
                    if (e.isFromSource(InputDevice.SOURCE_MOUSE) && e.buttonState and MotionEvent.BUTTON_SECONDARY != 0) {
                        playlistRowMenu(p, x, y)
                        return@setOnTouchListener true
                    }
                }
                false
            }
            row.setOnLongClickListener {
                playlistRowMenu(p, x, y)
                true
            }
            // Tracks dropped on a playlist join it.
            row.setOnDragListener { v, e ->
                val drag = e.localState as? TrackDrag ?: return@setOnDragListener false
                when (e.action) {
                    DragEvent.ACTION_DRAG_STARTED -> drag.tracks.isNotEmpty()
                    DragEvent.ACTION_DRAG_ENTERED -> {
                        v.foreground = roundedRect(0, if (bevelled) 0f else dp(8f), Palette.ACCENT, dpi(2))
                        true
                    }
                    DragEvent.ACTION_DRAG_EXITED, DragEvent.ACTION_DRAG_ENDED -> {
                        v.foreground = null
                        true
                    }
                    DragEvent.ACTION_DROP -> {
                        v.foreground = null
                        editPlaylist(p.id) { Playlists.add(it, drag.tracks) }
                        true
                    }
                    else -> true
                }
            }
        }
        sideRow(R.drawable.music_playlist_add, context.getString(R.string.music_new_playlist), null, false, glyph = true) { newPlaylist() }
        if (library.folders.isNotEmpty()) {
            heading(R.string.music_folders)
            val open = (page as? MusicPage.Folder)?.path
            for (root in library.folders) {
                val chosen = open != null && (open == root.path || open.startsWith(root.path + "/"))
                sideRow(R.drawable.ic_folder, root.name, root.count.toString(), chosen) { showSection(MusicPage.Folder(root.path)) }
            }
        }
    }

    private fun heading(@StringRes text: Int) {
        sections.addView(TextView(context).apply {
            setText(text)
            textSize = 12f
            setTextColor(Palette.TEXT_DIM)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dpi(18), dpi(14), dpi(12), dpi(4))
        })
    }

    private fun sideRow(@DrawableRes icon: Int, label: String, count: String?, chosen: Boolean, glyph: Boolean = false, onClick: () -> Unit): View {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(12), 0, dpi(10), 0)
            background = when {
                !chosen -> context.selectableBackground()
                bevelled -> ColorDrawable(Palette.SELECTION)
                else -> roundedRect(Palette.SELECTION, dp(8f))
            }
            setOnClickListener { onClick() }
            addView(ImageView(context).apply {
                val tint = if (chosen) Palette.ACCENT else Palette.TEXT_SOFT
                if (glyph) setGlyph(icon, if (chosen && bevelled) Palette.SELECTION_TEXT else tint) else setThemedIcon(icon, tint)
            }, LayoutParams(dpi(18), dpi(18)))
            addView(TextView(context).apply {
                text = label
                textSize = 13f
                setTextColor(if (chosen) Palette.SELECTION_TEXT else Palette.TEXT)
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dpi(10), 0, dpi(6), 0)
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            if (count != null) addView(TextView(context).apply {
                text = count
                textSize = 12f
                setTextColor(if (chosen) Palette.SELECTION_TEXT else Palette.TEXT_DIM)
            })
        }
        sections.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dpi(36)).apply { setMargins(dpi(6), 0, dpi(6), 0) })
        return row
    }

    private companion object {
        const val RELOAD_DELAY_MS = 1000L
        const val SEARCH_DELAY_MS = 250L
        const val DOUBLE_CLICK_MS = 400L
        val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "music-library").apply { isDaemon = true } }
    }
}
