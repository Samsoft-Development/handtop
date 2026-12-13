package am.samsoft.handtop.shell

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import am.samsoft.handtop.R
import am.samsoft.handtop.audio.SoundBridge
import am.samsoft.handtop.linux.GpuDrivers
import am.samsoft.handtop.linux.LinuxEnv
import am.samsoft.handtop.linux.LinuxInstaller
import am.samsoft.handtop.linux.LinuxSetup
import am.samsoft.handtop.linux.SetupProgressView
import am.samsoft.handtop.linux.X11Display
import am.samsoft.handtop.wayland.WaylandServer
import am.samsoft.handtop.wayland.X11ScaleMode
import am.samsoft.handtop.notify.NotificationCenter
import am.samsoft.handtop.notify.Notifications
import am.samsoft.handtop.term.TermSessions
import am.samsoft.handtop.ui.Palette
import am.samsoft.handtop.ui.setThemedIcon
import am.samsoft.handtop.ui.styleListBox
import am.samsoft.handtop.ui.showDialog
import am.samsoft.handtop.ui.pushButton
import am.samsoft.handtop.ui.groupBox
import am.samsoft.handtop.ui.dialogBuilder
import am.samsoft.handtop.ui.choices
import am.samsoft.handtop.ui.bodyText
import am.samsoft.handtop.ui.OnOff
import am.samsoft.handtop.ui.ListRow
import am.samsoft.handtop.ui.UiScale
import am.samsoft.handtop.ui.dp
import am.samsoft.handtop.ui.dpi
import am.samsoft.handtop.ui.hideSystemBars
import am.samsoft.handtop.ui.roundedRect
import am.samsoft.handtop.ui.selectableBackground
import am.samsoft.handtop.ui.ThemeId
import am.samsoft.handtop.ui.Themes
import kotlin.math.roundToInt
import am.samsoft.handtop.wm.WindowContent
import am.samsoft.handtop.windows.DEFAULT_OPTIONS
import am.samsoft.handtop.windows.WindowsComponents
import am.samsoft.handtop.windows.WindowsMenu
import am.samsoft.handtop.windows.WindowsPackage
import am.samsoft.handtop.windows.WindowsPageState
import am.samsoft.handtop.windows.WindowsPrefix
import am.samsoft.handtop.windows.WindowsRun
import am.samsoft.handtop.windows.WindowsSetup
import am.samsoft.handtop.windows.WindowsSetupSource
import am.samsoft.handtop.windows.windowsPageState
import am.samsoft.handtop.windows.windowsRemovable
import android.text.format.Formatter

/** The groups of [SettingsContent], in the order the list shows them. */
enum class SettingsCategory(@param:DrawableRes val icon: Int, @param:StringRes val title: Int) {
    DISPLAY(R.drawable.ic_display, R.string.settings_cat_display),
    DESKTOP(R.drawable.ic_home, R.string.settings_cat_desktop),
    NOTIFICATIONS(R.drawable.ic_bell, R.string.settings_cat_notifications),
    LINUX(R.drawable.ic_linux, R.string.settings_cat_linux),
    WINDOWS(R.drawable.ic_windows_programs, R.string.settings_cat_windows),
    GRAPHICS(R.drawable.ic_chip, R.string.settings_cat_graphics),
    ANDROID(R.drawable.ic_phone, R.string.settings_cat_android),
}

/**
 * HandTop settings, in categories ([SettingsCategory]). A wide window shows the categories on
 * the left and the chosen one on the right; a narrow one (a phone) shows the list, then one
 * category with a way back. The last category stays chosen, also after the interface scale
 * rebuilds the desktop.
 */
