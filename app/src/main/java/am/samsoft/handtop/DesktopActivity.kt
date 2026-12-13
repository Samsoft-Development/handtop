package am.samsoft.handtop

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.RenderEffect
import android.graphics.Rect
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.graphics.Point
import android.net.Uri
import android.text.TextUtils
import android.util.Log
import android.view.DragEvent
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedDispatcher
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import java.io.File
import am.samsoft.handtop.files.FileDrag
import am.samsoft.handtop.files.FilePlaces
import am.samsoft.handtop.files.FilesContent
import am.samsoft.handtop.linux.LinuxApp
import am.samsoft.handtop.linux.LinuxApps
import am.samsoft.handtop.linux.LinuxEnv
import am.samsoft.handtop.linux.LinuxSetupContent
import am.samsoft.handtop.music.MediaStoreReader
import am.samsoft.handtop.music.MusicContent
import am.samsoft.handtop.music.MusicPlayback
import am.samsoft.handtop.music.MusicPrefs
import am.samsoft.handtop.shell.AboutContent
import am.samsoft.handtop.shell.BackAction
import am.samsoft.handtop.shell.DesktopIcons
import am.samsoft.handtop.shell.Launchpad
import am.samsoft.handtop.shell.LinuxKeysBar
import am.samsoft.handtop.shell.SettingsCategory
import android.text.format.Formatter
import am.samsoft.handtop.linux.DistroCommands
import am.samsoft.handtop.windows.WindowsSetup
import am.samsoft.handtop.windows.WindowsRun
import am.samsoft.handtop.windows.WindowsPackage
import am.samsoft.handtop.windows.WindowsFiles
import am.samsoft.handtop.windows.DEFAULT_OPTIONS
import am.samsoft.handtop.shell.SettingsContent
import am.samsoft.handtop.shell.Shortcut
import am.samsoft.handtop.shell.Shortcuts
import am.samsoft.handtop.shell.Taskbar
import am.samsoft.handtop.shell.OrientationChoice
import am.samsoft.handtop.shell.PhoneOrientation
import am.samsoft.handtop.wm.PortraitWindows
import am.samsoft.handtop.wm.HelperWindows
import am.samsoft.handtop.shell.start.StartLists
import am.samsoft.handtop.shell.start.StartMenu
import am.samsoft.handtop.shell.start.StartRules
import am.samsoft.handtop.shell.Touchpad
import am.samsoft.handtop.shell.WallpaperContent
import am.samsoft.handtop.shell.WallpaperDrawable
import am.samsoft.handtop.shell.Wallpapers
import am.samsoft.handtop.term.ShellSpec
import am.samsoft.handtop.term.TermSessionHost
import am.samsoft.handtop.term.TermSessions
import am.samsoft.handtop.term.TerminalContent
import am.samsoft.handtop.ui.MenuEntry
import am.samsoft.handtop.ui.Palette
import am.samsoft.handtop.ui.Popups
import am.samsoft.handtop.ui.ThemeId
import am.samsoft.handtop.ui.Themes
import am.samsoft.handtop.ui.UiScale
import am.samsoft.handtop.ui.applyTheme
import am.samsoft.handtop.ui.dialogBuilder
import am.samsoft.handtop.ui.dp
import am.samsoft.handtop.ui.dpi
import am.samsoft.handtop.ui.hideSystemBars
import am.samsoft.handtop.ui.hideSystemBarsOfWindow
import am.samsoft.handtop.ui.menuDivider
import am.samsoft.handtop.ui.roundedRect
import am.samsoft.handtop.ui.selectableBackground
import am.samsoft.handtop.ui.setThemedIcon
import am.samsoft.handtop.ui.showDialog
import am.samsoft.handtop.ui.styleMenuText
import am.samsoft.handtop.wayland.DesktopScreen
import am.samsoft.handtop.wayland.PopupLayer
import am.samsoft.handtop.wayland.ScreenKeeper
import am.samsoft.handtop.wayland.Toplevel
import am.samsoft.handtop.wayland.WaylandServer
import am.samsoft.handtop.wayland.WaylandWindowContent
import am.samsoft.handtop.wayland.XdgToplevel
import am.samsoft.handtop.wm.DesktopArea
import am.samsoft.handtop.widgets.WidgetHost
import am.samsoft.handtop.wm.DesktopWindow
import am.samsoft.handtop.wm.WindowContent

/**
 * The whole desktop lives in this single activity: wallpaper with icons, the window
 * area and the taskbar. It handles every config change itself (rotation, DeX switch,
 * keyboard plug) so windows and shell sessions are never torn down.
 */
class DesktopActivity : Activity(), WaylandServer.Host, WidgetHost {

    private lateinit var root: FrameLayout
    private val focusListener = ViewTreeObserver.OnGlobalFocusChangeListener { _, _ -> updateLinuxKeys() }
    private lateinit var column: LinearLayout
    private lateinit var area: DesktopArea
    private lateinit var taskbar: Taskbar
    /** Keys phone keyboards lack, above the on-screen keyboard while it types into a Linux program. */
    private lateinit var linuxKeys: LinuxKeysBar
    /** The on-screen keyboard is up, and how much of the usual desktop it covers. */
    private var imeUp = false
    private var imeCover = 0
    /** The system bars the system keeps around the desktop (insets), without the keyboard. */
    private var bars = Insets.NONE
    private lateinit var wallpaper: WallpaperDrawable
    /** The wallpaper as a layer of its own, so the launchpad can blur it with the rest. */
    private lateinit var wallpaperView: View
    private lateinit var icons: DesktopIcons
    private lateinit var launchpad: Launchpad
    private lateinit var touchpad: Touchpad
    /** Menus and other popups of Linux windows, above every window. */
    private val popupLayer by lazy { PopupLayer(this, WaylandServer.get(this)) }
    private var startMenu: PopupWindow? = null
    /** The open start menu (keyboard changes go to it). */
    private var startMenuView: StartMenu? = null

    /** System density and display kind this activity's interface scale was computed for. */
    private var systemDpi = 0
    private var onDesktopDisplay = false
    /** The orientation the desktop was laid out for: a turn closes the open menus. */
    private var shownOrientation = Configuration.ORIENTATION_UNDEFINED
    /** HandTop is on a phone's own screen (see [PhoneOrientation.isPhoneScreen]): the orientation setting applies. */
    private var phoneScreen = false
    /** Android's rotation lock changed: Automatic stays put while it is on, follows the phone when it is off. */
    private val rotationLock = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = applyOrientation()
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        // The interface scale from Settings: shrink / grow every dp and sp of the shell.
        systemDpi = UiScale.systemDpi(newBase)
        onDesktopDisplay = UiScale.isDesktop(newBase)
        UiScale.override(newBase, onDesktopDisplay)?.let { applyOverrideConfiguration(it) }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyOrientation()
        // Turned: menus were placed for the old size (the Start menu would hang off the screen).
        if (newConfig.orientation != shownOrientation) {
            shownOrientation = newConfig.orientation
            Popups.showing().forEach { it.dismiss() }
        }
        updatePortrait()
        // Moved between the phone and DeX, or the system density changed: the scale override
        // was computed for the old screen, so build the desktop again (sessions survive).
        if (UiScale.systemDpi(this) != systemDpi || UiScale.isDesktop(baseContext) != onDesktopDisplay) {
            recreate()
            return
        }
        WaylandServer.get(this).updateDisplay(resources.displayMetrics)
    }

    /** Settings → interface scale. */
    fun setInterfaceScale(percent: Int) {
        if (percent == UiScale.percent(this, onDesktopDisplay)) return
        UiScale.setPercent(this, onDesktopDisplay, percent)
        recreate()
    }

    /** Settings → Desktop → Theme: save it and build the desktop again in it (sessions survive). */
    fun applyTheme(id: ThemeId) {
        if (id == Themes.current.id) return
        Themes.choose(this, id)
        recreate()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_SETTINGS_OPEN, area.windows.any { it.content is SettingsContent })
        outState.putBoolean(STATE_MUSIC_OPEN, area.windows.any { it.content is MusicContent })
    }

    /** The music notification or the lock screen: the Music window on this display. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == MusicPlayback.ACTION_OPEN_MUSIC) openMusic()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The theme first: every view below takes its colours and shapes from it, and a light
        // theme needs Android's light base before the window is made.
        Themes.load(this)
        setTheme(if (Themes.current.light) R.style.Theme_HandTop_Light else R.style.Theme_HandTop)
        super.onCreate(savedInstanceState)
        applyOrientation() // before the window shows: a portrait choice starts upright
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // Exclusive full screen, drawing under the camera cutout too: the taskbar replaces
        // Android's status bar.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        window.hideSystemBars()
        LinuxEnv.migrate(this)

        area = DesktopArea(this)
        taskbar = Taskbar(
            this, area,
            onStart = { toggleStartMenu() },
            onKeyboard = { area.activeWindow?.content?.requestKeyboard() },
            onKeyboardLong = { toggleTouchpad() },
            onSetup = { openLinuxSetup() },
            onApps = { if (launchpad.isOpen) launchpad.close() else openLinuxApps() },
            onWindowButton = { launchpad.close() },
        )
        area.listener = DesktopArea.Listener {
            taskbar.onWindowsChanged()
            updateTaskbarShown()
            updateLinuxKeys()
        }
        linuxKeys = LinuxKeysBar(this, WaylandServer.get(this)).apply { visibility = View.GONE }
        // Folders dragged from a file manager onto the desktop become shortcuts.
        area.setOnDragListener { _, e ->
            val drag = e.localState as? FileDrag ?: return@setOnDragListener false
            val folders = drag.files.filter { FilePlaces.resolve(this, it).isDirectory }
            when (e.action) {
                DragEvent.ACTION_DRAG_STARTED -> folders.isNotEmpty()
                DragEvent.ACTION_DROP -> {
                    folders.forEach { addToDesktop(Shortcut.Folder(it.path, it.name), it.name) }
                    true
                }
                else -> true
            }
        }

        icons = DesktopIcons(this, open = { openShortcut(it) }, desktopMenu = { desktopMenu() }, widgetHost = this)
        area.iconsWidth = { icons.blockWidth(it) }
        launchpad = Launchpad(
            this,
            launch = { launchLinuxApp(it) },
            addToDesktop = { addToDesktop(Shortcut.LinuxProgram(it.id, it.name), it.name) },
            openLinuxSetup = { openLinuxSetup() },
            onShown = { blurDesktop(it) },
        )
        wallpaper = WallpaperDrawable(this, Wallpapers.current(this), follow = true)
        wallpaperView = View(this).apply { background = wallpaper }
        val desktop = FrameLayout(this).apply {
            addView(wallpaperView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(icons, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(area, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(popupLayer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(launchpad, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(desktop, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(linuxKeys, LinearLayout.LayoutParams(MATCH_PARENT, dpi(LINUX_KEYS_DP)))
            addView(taskbar, LinearLayout.LayoutParams(MATCH_PARENT, dpi(48)))
        }
        root = FrameLayout(this).apply { addView(column) }
        // A full screen window reaches below the area, into the taskbar's place: it draws there
        // when the taskbar hides, and the taskbar draws over it when it shows.
        for (v in listOf(root, column, desktop, area)) v.clipChildren = false
        column.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            area.screenHeight = v.height - v.paddingTop - v.paddingBottom
            // The screen Linux and Windows programs get: what a full screen window covers.
            DesktopScreen.size(v.width, v.height, bars.left, bars.top, bars.right, bars.bottom)
                ?.let { (w, h) -> WaylandServer.get(this).updateDesktopSize(w, h) }
        }
        // The keyboard follows the focus: so does the key row (a search field over a Linux window).
        // Only while the desktop is in the window: a re-creation (theme, scale) hands the window
        // to the new activity, and a listener left there kept every old desktop in memory.
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = v.viewTreeObserver.addOnGlobalFocusChangeListener(focusListener)
            override fun onViewDetachedFromWindow(v: View) = v.viewTreeObserver.removeOnGlobalFocusChangeListener(focusListener)
        })
        setContentView(root)
        touchpad = Touchpad(root) { x, y -> taskbar.isKeyboardButtonAt(x, y) }
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> touchpad.resize() }
        // Back after the desktop was rebuilt (a scale change): the touchpad stays on.
        if (touchpadWanted) root.post {
            touchpad.start()
            taskbar.showTouchpad(touchpad.isOn)
        }

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            // Hidden bars report no insets; the cutout is ignored on purpose (it only hides a
            // few pixels of wallpaper or window frame). Bars only count if the system keeps
            // them, e.g. in a freeform window.
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            this.bars = bars
            val imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            column.setPadding(bars.left, bars.top, bars.right, if (imeVisible) ime.bottom else bars.bottom)
            imeUp = imeVisible
            updateTaskbarShown()
            imeCover = ime.bottom - bars.bottom - taskbar.layoutParams.height
            startMenuView?.onKeyboard(imeVisible, ime.bottom)
            updateLinuxKeys()
            WindowInsetsCompat.CONSUMED
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { onBack() }
        }

        // Before any window is added: in portrait mode they open full screen.
        shownOrientation = resources.configuration.orientation
        updatePortrait()

        // Re-attach sessions that survived an activity re-creation (a scale or theme change, DeX).
        // A start opens no window by itself: the desktop comes up empty, as a desktop does.
        TermSessions.hosts.toList().forEach { openTerminalWindow(it) }

        // Linux GUI windows: same for toplevels that are already on screen.
        val wayland = WaylandServer.get(this)
        wayland.updateDisplay(resources.displayMetrics) // after the interface scale
        wayland.host = this
        // Programs' GPU buffers go back to them once Android has drawn the next frames.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            wayland.frameHook = { done -> window.decorView.viewTreeObserver.registerFrameCommitCallback(done) }
        }
        // Linux programs playing a video keep the screen on (Wayland idle inhibit, D-Bus).
        ScreenKeeper.onChange = { keepScreenOn(it) }
        keepScreenOn(ScreenKeeper.active)
        // As they were: what the user did to them since they showed stays.
        wayland.mappedToplevels().forEach { showToplevel(it, restoring = true) }
        // Re-created after changing the scale: keep the Settings window where the user was.
        if (savedInstanceState?.getBoolean(STATE_SETTINGS_OPEN) == true) openSettings(onPage = true)
        // The music plays on through a theme change; its window comes back too.
        if (savedInstanceState?.getBoolean(STATE_MUSIC_OPEN) == true || intent?.action == MusicPlayback.ACTION_OPEN_MUSIC) openMusic()

        requestNotificationPermission()
    }

    /** The "terminals are running" notification of the foreground service (Android 13+). */
    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Back from Android settings, a permission dialog etc.: hide the bars again.
        if (hasFocus) window.hideSystemBars()
        // Something may have been copied in another app meanwhile: offer it to Linux.
        if (hasFocus) WaylandServer.get(this).clipboard.syncFromAndroid()
    }

    override fun onStart() {
        super.onStart()
        contentResolver.registerContentObserver(Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION), false, rotationLock)
        applyOrientation() // the lock may have changed while HandTop was away
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(rotationLock)
        super.onStop()
    }

    /**
     * Asks Android for the orientation chosen in Settings, on a phone's own screen only (DeX, a
     * monitor or a tablet: the system decides, as before). Called on create, on a choice, on
     * the rotation lock changing and on every configuration change.
     */
    private fun applyOrientation() {
        phoneScreen = PhoneOrientation.isPhoneScreen(onDesktopDisplay, displayShortSide(), systemDpi)
        val locked = Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 0
        val choice = PhoneOrientation.choice(this)
        // Automatic under the rotation lock keeps HandTop as it stood when the lock came on, also
        // after Home, the lock screen or a restart (Android's LOCKED would take the launcher's).
        var held = PhoneOrientation.heldPortrait(this)
        if (choice == OrientationChoice.AUTO && phoneScreen) {
            if (!locked) {
                if (held != null) PhoneOrientation.setHeld(this, null)
                held = null
            } else if (held == null) {
                held = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
                PhoneOrientation.setHeld(this, held)
            }
        }
        val wanted = PhoneOrientation.requested(choice, phoneScreen, onDesktopDisplay, locked, held == true)
        if (requestedOrientation != wanted) requestedOrientation = wanted
    }

    /** The short side of the whole display (pixels), whatever part of it HandTop's window takes. */
    private fun displayShortSide(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            return minOf(bounds.width(), bounds.height())
        }
        val size = Point()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealSize(size)
        return minOf(size.x, size.y)
    }

    /**
     * Portrait mode of the desktop ("like a phone"): HandTop on a phone's screen, standing
     * upright — whatever brought it there (the setting, the sensor, Android's split screen).
     */
    private fun updatePortrait() {
        val metrics = resources.displayMetrics
        val portrait = PhoneOrientation.portraitDesktop(phoneScreen, metrics.widthPixels, metrics.heightPixels)
        area.portrait = portrait
        taskbar.compact = portrait
        icons.dragEnabled = !portrait
    }

    /** Settings → Display → orientation on the phone screen. */
    private fun chooseOrientation(choice: OrientationChoice) {
        PhoneOrientation.setChoice(this, choice)
        PhoneOrientation.setHeld(this, null) // Automatic chosen under the lock holds how HandTop stands now
        applyOrientation()
    }

    override fun onResume() {
        super.onResume()
        // Back from Android settings or a permission dialog (e.g. storage access): show the new state.
        area.windows.forEach { (it.content as? SettingsContent)?.refresh() }
        area.windows.forEach { (it.content as? FilesContent)?.accessChanged() }
        icons.setActive(true)
    }

    override fun onPause() {
        icons.setActive(false)
        // A game holding the mouse gives it back while HandTop is away.
        area.windows.forEach { (it.content as? WaylandWindowContent)?.mouseFocusLost() }
        super.onPause()
    }

    // ---- what desktop widgets need ----

    override fun openLinuxSystem() = openLinuxSetup()

    override fun openWindow(content: WindowContent, title: String, icon: Int) {
        area.addWindow(DesktopWindow(this, area, content, title, icon))
    }

    /** Waiting for Android's location dialog. */
    private var locationAnswer: ((Boolean) -> Unit)? = null

    /** Only the approximate location is asked for: enough for the weather. */
    override fun requestLocation(onResult: (Boolean) -> Unit) {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) return onResult(true)
        locationAnswer = onResult
        requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), REQUEST_LOCATION)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        when (requestCode) {
            REQUEST_LOCATION -> {
                locationAnswer?.invoke(granted)
                locationAnswer = null
            }
            REQUEST_MUSIC -> {
                musicAnswer?.invoke(granted)
                musicAnswer = null
            }
        }
    }

    private fun keepScreenOn(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onDestroy() {
        touchpad.stop()
        wallpaper.release()
        ScreenKeeper.onChange = null
        WaylandServer.get(this).let {
            if (it.host === this) {
                it.host = null
                it.frameHook = null
            }
        }
        startMenu?.dismiss()
        // Menus and the notification center let go of their listeners when dismissed; Android
        // would only remove their windows.
        Popups.showing().forEach { it.dismiss() }
        // Sessions stay alive in TermSessions; just drop references to this activity's views.
        TermSessions.hosts.forEach { it.ui = null }
        // Open windows are subscribed to long-lived objects (Settings to the Linux setup, Music
        // to the player…): unsubscribed, the old desktop can go (every theme switch kept one).
        area.windows.forEach { it.content.onDesktopDestroyed() }
        super.onDestroy()
    }

    // Android 8–15: HandTop does not opt in to predictive back there, so back comes here. Android
    // 16 no longer calls this and sends keys and gestures alike to the callback set in onCreate.
    @SuppressLint("GestureBackNavigation")
    @Deprecated("Android 16 calls the OnBackInvokedCallback instead")
    override fun onBackPressed() = onBack()

    /** Back closes what is open, else minimizes the active window (never quits the desktop). */
    private fun onBack() {
        val action = BackAction.of(
            launchpadOpen = launchpad.isOpen,
            startMenuOpen = startMenu?.isShowing == true,
            linuxMenuOpen = popupLayer.hasMenus(),
            hasActiveWindow = area.activeWindow != null,
            windowTakesBack = area.activeWindow?.content?.takesBack == true,
        )
        when (action) {
            BackAction.CLOSE_LAUNCHPAD -> launchpad.close()
            BackAction.CLOSE_START_MENU -> startMenu?.dismiss()
            BackAction.CLOSE_LINUX_MENUS -> popupLayer.closeMenus()
            BackAction.WINDOW -> area.activeWindow?.content?.back()
            BackAction.MINIMIZE -> area.activeWindow?.let { area.minimize(it) }
            BackAction.NOTHING -> Unit
        }
    }

    /**
     * While typing on a phone every pixel counts, and a full screen program (a game) is the
     * whole screen: the taskbar hides. It shows again over the program when another window
     * becomes active or the program is minimized.
     */
    private fun updateTaskbarShown() {
        val fullscreen = area.activeWindow?.mode == DesktopWindow.Mode.FULLSCREEN
        taskbar.visibility = if (imeUp || fullscreen) View.GONE else View.VISIBLE
    }

    /** Ctrl+Alt+G gave a game's mouse back: its key up is swallowed too. */
    private var mouseHotkeyDown = false

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Ctrl+Alt+G: a game's window gives the mouse back (see MouseCapture). Without a game
        // holding a pointer lock, the key goes on to the program.
        if (event.keyCode == KeyEvent.KEYCODE_G) {
            if (event.action == KeyEvent.ACTION_DOWN && event.isCtrlPressed && event.isAltPressed &&
                (area.activeWindow?.content as? WaylandWindowContent)?.mouseHotkey() == true
            ) {
                mouseHotkeyDown = true
                return true
            }
            if (event.action == KeyEvent.ACTION_UP && mouseHotkeyDown) {
                mouseHotkeyDown = false
                return true
            }
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            when {
                event.isCtrlPressed && event.isAltPressed && event.keyCode == KeyEvent.KEYCODE_T -> {
                    if (LinuxEnv.isInstalled(this)) openLinuxTerminal() else openAndroidTerminal()
                    return true
                }
                event.isAltPressed && event.keyCode == KeyEvent.KEYCODE_F4 -> {
                    area.activeWindow?.requestClose(); return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    // ---- apps ----

    /** Debian shell through proot, or the installer window if Linux isn't installed yet. */
    private fun openLinuxTerminal() {
        if (LinuxEnv.isInstalled(this)) openTerminalWindow(TermSessions.create(this, LinuxEnv.shellSpec(this)))
        else openLinuxSetup()
    }

    private fun openAndroidTerminal() = openTerminalWindow(TermSessions.create(this, ShellSpec.android(this)))

    private fun openTerminalWindow(host: TermSessionHost) {
        val content = TerminalContent(this, host) { openTerminalWindow(TermSessions.create(this, host.spec)) }
        area.addWindow(DesktopWindow(this, area, content, host.spec.title, host.spec.icon))
    }

    private fun openLinuxSetup() {
        area.windows.firstOrNull { it.content is LinuxSetupContent }?.let { area.activate(it); return }
        val content = LinuxSetupContent(this) { openLinuxTerminal() }
        area.addWindow(DesktopWindow(this, area, content, getString(R.string.linux_setup_title), R.drawable.ic_linux))
    }

    // ---- desktop: shortcuts, its menu, wallpaper ----

    private fun openShortcut(shortcut: Shortcut) {
        when (shortcut) {
            is Shortcut.BuiltIn -> when (shortcut.id) {
                Shortcuts.LINUX_TERMINAL -> openLinuxTerminal()
                Shortcuts.LINUX_APPS -> openLinuxApps()
                Shortcuts.FILES -> openFiles()
                Shortcuts.ANDROID_TERMINAL -> openAndroidTerminal()
                Shortcuts.SETTINGS -> openSettings()
                Shortcuts.MUSIC -> openMusic()
                else -> openAbout()
            }
            is Shortcut.Folder -> {
                val dir = File(shortcut.path)
                if (dir.isDirectory) openFiles(dir) else toast(getString(R.string.shortcut_missing, shortcut.name))
            }
            is Shortcut.LinuxProgram -> {
                if (!LinuxEnv.isInstalled(this)) return openLinuxSetup()
                // Reading the program's menu entry touches files: not on the main thread.
                Thread({
                    val app = LinuxApps.forAppId(applicationContext, shortcut.appId)
                    runOnUiThread {
                        if (app != null) launchLinuxApp(app)
                        else toast(getString(R.string.shortcut_missing, shortcut.name))
                    }
                }, "shortcut").start()
            }
        }
    }

    /** A long press or a right click on the wallpaper. */
    private fun desktopMenu(): List<MenuEntry?> {
        val items = ArrayList<MenuEntry?>()
        if (LinuxEnv.isInstalled(this)) {
            items += MenuEntry(getString(R.string.desktop_add_program), R.drawable.ic_apps) { openLinuxApps(pick = true) }
        }
        items += MenuEntry(getString(R.string.widget_add), R.drawable.ic_home, icons.addableWidgets().isNotEmpty()) { icons.showAddWidgetMenu() }
        items += MenuEntry(getString(R.string.desktop_restore_icons), R.drawable.ic_home, Shortcuts.missingBuiltIns(this).isNotEmpty()) {
            Shortcuts.restoreBuiltIns(this)
        }
        // Forget where icons were dragged: they line up in columns again.
        // Not in portrait mode: it would rewrite where the icons lie on the landscape desktop.
        if (!area.portrait) items += MenuEntry(getString(R.string.desktop_arrange_icons), R.drawable.ic_apps, Shortcuts.cells(this).isNotEmpty()) {
            Shortcuts.setCells(this, emptyMap())
        }
        items += null
        items += MenuEntry(getString(R.string.desktop_wallpaper), R.drawable.ic_camera) { openWallpapers() }
        items += MenuEntry(getString(R.string.app_settings), R.drawable.ic_settings) { openSettings() }
        return items
    }

    private fun addToDesktop(shortcut: Shortcut, name: String) {
        toast(getString(if (Shortcuts.add(this, shortcut)) R.string.shortcut_added else R.string.shortcut_exists, name))
    }

    private fun openWallpapers() {
        area.windows.firstOrNull { it.content is WallpaperContent }?.let { area.activate(it); return }
        val content = WallpaperContent(this) { pickWallpaperImage() }
        area.addWindow(DesktopWindow(this, area, content, getString(R.string.wallpaper_title), R.drawable.ic_camera))
    }

    /** Android's photo picker (no permission needed), or the document picker before Android 13. */
    private fun pickWallpaperImage() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*")
        } else {
            Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_WALLPAPER)
        } catch (_: ActivityNotFoundException) {
            toast(getString(R.string.wallpaper_failed))
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != REQUEST_WALLPAPER || resultCode != RESULT_OK || uri == null) return
        Wallpapers.setCustom(this, uri) { ok -> if (!ok) toast(getString(R.string.wallpaper_failed)) }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    /**
     * The key row shows while the on-screen keyboard types into a Linux program's window (not
     * the terminal, it has its own keys, nor HandTop's own fields), unless turned off in Settings.
     */
    private fun updateLinuxKeys() {
        val show = imeUp && LinuxKeysBar.enabled(this) && currentFocus is WaylandWindowContent
        val visibility = if (show) View.VISIBLE else View.GONE
        if (linuxKeys.visibility != visibility) linuxKeys.visibility = visibility
        area.keyboardCover = if (imeUp) (imeCover + if (show) dpi(LINUX_KEYS_DP) else 0).coerceAtLeast(0) else 0
    }

    /** A long press on the keyboard button: the screen as a touchpad, or back to touch. */
    private fun toggleTouchpad() {
        if (touchpad.isOn) touchpad.stop() else touchpad.start()
        touchpadWanted = touchpad.isOn
        taskbar.showTouchpad(touchpad.isOn)
        area.windows.forEach { (it.content as? SettingsContent)?.refreshTouchpad() }
        Toast.makeText(this, if (touchpad.isOn) R.string.touchpad_on else R.string.touchpad_off, Toast.LENGTH_LONG).show()
    }

    // ---- Linux GUI windows (WaylandServer.Host) ----

    override fun toplevelMapped(toplevel: Toplevel) = showToplevel(toplevel, restoring = false)

    /** Puts [toplevel] on the desktop; [restoring]: again, after the desktop was re-created. */
    private fun showToplevel(toplevel: Toplevel, restoring: Boolean) {
        // Read before the window is added: adding it sends the program a new state.
        val show = toplevel.showAs(restoring)
        if (area.windows.any { (it.content as? WaylandWindowContent)?.toplevel === toplevel }) return
        lateinit var window: DesktopWindow
        val control = object : WaylandWindowContent.WindowControl {
            override fun beginMove(rawX: Float, rawY: Float) = area.beginMove(window, rawX, rawY)
            override fun moveTo(rawX: Float, rawY: Float) = area.moveTo(window, rawX, rawY)
            override fun endMove(rawX: Float, rawY: Float, cancelled: Boolean) = area.endMove(window, rawX, rawY, cancelled)
            override fun beginResize(edges: Int, rawX: Float, rawY: Float) = area.beginResize(window, edges, rawX, rawY)
            override fun resizeTo(rawX: Float, rawY: Float) = area.resizeTo(window, rawX, rawY)
            override fun endResize() = area.endResize(window)
            override fun setDecorated(decorated: Boolean) {
                window.decorated = decorated
            }
            override fun setMaximized(maximized: Boolean) {
                if (maximized) area.activate(window)
                // In portrait mode the window stays full screen, whatever its own title bar asks.
                val keep = PortraitWindows.clientMaximized(window.portrait, maximized)
                if (!window.resizable) return
                val mode = if (keep) DesktopWindow.Mode.MAXIMIZED else DesktopWindow.Mode.NORMAL
                // In full screen it is the mode the window goes back to.
                if (window.mode == DesktopWindow.Mode.FULLSCREEN) window.modeBeforeFullscreen = mode else window.setMode(mode)
            }
            override fun setFullscreen(fullscreen: Boolean) {
                if (fullscreen) area.activate(window)
                area.setFullscreen(window, fullscreen)
            }
            override fun isFullscreen() = window.mode == DesktopWindow.Mode.FULLSCREEN
            override fun minimize() = area.minimize(window)
            override fun isMaximized() = window.mode == DesktopWindow.Mode.MAXIMIZED
            override fun isActive() = window.isActiveWindow
            override fun resizeContent(width: Int, height: Int) = area.resizeContent(window, width, height)
            override fun appIdChanged() = showLinuxIcon(window, toplevel)
        }
        val content = WaylandWindowContent(this, toplevel, control, popupLayer)
        window = DesktopWindow(this, area, content, toplevel.title.ifEmpty { "Linux" }, R.drawable.ic_apps)
        // Programs without server-side decorations draw their own title bar.
        window.decorated = toplevel.serverSideDecorations
        showLinuxIcon(window, toplevel)
        window.resizable = !toplevel.fixedSize
        // Size the window around what the program drew (in view pixels).
        val g = toplevel.visibleGeometry()
        val s = toplevel.pixelScale
        // A program's word list and the like (Wine maps them as untitled toplevels) must not take
        // the keyboard from the window being typed in: it opens under that window's caret.
        val keyboard = WaylandServer.get(this).seat.keyboardFocus
        val typingIn = area.windows.firstOrNull { (it.content as? WaylandWindowContent)?.toplevel?.surface === keyboard }
        window.helper = toplevel is XdgToplevel &&
            HelperWindows.isHelper(toplevel.title, keyboard?.client === toplevel.client, g.height() * s, area.height)
        // Dialogs open over the window they belong to.
        val parent = if (window.helper) typingIn else toplevel.parent?.let { p ->
            area.windows.firstOrNull { (it.content as? WaylandWindowContent)?.toplevel === p }
        }
        val caret = if (window.helper) typingIn?.let { caretOnDesktop(it) } else null
        area.addWindow(window, g.width() * s, g.height() * s, parent, caret)
        // Asked for before the window showed (a game started full screen).
        if (show.fullscreen) area.setFullscreen(window, true)
        // Asked to be maximized, or a framed window as big as the screen (Office): by the window's own rules.
        else if (show.maximized) control.setMaximized(true)
    }

    /** The caret shown in [window], in the desktop's pixels; null if it shows none. */
    private fun caretOnDesktop(window: DesktopWindow): Rect? {
        val content = window.content as? WaylandWindowContent ?: return null
        val caret = content.caretInView() ?: return null
        val at = IntArray(2)
        val origin = IntArray(2)
        content.view.getLocationInWindow(at)
        area.getLocationInWindow(origin)
        caret.offset(at[0] - origin[0], at[1] - origin[1])
        return caret
    }

    /** The program's own icon, from its menu entry (app id = desktop file id, usually). */
    private fun showLinuxIcon(window: DesktopWindow, toplevel: Toplevel) {
        val icon = LinuxApps.forAppId(this, toplevel.appId)?.let { LinuxApps.icon(it, dpi(48)) }
        if (icon != null && icon !== window.iconBitmap) window.iconBitmap = icon
        Log.d("HandTop", "linux window \"${toplevel.title}\" app id \"${toplevel.appId}\" icon ${icon != null}")
    }

    override fun toplevelUnmapped(toplevel: Toplevel) {
        area.windows.firstOrNull { (it.content as? WaylandWindowContent)?.toplevel === toplevel }
            ?.let { area.closeWindow(it) }
    }

    /** The Linux apps menu window (one at a time). */
    /** The Linux programs, full screen; with [pick], a tap puts one on the desktop. */
    private fun openLinuxApps(pick: Boolean = false) {
        startMenu?.dismiss()
        launchpad.open(pick)
    }

    /** What is behind the launchpad goes out of focus (Android 12+; before, it is only dimmed). */
    private fun blurDesktop(blur: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !Themes.current.blur) return
        val effect = if (blur) RenderEffect.createBlurEffect(dp(18f), dp(18f), Shader.TileMode.CLAMP) else null
        wallpaperView.setRenderEffect(effect)
        icons.setRenderEffect(effect)
        area.setRenderEffect(effect)
    }

    private fun launchLinuxApp(app: LinuxApp, paths: List<String> = emptyList()) {
        StartLists.recordLaunch(this, app.id) // the Start menu's "Recent"
        if (app.terminal) {
            // Terminal programs (htop, mc, vim…) get a terminal window of their own.
            val spec = LinuxEnv.commandSpec(this, LinuxApps.commandFor(app, paths)).copy(title = app.name)
            openTerminalWindow(TermSessions.create(this, spec))
        } else {
            LinuxApps.launch(this, app, paths)
        }
    }

    // ---- Windows programs ----

    /** Runs a Windows program, or offers to install Windows programs support first. */
    private fun runWindows(linuxPath: String) {
        if (!WindowsPackage.isInstalled(this)) return offerWindows()
        WindowsRun.run(this, linuxPath)
    }

    /** Windows programs support is missing: what it takes, and an install button. */
    private fun offerWindows() {
        val distro = LinuxEnv.installedDistro(this)
        // No Linux or Alpine: the settings page says why and what to do.
        if (!WindowsPackage.supports(distro) || WindowsSetup.isRunning) return openSettings(category = SettingsCategory.WINDOWS)
        showDialog(
            dialogBuilder()
                .setTitle(R.string.settings_windows_title)
                .setMessage(getString(R.string.windows_offer_text,
                    Formatter.formatShortFileSize(this, WindowsSetup.downloadBytes(DEFAULT_OPTIONS)),
                    Formatter.formatShortFileSize(this, WindowsSetup.diskBytes(DEFAULT_OPTIONS, prefixExists = false))))
                .setPositiveButton(R.string.settings_windows_install) { _, _ ->
                    WindowsSetup.install(this, DEFAULT_OPTIONS)
                    openSettings(category = SettingsCategory.WINDOWS)
                }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    /** Unpacks a disc image into a folder next to it (bsdtar, in Linux), then offers its installer. */
    private fun unpackDisc(iso: File) {
        if (!WindowsPackage.isInstalled(this)) return offerWindows()
        val target = WindowsFiles.extractTarget(iso) { it.exists() }
        val isoPath = FilePlaces.linuxPath(this, iso) ?: return
        val targetPath = FilePlaces.linuxPath(this, target) ?: return
        showDialog(
            dialogBuilder()
                .setTitle(R.string.files_unpack_disc)
                .setMessage(getString(R.string.windows_unpack_ask, target.name))
                .setPositiveButton(R.string.windows_unpack_button) { _, _ ->
                    toast(getString(R.string.windows_unpacking, iso.name))
                    val app = applicationContext
                    Thread({
                        val log = File(LinuxEnv.rootfs(app), "tmp/handtop-windows-run.log")
                        val code = try {
                            DistroCommands.run(app, log, "mkdir -p ${quote(targetPath)} && bsdtar -xf ${quote(isoPath)} -C ${quote(targetPath)}") { _, _ -> }
                        } catch (e: Exception) {
                            Log.w("HandTop", "unpacking ${iso.name} failed", e)
                            -1
                        }
                        runOnUiThread { discUnpacked(target, code) }
                    }, "windows-unpack").start()
                }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    private fun discUnpacked(target: File, code: Int) {
        if (code != 0) return toast(getString(R.string.windows_unpack_failed, code))
        val setup = WindowsFiles.setupIn(target)
        val setupPath = setup?.let { FilePlaces.linuxPath(this, it) } ?: return openFiles(target)
        showDialog(
            dialogBuilder()
                .setTitle(R.string.files_unpack_disc)
                .setMessage(getString(R.string.windows_setup_ask, setup.name))
                .setPositiveButton(R.string.files_run_windows) { _, _ -> WindowsRun.run(this, setupPath) }
                .setNeutralButton(R.string.windows_show_folder) { _, _ -> openFiles(target) }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    /** Single-quoted for sh. */
    private fun quote(text: String) = "'" + text.replace("'", "'\\''") + "'"

    /** A new file manager window (several can be open, e.g. to copy between them). */
    private fun openFiles(start: File? = null) {
        val content = FilesContent(this, object : FilesContent.Actions {
            override fun openWithLinux(app: LinuxApp, linuxPaths: List<String>) = launchLinuxApp(app, linuxPaths)
            override fun openTerminalAt(linuxPath: String) {
                openTerminalWindow(TermSessions.create(this@DesktopActivity, LinuxEnv.shellSpec(this@DesktopActivity, linuxPath)))
            }
            override fun addToDesktop(dir: File) = addToDesktop(Shortcut.Folder(dir.path, dir.name), dir.name)
            override fun playAudio(files: List<File>) {
                MusicPlayback.playFiles(this@DesktopActivity, files)
                openMusic()
            }
            override fun runWindows(linuxPath: String) = this@DesktopActivity.runWindows(linuxPath)
            override fun unpackDisc(file: File) = this@DesktopActivity.unpackDisc(file)
        }, start)
        area.addWindow(DesktopWindow(this, area, content, getString(R.string.app_files), R.drawable.ic_files))
    }

    /** The Music window: one only, raised when it is open already. */
    override fun openMusic() {
        area.windows.firstOrNull { it.content is MusicContent }?.let { area.activate(it); return }
        area.addWindow(DesktopWindow(this, area, MusicContent(this, object : MusicContent.Actions {
            override fun requestAccess(onResult: (Boolean) -> Unit) = requestMusicAccess(onResult)
            override fun openFolder(dir: File) = openFiles(dir)
        }), getString(R.string.music_title), R.drawable.ic_music))
    }

    private var musicAnswer: ((Boolean) -> Unit)? = null

    /**
     * The phone's music: Android's permission dialog, or, once Android no longer shows it (refused
     * for good), HandTop's page in Android's settings.
     */
    private fun requestMusicAccess(onResult: (Boolean) -> Unit) {
        if (MediaStoreReader.hasAccess(this)) return onResult(true)
        val permission = MediaStoreReader.permission()
        if (MusicPrefs.askedAccess(this) && !shouldShowRequestPermissionRationale(permission)) {
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            } catch (_: android.content.ActivityNotFoundException) {
                // No settings page: nothing more to offer.
            }
            return onResult(false)
        }
        musicAnswer = onResult
        requestPermissions(arrayOf(permission), REQUEST_MUSIC)
    }

    /** Opens (or brings up) Settings, on [category]'s page when given. */
    private fun openSettings(onPage: Boolean = false, category: SettingsCategory? = null) {
        area.windows.firstOrNull { it.content is SettingsContent }?.let { window ->
            area.activate(window)
            category?.let { (window.content as SettingsContent).show(it) }
            return
        }
        val settings = SettingsContent(
            this,
            openLinuxSetup = { openLinuxSetup() },
            setScale = { setInterfaceScale(it) },
            chooseTheme = { applyTheme(it) },
            openWallpapers = { openWallpapers() },
            touchpadOn = { touchpad.isOn },
            toggleTouchpad = { toggleTouchpad() },
            phoneScreen = phoneScreen,
            chooseOrientation = { chooseOrientation(it) },
            startOnPage = onPage,
        )
        category?.let { settings.show(it) }
        area.addWindow(DesktopWindow(this, area, settings, getString(R.string.app_settings), R.drawable.ic_settings))
    }

    private fun openAbout() {
        area.windows.firstOrNull { it.content is AboutContent }?.let { area.activate(it); return }
        area.addWindow(DesktopWindow(this, area, AboutContent(this), getString(R.string.app_about), R.drawable.ic_info))
    }

    private fun exitAll() {
        // "Exit" ends the music too (closing HandTop's window alone does not).
        MusicPlayback.stop(this)
        WindowsRun.stop(this)
        area.windows.toList().forEach { area.closeWindow(it) }
        TermSessions.hosts.toList().forEach { it.session.finishIfRunning(); TermSessions.remove(this, it) }
        finishAndRemoveTask()
    }

    // ---- start menu ----

    private fun toggleStartMenu() {
        launchpad.close()
        startMenu?.let { if (it.isShowing) { it.dismiss(); return } }

        val menu = StartMenu(this, object : StartMenu.Actions {
            override fun openHandTop(id: String) = openShortcut(Shortcut.BuiltIn(id))
            override fun launch(app: LinuxApp) = launchLinuxApp(app)
            override fun addToDesktop(shortcut: Shortcut, name: String) = this@DesktopActivity.addToDesktop(shortcut, name)
            override fun openSettings() = this@DesktopActivity.openSettings()
            override fun openAbout() = this@DesktopActivity.openAbout()
            override fun exitAll() = this@DesktopActivity.exitAll()
            override fun openLinuxSetup() = this@DesktopActivity.openLinuxSetup()
        })
        menu.onDismiss = {
            if (startMenu === menu.popup) {
                startMenu = null
                startMenuView = null
            }
            taskbar.showStartMenu(false)
        }

        // Open just above the taskbar, aligned with the start button, no taller than the room above it.
        // On screen coordinates: in a DeX window the window (the popup's frame) starts above the
        // desktop, at the caption, so window and desktop coordinates differ.
        val bar = IntArray(2)
        taskbar.getLocationOnScreen(bar)
        val desk = IntArray(2)
        root.getLocationOnScreen(desk)
        val visible = Rect()
        root.getWindowVisibleDisplayFrame(visible)
        val fromBottom = desk[1] + root.height - bar[1] + dpi(6)
        val room = bar[1] - maxOf(visible.top, desk[1]) - dpi(12)
        val available = if (area.portrait) StartRules.portraitHeight(room, resources.displayMetrics.heightPixels) else room
        menu.show(root, bar[0] - desk[0] + dpi(6), fromBottom, available)
        Popups.track(menu.popup)
        menu.popup.contentView.hideSystemBarsOfWindow()
        startMenu = menu.popup
        startMenuView = menu
        taskbar.showStartMenu(true)
    }

    private companion object {
        const val STATE_SETTINGS_OPEN = "settings_open"
        const val STATE_MUSIC_OPEN = "music_open"
        const val REQUEST_WALLPAPER = 2
        const val REQUEST_LOCATION = 3
        const val REQUEST_MUSIC = 4
        // 5: StorageAccess.REQUEST_CODE (no answer needed: onResume shows the new state).
        /** Height of the key row above the on-screen keyboard. */
        const val LINUX_KEYS_DP = 40

        /** The touchpad was on: it stays on when the activity is re-created. */
        var touchpadWanted = false
    }
}