@SuppressLint("ViewConstructor")
class SettingsContent(
    context: Context,
    private val openLinuxSetup: () -> Unit,
    /** Saves a new interface scale (percent) and rebuilds the desktop with it. */
    private val setScale: (Int) -> Unit,
    private val openWallpapers: () -> Unit,
    /** Whether the screen works as a touchpad now, and switching it. */
    private val touchpadOn: () -> Boolean,
    private val toggleTouchpad: () -> Unit,
    /** Saves another theme and rebuilds the desktop with it. */
    private val chooseTheme: (ThemeId) -> Unit,
    /** HandTop is on a phone's own screen: the orientation choice is shown (see [PhoneOrientation]). */
    private val phoneScreen: Boolean = false,
    /** Saves another orientation and turns HandTop now. */
    private val chooseOrientation: (OrientationChoice) -> Unit = {},
    /** Open on the last category's page even in a narrow window (back after a scale change). */
    private val startOnPage: Boolean = false,
) : LinearLayout(context), WindowContent {

    override val view: View get() = this

    private val storageStatus = TextView(context)
    private val storageButton = context.pushButton()
    private val processStatus = TextView(context)
    private val linuxStatus = TextView(context)
    private val removeButton = context.pushButton()
    private val notifyStatus = TextView(context)
    private val soundStatus = TextView(context)
    private val soundButton = context.pushButton()
    private val x11Status = TextView(context)
    private val x11ScaleRow = FrameLayout(context)
    private val orientationRow = FrameLayout(context)
    private val x11Button = context.pushButton()
    private val notifyHint = TextView(context)
    private val notifyButton = context.pushButton()
    private val gpuStatus = TextView(context)
    private val wallpaperStatus = TextView(context)
    private val touchpad = OnOff(
        context,
        checkLabel = context.getString(R.string.settings_touchpad_check),
        statusOn = context.getString(R.string.settings_touchpad_on),
        statusOff = context.getString(R.string.settings_touchpad_off),
        turnOn = context.getString(R.string.settings_gpu_turn_on),
        turnOff = context.getString(R.string.settings_gpu_turn_off),
    ) {
        toggleTouchpad()
        refreshTouchpad()
    }
    private val linuxKeys = OnOff(
        context,
        checkLabel = context.getString(R.string.settings_linux_keys_check),
        statusOn = context.getString(R.string.settings_linux_keys_on),
        statusOff = context.getString(R.string.settings_linux_keys_off),
        turnOn = context.getString(R.string.settings_gpu_turn_on),
        turnOff = context.getString(R.string.settings_gpu_turn_off),
    ) {
        LinuxKeysBar.setEnabled(context, !LinuxKeysBar.enabled(context))
        refreshTouchpad()
    }
    private val temps = OnOff(
        context,
        checkLabel = context.getString(R.string.settings_temps_check),
        statusOn = context.getString(R.string.settings_temps_on),
        statusOff = context.getString(R.string.settings_temps_off),
        turnOn = context.getString(R.string.settings_gpu_turn_on),
        turnOff = context.getString(R.string.settings_gpu_turn_off),
    ) {
        TaskbarTemperatures.setEnabled(context, !TaskbarTemperatures.enabled(context))
        refreshDesktop()
    }
    private val restoreIconsButton = context.pushButton()
    private val desktopListener: () -> Unit = { refreshDesktop() }
    private val gpuButton = context.pushButton()
    private val listener: (LinuxInstaller.State) -> Unit = { refresh() }

    // Windows programs
    private val windowsStatus = TextView(context)
    private val windowsSizes = TextView(context)
    private val windowsOptions = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var windowsChoice = DEFAULT_OPTIONS
    /** Parts to add to an installed package (none ticked at first). */
    private var windowsAddChoice = WindowsSetup.Options(fonts = false, dotnet = false, vcRuntime = false)
    private val windowsAddButton = context.pushButton()
    private val windowsInstallButton = context.pushButton()
    private val windowsProgramsButton = context.pushButton()
    private val windowsRemoveButton = context.pushButton()
    private val windowsCancelButton = context.pushButton()
    private val windowsDistroButton = context.pushButton()
    private val windowsStorageText = TextView(context)
    private val windowsStorageButton = context.pushButton()
    private var windowsStorageGroup: View? = null
    // Only when a step starts or ends: the setup reports progress several times a second.
    private var windowsKey: Any? = null
    private val windowsListener: (WindowsSetup.State) -> Unit = { state ->
        val key = Triple(state.running, state.position, state.error)
        if (key != windowsKey) {
            windowsKey = key
            refreshWindows()
        }
    }
    // Only when a step starts or ends: the setup reports progress several times a second.
    private var setupSteps: Any? = null
    private val setupListener: (LinuxSetup.State) -> Unit = { state ->
        val steps = state.running to state.steps
        if (steps != setupSteps) {
            setupSteps = steps
            refresh()
        }
    }

    // Interface scale of the screen this window is on (declared before init, which uses them).
    private val onDesktop = UiScale.isDesktop(context)
    private val currentScale = UiScale.percent(context, onDesktop)
    private val systemDpi = UiScale.systemDpi(context)

    // ---- categories ----

    private val pages = SettingsCategory.entries.associateWith { page(it) }
    private val categoryRows = HashMap<SettingsCategory, View>()
    private val sidebar = LinearLayout(context).apply {
        orientation = VERTICAL
        setPadding(dpi(8), dpi(10), dpi(8), dpi(10))
    }
    private val sidebarScroll = ScrollView(context).apply {
        styleListBox()
        addView(sidebar)
    }
    private val pageTitle = TextView(context)
    private val backBar = LinearLayout(context)
    private val pageScroll = ScrollView(context)
    private val right = LinearLayout(context).apply { orientation = VERTICAL }
    private var current = SettingsCategory.entries.getOrNull(prefs().getInt(KEY_CATEGORY, 0)) ?: SettingsCategory.DISPLAY
    /** The window is too narrow for the list and a page side by side. */
    private var narrow = false
    /** In a narrow window: a page is shown, not the list. */
    private var pageOpen = false
    private var measured = false

    init {
        orientation = HORIZONTAL
        setBackgroundColor(Palette.WINDOW_BG)

        for (category in SettingsCategory.entries) {
            val row = categoryRow(category)
            categoryRows[category] = row
            sidebar.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dpi(44)).apply { bottomMargin = dpi(2) })
        }

        // A narrow window's way back to the list: an arrow and the category's name.
        backBar.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(8), 0, dpi(14), 0)
            background = context.selectableBackground()
            contentDescription = context.getString(R.string.settings_all)
            setOnClickListener {
                pageOpen = false
                arrange()
            }
            addView(ImageView(context).apply {
                setThemedIcon(R.drawable.ic_arrow_back, Palette.TEXT)
            }, LayoutParams(dpi(36), dpi(24)))
            addView(pageTitle.apply {
                textSize = 17f
                setTextColor(Palette.TEXT)
                setPadding(dpi(6), 0, 0, 0)
            })
        }
        right.addView(backBar, LayoutParams(LayoutParams.MATCH_PARENT, dpi(48)))
        right.addView(pageScroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        // Classic: the list is a sunken box with some gray around it.
        addView(sidebarScroll, LayoutParams(dpi(SIDEBAR_DP), LayoutParams.MATCH_PARENT).apply {
            if (Themes.current.bevelled) setMargins(dpi(6), dpi(6), 0, dpi(6))
        })
        addView(right, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))

        // Display: the interface scale, what a phone screen needs most.
        pages.getValue(SettingsCategory.DISPLAY).apply {
            addView(group(R.string.settings_scale_title).apply {
                addView(body(R.string.settings_scale_text))
                addView(scaleStatus().styled())
                addView(scaleChoices(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = dpi(6) })
            })
            // Standing upright or lying on its side: on a phone's own screen only.
            if (phoneScreen) addView(group(R.string.settings_orientation_title).apply {
                addView(body(R.string.settings_orientation_text))
                showOrientation()
                addView(orientationRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = dpi(6) })
            })
            // The screen as a touchpad (also: a long press on the taskbar's keyboard button).
            addView(group(R.string.settings_touchpad_title).apply {
                addView(body(R.string.settings_touchpad_text))
                addView(touchpad)
            })
            // Keys phone keyboards lack, above the keyboard while it types into a Linux program.
            addView(group(R.string.settings_linux_keys_title).apply {
                addView(body(R.string.settings_linux_keys_text))
                addView(linuxKeys)
            })
        }

        // Desktop: wallpaper and HandTop's own shortcuts, and the theme.
        pages.getValue(SettingsCategory.DESKTOP).apply {
            addView(context.groupBox(null).apply {
                addView(body(R.string.settings_desktop_text))
                addView(wallpaperStatus.styled())
                addView(LinearLayout(context).apply {
                    orientation = HORIZONTAL
                    addView(context.pushButton(context.getString(R.string.desktop_wallpaper)) { openWallpapers() })
                    addView(restoreIconsButton.apply {
                        setText(R.string.desktop_restore_icons)
                        setOnClickListener { Shortcuts.restoreBuiltIns(context) }
                    }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = dpi(6) })
                }, wrap())
            })
            // The look of the whole shell; switching rebuilds the desktop, as a scale change does.
            addView(group(R.string.settings_theme_title).apply {
                addView(body(R.string.settings_theme_text))
                addView(themeChoices(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = dpi(6) })
            })
            // The taskbar picks the change up at once (it listens to the setting).
            addView(group(R.string.settings_temps_title).apply {
                addView(body(R.string.settings_temps_text))
                addView(temps)
            })
        }

        // Notifications on the taskbar (HandTop hides Android's status bar).
        pages.getValue(SettingsCategory.NOTIFICATIONS).apply {
            addView(context.groupBox(null).apply {
                addView(body(R.string.settings_notif_text))
                addView(notifyStatus.styled())
                notifyHint.apply {
                    setText(R.string.notif_access_restricted)
                    textSize = 12f
                    setTextColor(Palette.TEXT_DIM)
                    setPadding(0, 0, 0, dpi(4))
                }
                addView(notifyHint)
                notifyButton.setText(R.string.notif_access_open)
                notifyButton.setOnClickListener { NotificationCenter.openAccessSettings(context) }
                addView(notifyButton, wrap())
            })
        }

        // Linux: the system itself, and the phone's storage inside it.
        pages.getValue(SettingsCategory.LINUX).apply {
            addView(group(R.string.settings_linux_title).apply {
                addView(linuxStatus.styled())
                addView(context.pushButton(context.getString(R.string.settings_linux_manage)) { openLinuxSetup() }, wrap())
                removeButton.setText(R.string.settings_linux_remove)
                removeButton.setOnClickListener { confirmRemove() }
                addView(removeButton, wrap().apply { topMargin = dpi(4) })
            })
            addView(group(R.string.settings_storage_title).apply {
                addView(body(R.string.settings_storage_text))
                addView(storageStatus.styled())
                storageButton.setText(R.string.settings_storage_grant)
                storageButton.setOnClickListener { LinuxEnv.requestStorageAccess(context) }
                addView(storageButton, wrap())
            })
        }

        // Windows programs: HandTop's box64 + Wine package inside Linux.
        pages.getValue(SettingsCategory.WINDOWS).apply {
            addView(group(R.string.settings_windows_title).apply {
                addView(body(R.string.settings_windows_text))
                addView(windowsStatus.styled())
                addView(windowsSizes.styled())
                addView(windowsOptions)
                windowsInstallButton.setOnClickListener { installWindows() }
                addView(windowsInstallButton, wrap())
                windowsAddButton.setText(R.string.settings_windows_add)
                windowsAddButton.setOnClickListener {
                    WindowsSetup.addParts(context, windowsAddChoice)
                    windowsAddChoice = WindowsSetup.Options(fonts = false, dotnet = false, vcRuntime = false)
                    refreshWindows()
                }
                addView(windowsAddButton, wrap())
                windowsCancelButton.setText(R.string.settings_windows_cancel)
                windowsCancelButton.setOnClickListener {
                    WindowsSetup.cancel(context)
                    refreshWindows()
                }
                addView(windowsCancelButton, wrap())
                windowsProgramsButton.setText(R.string.settings_windows_programs)
                windowsProgramsButton.setOnClickListener { WindowsRun.builtin(context, "uninstaller") }
                addView(windowsProgramsButton, wrap())
                windowsRemoveButton.setText(R.string.settings_windows_remove)
                windowsRemoveButton.setOnClickListener { confirmWindowsRemove() }
                addView(windowsRemoveButton, wrap().apply { topMargin = dpi(4) })
                windowsDistroButton.setText(R.string.settings_windows_change_distro)
                windowsDistroButton.setOnClickListener { openLinuxSetup() }
                addView(windowsDistroButton, wrap())
            })
            addView(SetupProgressView(context, WindowsSetupSource), LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dpi(8); bottomMargin = dpi(8) })
            addView(group(R.string.settings_storage_title).also { windowsStorageGroup = it }.apply {
                windowsStorageText.setText(R.string.settings_windows_storage)
                addView(windowsStorageText.styled())
                windowsStorageButton.setText(R.string.settings_storage_grant)
                windowsStorageButton.setOnClickListener { LinuxEnv.requestStorageAccess(context) }
                addView(windowsStorageButton, wrap())
            })
        }

        // Graphics and sound of Linux programs: the GPU (Adreno), X11 through Xwayland, sound.
        pages.getValue(SettingsCategory.GRAPHICS).apply {
            addView(group(R.string.settings_gpu_title).apply {
                addView(body(R.string.settings_gpu_text))
                addView(gpuStatus.styled())
                gpuButton.setOnClickListener { gpuButtonClicked() }
                addView(gpuButton, wrap())
            })
            addView(group(R.string.settings_x11_title).apply {
                addView(body(R.string.settings_x11_text))
                addView(x11Status.styled())
                x11Button.setText(R.string.settings_x11_install)
                x11Button.setOnClickListener { LinuxSetup.start(context) }
                addView(x11Button, wrap())
                addView(body(R.string.settings_x11_scale_text))
                addView(x11ScaleChoices(), LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dpi(6) })
            })
            addView(group(R.string.settings_sound_title).apply {
                addView(body(R.string.settings_sound_text))
                addView(soundStatus.styled())
                soundButton.setText(R.string.settings_sound_install)
                soundButton.setOnClickListener { LinuxSetup.start(context) }
                addView(soundButton, wrap())
            })
        }

        // Android: its limit on background processes (Android 12+).
        pages.getValue(SettingsCategory.ANDROID).apply {
            addView(group(R.string.settings_processes_title).apply {
                addView(body(R.string.settings_processes_text))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    addView(processStatus.styled())
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        addView(body(R.string.settings_processes_how_14))
                        addView(context.pushButton(context.getString(R.string.settings_processes_open)) { openDeveloperOptions() }, wrap())
                    } else {
                        addView(body(R.string.settings_processes_how_12))
                        addView(TextView(context).apply {
                            text = ADB_COMMAND
                            typeface = android.graphics.Typeface.MONOSPACE
                            setTextColor(Palette.TEXT)
                            setTextIsSelectable(true)
                            setPadding(0, dpi(4), 0, dpi(4))
                        })
                    }
                } else {
                    addView(body(R.string.settings_processes_none).apply { setTextColor(Palette.TEXT) })
                }
            })
        }

        show(current)
        LinuxInstaller.addListener(listener)
        LinuxSetup.addListener(setupListener)
        WindowsSetup.addListener(windowsListener)
        Wallpapers.addListener(desktopListener)
        Shortcuts.addListener(desktopListener)
        refresh()
    }

    /** Shows [category] (and, in a narrow window, its page instead of the list). */
    fun show(category: SettingsCategory) {
        current = category
        prefs().edit().putInt(KEY_CATEGORY, category.ordinal).apply()
        pageScroll.removeAllViews()
        pageScroll.addView(pages.getValue(category))
        pageScroll.scrollTo(0, 0)
        pageTitle.setText(category.title)
        // Programs installed or removed meanwhile show in Start without a reinstall.
        if (category == SettingsCategory.WINDOWS) {
            // What is in the prefix may have changed since (parts, programs).
            refreshWindows()
            if (WindowsPackage.isInstalled(context) && !WindowsSetup.isRunning) WindowsMenu.syncLater(context)
        }
        categoryRows.forEach { (c, row) -> styleRow(row, c == category) }
        pageOpen = true
        arrange()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val now = w < dpi(NARROW_DP)
        // Opened in a narrow window: the list first, so the categories are seen.
        if (!measured && now && !startOnPage) pageOpen = false
        measured = true
        if (now != narrow || !pageOpen) {
            narrow = now
            post { arrange() }
        }
    }

    /** List and page side by side, or one of them, as the width allows. */
    private fun arrange() {
        val showList = !narrow || !pageOpen
        val showPage = !narrow || pageOpen
        sidebarScroll.visibility = if (showList) VISIBLE else GONE
        right.visibility = if (showPage) VISIBLE else GONE
        backBar.visibility = if (narrow) VISIBLE else GONE
        sidebarScroll.layoutParams = (sidebarScroll.layoutParams as LayoutParams).apply {
            width = if (narrow) 0 else dpi(SIDEBAR_DP)
            weight = if (narrow) 1f else 0f
        }
        // In the list of a narrow window nothing is "current": every row leads to a page.
        categoryRows.forEach { (c, row) -> styleRow(row, !narrow && c == current) }
        // A narrow window names the page in its bar already.
        pages.values.forEach { it.getChildAt(0).visibility = if (narrow) GONE else VISIBLE }
    }

    private fun categoryRow(category: SettingsCategory): View =
        ListRow(context, category.icon, context.getString(category.title)).apply { setOnClickListener { show(category) } }

    private fun styleRow(row: View, chosen: Boolean) = (row as ListRow).setChosen(chosen)

    /** A category's page: its title, then what the init puts in. */
    private fun page(category: SettingsCategory) = LinearLayout(context).apply {
        orientation = VERTICAL
        setPadding(dpi(22), dpi(14), dpi(22), dpi(20))
        addView(TextView(context).apply {
            setText(category.title)
            textSize = 21f
            setTextColor(Palette.TEXT)
            setPadding(0, 0, 0, dpi(6))
        })
    }

    private fun prefs() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Called when the window is activated and when HandTop comes back from Settings. */
    override fun onActivated() = refresh()

    override fun onClosed() = stopListening()

    override fun onDesktopDestroyed() = stopListening()

    private fun stopListening() {
        LinuxInstaller.removeListener(listener)
        LinuxSetup.removeListener(setupListener)
        WindowsSetup.removeListener(windowsListener)
        Wallpapers.removeListener(desktopListener)
        Shortcuts.removeListener(desktopListener)
    }

    fun refresh() {
        val linux = LinuxEnv.isInstalled(context)
        val sound = linux && SoundBridge.isAvailable(context)
        if (sound) SoundBridge.ensureRunning(context)
        soundStatus.setText(
            when {
                !linux -> R.string.apps_not_installed
                !sound && LinuxSetup.isPending(LinuxSetup.Step.SOUND) -> R.string.settings_setup_pending
                !sound -> R.string.settings_sound_missing
                SoundBridge.isRunning -> R.string.settings_sound_on
                else -> R.string.settings_sound_off
            },
        )
        soundButton.visibility = if (linux && !sound && !LinuxSetup.isRunning) View.VISIBLE else View.GONE
        val x11 = linux && X11Display.isInstalled(context)
        if (x11) X11Display.ensureRunning(context)
        x11Status.setText(
            when {
                !linux -> R.string.apps_not_installed
                !x11 && LinuxSetup.isPending(LinuxSetup.Step.X11) -> R.string.settings_setup_pending
                !x11 -> R.string.settings_x11_missing
                X11Display.isReady(context) -> R.string.settings_x11_on
                else -> R.string.settings_x11_off
            },
        )
        x11Button.visibility = if (linux && !x11 && !LinuxSetup.isRunning) View.VISIBLE else View.GONE
        refreshGpu()
        refreshDesktop()
        refreshTouchpad()
        val notifications = Notifications.isAccessGranted(context)
        notifyStatus.setText(if (notifications) R.string.notif_access_granted else R.string.notif_access_denied)
        notifyHint.visibility = if (notifications) View.GONE else View.VISIBLE
        notifyButton.visibility = if (notifications) View.GONE else View.VISIBLE
        val storage = LinuxEnv.hasStorageAccess(context)
        storageStatus.setText(if (storage) R.string.settings_storage_granted else R.string.settings_storage_denied)
        storageButton.visibility = if (storage) View.GONE else View.VISIBLE

        processStatus.setText(
            when (phantomMonitoring()) {
                true -> R.string.settings_processes_on
                false -> R.string.settings_processes_off
                null -> R.string.settings_processes_unknown
            }
        )

        val distro = LinuxEnv.installedDistro(context)
        val openTerminals = TermSessions.linuxSessionCount()
        linuxStatus.text = when {
            LinuxInstaller.isRunning || LinuxSetup.isRunning -> context.getString(R.string.settings_linux_busy)
            distro == null -> context.getString(R.string.settings_linux_none)
            else -> context.getString(R.string.linux_installed, distro.title)
        }
        removeButton.visibility = if (distro != null) View.VISIBLE else View.GONE
        removeButton.isEnabled = distro != null && openTerminals == 0 && !LinuxInstaller.isRunning && !LinuxSetup.isRunning && !WindowsSetup.isRunning
        refreshWindows()
    }

    fun refreshTouchpad() {
        touchpad.set(touchpadOn())
        linuxKeys.set(LinuxKeysBar.enabled(context))
    }

    private fun refreshDesktop() {
        wallpaperStatus.text = context.getString(R.string.settings_wallpaper_current, Wallpapers.name(context, Wallpapers.current(context)))
        restoreIconsButton.visibility = if (Shortcuts.missingBuiltIns(context).isNotEmpty()) View.VISIBLE else View.GONE
        temps.set(TaskbarTemperatures.enabled(context))
    }

    /** What the GPU section says and offers: install progress, on/off, or why it does not apply. */
    private fun refreshGpu() {
        val linux = LinuxEnv.isInstalled(context)
        var button: Int? = null
        gpuStatus.text = when {
            !GpuDrivers.hasAdreno() -> context.getString(R.string.settings_gpu_no_adreno)
            !linux -> context.getString(R.string.apps_not_installed)
            !GpuDrivers.fitsDistro(context) -> context.getString(R.string.settings_gpu_distro)
            GpuDrivers.version(context) == null -> context.getString(R.string.settings_gpu_not_in_build)
            LinuxSetup.isPending(LinuxSetup.Step.GPU) -> context.getString(R.string.settings_setup_pending)
            !GpuDrivers.isEnabled(context) -> {
                button = R.string.settings_gpu_turn_on
                context.getString(R.string.settings_gpu_off)
            }
            GpuDrivers.isActive(context) -> {
                button = R.string.settings_gpu_turn_off
                context.getString(
                    R.string.settings_gpu_on,
                    GpuDrivers.gpuName(),
                    GpuDrivers.version(context)?.substringBefore('-') ?: "",
                )
            }
            LinuxSetup.hasFailed(LinuxSetup.Step.GPU) -> {
                button = R.string.settings_gpu_retry
                context.getString(R.string.settings_gpu_failed, LinuxSetup.state.error ?: "")
            }
            else -> {
                button = R.string.settings_gpu_install
                context.getString(R.string.settings_gpu_missing)
            }
        }
        gpuButton.visibility = if (button != null) View.VISIBLE else View.GONE
        button?.let { gpuButton.setText(it) }
    }

    private fun gpuButtonClicked() {
        when {
            !GpuDrivers.isEnabled(context) -> GpuDrivers.setEnabled(context, true)
            GpuDrivers.isActive(context) -> GpuDrivers.setEnabled(context, false)
            else -> LinuxSetup.start(context)
        }
        refreshGpu()
    }

    /** Whether Android limits child processes; null when it can't be read (Android 12–13, or denied). */
    private fun phantomMonitoring(): Boolean? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        return try {
            Settings.Global.getString(context.contentResolver, PHANTOM_SETTING) != "false"
        } catch (_: SecurityException) {
            null
        }
    }

    private fun openDeveloperOptions() {
        try {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            // Developer options are off: "About phone" is where they get enabled.
            context.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
        }
    }

    // ---- Windows programs ----

    private fun refreshWindows() {
        val distro = LinuxEnv.installedDistro(context)
        val installed = if (distro != null) WindowsPackage.installedVersion(LinuxEnv.rootfs(context)) else null
        val page = windowsPageState(distro, WindowsSetup.isRunning, installed)
        val setup = WindowsSetup.state
        windowsStatus.text = when (page) {
            WindowsPageState.NO_LINUX -> context.getString(R.string.settings_windows_no_linux)
            WindowsPageState.UNSUPPORTED -> context.getString(R.string.settings_windows_unsupported, distro?.title ?: "")
            WindowsPageState.INSTALLING -> context.getString(if (setup.removing) R.string.settings_windows_removing else R.string.settings_windows_busy)
            // A refusal before any step (not enough space) has no progress view to show it.
            WindowsPageState.NOT_INSTALLED -> if (setup.steps.isEmpty()) setup.error ?: "" else ""
            WindowsPageState.INSTALLED -> installed?.split('-')?.let { context.getString(R.string.settings_windows_installed, it[0], it.getOrElse(1) { "" }) } ?: ""
            // A refused update (not enough space) has no progress view to show it either.
            WindowsPageState.UPDATE -> if (setup.steps.isEmpty() && setup.error != null) setup.error
                else context.getString(R.string.settings_windows_update, size(WindowsPackage.DOWNLOAD_BYTES))
        }
        windowsStatus.visibility = if (windowsStatus.text.isNullOrEmpty()) View.GONE else View.VISIBLE

        val choosing = page == WindowsPageState.NOT_INSTALLED
        // Parts not in the installed package yet can be added on demand.
        val missing = if (page == WindowsPageState.INSTALLED) {
            WindowsComponents.Component.entries.toSet() - WindowsComponents.installed(LinuxEnv.rootfs(context))
        } else emptySet()
        val adding = missing.isNotEmpty()
        windowsSizes.visibility = if (choosing || adding) View.VISIBLE else View.GONE
        windowsOptions.visibility = if (choosing || adding) View.VISIBLE else View.GONE
        if (choosing) renderWindowsChoice() else if (adding) renderWindowsAdd(missing)
        windowsAddButton.visibility = if (adding) View.VISIBLE else View.GONE
        windowsAddButton.isEnabled = WindowsSetup.addSteps(windowsAddChoice).size > 1 && !LinuxInstaller.isRunning && !LinuxSetup.isRunning
        windowsInstallButton.visibility = if (choosing || page == WindowsPageState.UPDATE) View.VISIBLE else View.GONE
        windowsInstallButton.setText(if (page == WindowsPageState.UPDATE) R.string.settings_windows_update_button else R.string.settings_windows_install)
        windowsInstallButton.isEnabled = !LinuxInstaller.isRunning && !LinuxSetup.isRunning
        val present = page == WindowsPageState.INSTALLED || page == WindowsPageState.UPDATE
        windowsProgramsButton.visibility = if (present) View.VISIBLE else View.GONE
        val unpacked = if (distro != null) WindowsPackage.packageVersion(LinuxEnv.rootfs(context)) else null
        windowsRemoveButton.visibility = if (windowsRemovable(page, unpacked)) View.VISIBLE else View.GONE
        windowsCancelButton.visibility = if (page == WindowsPageState.INSTALLING && WindowsSetup.canCancel) View.VISIBLE else View.GONE
        windowsDistroButton.visibility = if (page == WindowsPageState.UNSUPPORTED) View.VISIBLE else View.GONE
        val storage = present && !LinuxEnv.hasStorageAccess(context)
        windowsStorageGroup?.visibility = if (storage) View.VISIBLE else View.GONE
    }

    /** The sizes and the optional parts' checkboxes (the sizes follow the checks). */
    private fun renderWindowsChoice() {
        val prefixExists = File(LinuxEnv.rootfs(context), "${WindowsPrefix.DIR}/system.reg").isFile
        val download = WindowsSetup.downloadBytes(windowsChoice)
        val taken = WindowsSetup.diskBytes(windowsChoice, prefixExists)
        windowsSizes.text = context.getString(R.string.settings_windows_sizes, size(download), size(taken))
        renderWindowsChecks(windowsChoice, WindowsComponents.Component.entries.toSet()) {
            windowsChoice = it
            renderWindowsChoice()
        }
    }

    /** The parts an installed package lacks, to add on demand (none ticked at first). */
    private fun renderWindowsAdd(missing: Set<WindowsComponents.Component>) {
        val parts = WindowsSetup.addSteps(windowsAddChoice).mapNotNull { WindowsComponents.of(it) }
        windowsSizes.text = if (parts.isEmpty()) context.getString(R.string.settings_windows_add_hint)
            else context.getString(R.string.settings_windows_sizes,
                size(parts.sumOf { WindowsComponents.bytes(it) }), size(parts.sumOf { 4 * WindowsComponents.bytes(it) }))
        renderWindowsChecks(windowsAddChoice, missing) {
            windowsAddChoice = it
            renderWindowsAdd(missing)
            windowsAddButton.isEnabled = WindowsSetup.addSteps(it).size > 1
        }
    }

    /** A checkbox for each part in [shown]; [changed] gets the new choice. */
    private fun renderWindowsChecks(
        choice: WindowsSetup.Options,
        shown: Set<WindowsComponents.Component>,
        changed: (WindowsSetup.Options) -> Unit,
    ) {
        windowsOptions.removeAllViews()
        fun check(text: Int, component: WindowsComponents.Component, on: Boolean, toggled: WindowsSetup.Options) {
            if (component !in shown) return
            windowsOptions.addView(TextView(context).apply {
                this.text = (if (on) "☑  " else "☐  ") + context.getString(text, size(WindowsComponents.bytes(component)))
                textSize = 14f
                setTextColor(Palette.TEXT)
                minHeight = dpi(36)
                gravity = Gravity.CENTER_VERTICAL
                background = context.selectableBackground()
                setOnClickListener { changed(toggled) }
            })
        }
        check(R.string.settings_windows_fonts, WindowsComponents.Component.FONTS, choice.fonts, choice.copy(fonts = !choice.fonts))
        check(R.string.settings_windows_dotnet, WindowsComponents.Component.DOTNET, choice.dotnet, choice.copy(dotnet = !choice.dotnet))
        check(R.string.settings_windows_vcruntime, WindowsComponents.Component.VCRUNTIME, choice.vcRuntime, choice.copy(vcRuntime = !choice.vcRuntime))
    }

    private fun installWindows() {
        val installed = WindowsPackage.installedVersion(LinuxEnv.rootfs(context))
        // An update replaces the package only: what was added to the Windows computer stays.
        val options = if (installed != null) WindowsSetup.Options(fonts = false, dotnet = false, vcRuntime = false) else windowsChoice
        WindowsSetup.install(context, options)
        refreshWindows()
    }

    private fun confirmWindowsRemove() {
        // Windows folders that are real folders on drive C: (no phone access, or they had files
        // before the links): «Remove everything» deletes them, so the dialog names them.
        val inside = if (LinuxEnv.isInstalled(context)) WindowsPrefix.foldersWithFiles(LinuxEnv.rootfs(context)) else emptyList()
        val message = context.getString(R.string.settings_windows_remove_text) +
            if (inside.isEmpty()) "" else "\n\n" + context.getString(R.string.settings_windows_remove_files, inside.joinToString(", "))
        showDialog(
            context.dialogBuilder()
                .setTitle(R.string.settings_windows_remove_title)
                .setMessage(message)
                .setPositiveButton(R.string.settings_windows_remove_all) { _, _ -> WindowsSetup.uninstall(context, keepPrograms = false) }
                .setNeutralButton(R.string.settings_windows_keep) { _, _ -> WindowsSetup.uninstall(context, keepPrograms = true) }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    private fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)

    private fun confirmRemove() {
        val distro = LinuxEnv.installedDistro(context) ?: return
        showDialog(
            context.dialogBuilder()
                .setTitle(R.string.settings_linux_remove)
                .setMessage(context.getString(R.string.settings_linux_remove_confirm, distro.title))
                .setPositiveButton(R.string.settings_linux_remove) { _, _ -> LinuxInstaller.uninstall(context) }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    // ---- interface scale ----

    private fun scaleStatus() = TextView(context).apply {
        val dpi = UiScale.scaledDpi(systemDpi, currentScale)
        text = context.getString(
            R.string.settings_scale_status,
            context.getString(if (onDesktop) R.string.settings_scale_desktop else R.string.settings_scale_phone),
            currentScale,
            UiScale.waylandScale(dpi / 160f),
        )
    }

    /** One choice per scale: the percent and the screen size it gives, in points. */
    private fun scaleChoices(): View {
        val metrics = context.resources.displayMetrics
        val choices = UiScale.CHOICES.toList()
        return context.choices(
            labels = choices.map { context.getString(R.string.status_percent, it) },
            sublabels = choices.map { percent ->
                val points = 160f / UiScale.scaledDpi(systemDpi, percent)
                context.getString(
                    R.string.settings_scale_size,
                    (metrics.widthPixels * points).roundToInt(),
                    (metrics.heightPixels * points).roundToInt(),
                )
            },
            selected = choices.indexOf(currentScale),
        ) { setScale(choices[it]) }
    }

    private fun themeChoices(): View {
        val themes = listOf(
            ThemeId.MODERN to R.string.theme_modern,
            ThemeId.CLASSIC to R.string.theme_classic,
            ThemeId.SOFT to R.string.theme_soft,
            ThemeId.GLOSSY to R.string.theme_glossy,
        )
        return context.choices(
            labels = themes.map { context.getString(it.second) },
            sublabels = null,
            selected = themes.indexOfFirst { it.first == Themes.current.id },
        ) { chooseTheme(themes[it].first) }
    }

    /** Landscape, portrait or automatic on the phone's screen; the row shows the new choice at once. */
    private fun showOrientation() {
        val options = listOf(
            OrientationChoice.LANDSCAPE to R.string.settings_orientation_landscape,
            OrientationChoice.PORTRAIT to R.string.settings_orientation_portrait,
            OrientationChoice.AUTO to R.string.settings_orientation_auto,
        )
        orientationRow.removeAllViews()
        orientationRow.addView(context.choices(
            labels = options.map { context.getString(it.second) },
            sublabels = null,
            selected = options.indexOfFirst { it.first == PhoneOrientation.choice(context) },
        ) {
            chooseOrientation(options[it].first)
            showOrientation()
        })
    }

    /** Sharp X11 programs (they scale themselves) or scaled by HandTop; see [X11ScaleMode]. */
    private fun x11ScaleChoices(): View {
        showX11Scale()
        return x11ScaleRow
    }

    private fun showX11Scale() {
        val modes = listOf(
            Triple(X11ScaleMode.SHARP, R.string.settings_x11_sharp, R.string.settings_x11_sharp_sub),
            Triple(X11ScaleMode.SCALED, R.string.settings_x11_scaled, R.string.settings_x11_scaled_sub),
        )
        x11ScaleRow.removeAllViews()
        x11ScaleRow.addView(context.choices(
            labels = modes.map { context.getString(it.second) },
            sublabels = modes.map { context.getString(it.third) },
            selected = modes.indexOfFirst { it.first == X11Display.mode(context) },
        ) { chooseX11Scale(modes[it].first) })
    }

    /** X11 restarts for the new mode; open X11 programs would close, so that is asked first. */
    private fun chooseX11Scale(mode: X11ScaleMode) {
        val open = WaylandServer.get(context).xwm?.toplevels()?.size ?: 0
        if (open == 0) {
            X11Display.setMode(context, mode)
            showX11Scale()
            return
        }
        showDialog(
            context.dialogBuilder()
                .setTitle(R.string.settings_x11_restart_title)
                .setMessage(context.resources.getQuantityString(R.plurals.settings_x11_restart_text, open, open))
                .setPositiveButton(R.string.settings_x11_restart) { _, _ ->
                    X11Display.setMode(context, mode)
                    showX11Scale()
                }
                .setNegativeButton(android.R.string.cancel) { _, _ -> showX11Scale() },
        )
    }

    private fun group(title: Int) = context.groupBox(context.getString(title))

    private fun body(text: Int) = context.bodyText(context.getString(text))

    private fun TextView.styled() = apply {
        textSize = 14f
        setTextColor(Palette.TEXT)
        setPadding(0, dpi(2), 0, dpi(4))
    }

    private fun wrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
    )

    companion object {
        const val PREFS = "settings"
        const val KEY_CATEGORY = "category"
        /** Narrower than this, the list and a page take turns. */
        const val NARROW_DP = 560
        const val SIDEBAR_DP = 210

        /** Set to "false" by Developer options → "Disable child process restrictions" (Android 14+). */
        const val PHANTOM_SETTING = "settings_enable_monitor_phantom_procs"
        const val ADB_COMMAND = "adb shell device_config put activity_manager max_phantom_processes 2147483647"
    }
}
