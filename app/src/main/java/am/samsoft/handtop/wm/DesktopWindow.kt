package am.samsoft.handtop.wm

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.view.GestureDetector
import android.view.DragEvent
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import kotlin.math.hypot
import am.samsoft.handtop.R
import am.samsoft.handtop.files.FileDrag
import am.samsoft.handtop.wayland.ProgramDrag
import am.samsoft.handtop.ui.Palette
import am.samsoft.handtop.ui.Themes
import am.samsoft.handtop.ui.dp
import am.samsoft.handtop.ui.dpi
import am.samsoft.handtop.ui.selectableBackground
import am.samsoft.handtop.ui.ThemeColors
import am.samsoft.handtop.ui.setGlyph
import am.samsoft.handtop.ui.setThemedIcon

/**
 * A desktop window: frame + title bar (icon, title, minimize / maximize / close) + content.
 * Geometry and z-order are owned by [DesktopArea]; this class handles its own gestures
 * (dragging by the title bar, resizing by the frame edges) and forwards them to the area.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class DesktopWindow(
    context: Context,
    private val area: DesktopArea,
    val content: WindowContent,
    title: CharSequence,
    @param:DrawableRes val iconRes: Int,
) : LinearLayout(context), WindowHost {

    /** FULLSCREEN: a program's own full screen (a game): no title bar or frame, over the taskbar's place too. */
    enum class Mode { NORMAL, MAXIMIZED, SNAP_LEFT, SNAP_RIGHT, FULLSCREEN }

    companion object {
        const val EDGE_LEFT = 1
        const val EDGE_TOP = 2
        const val EDGE_RIGHT = 4
        const val EDGE_BOTTOM = 8
        private const val TITLE_HEIGHT_DP = 36
    }

    var mode = Mode.NORMAL
        private set

    /** The mode a FULLSCREEN window goes back to. */
    var modeBeforeFullscreen = Mode.NORMAL
    var minimized = false
        internal set

    /** Floating ("restored") geometry in [DesktopArea] coordinates. */
    val bounds = Rect()

    var title: CharSequence = title
        private set

    /** A picture icon (a Linux app's own) instead of [iconRes]; shown in the title and taskbar. */
    var iconBitmap: android.graphics.Bitmap? = null
        set(value) {
            field = value
            if (value != null) iconView.setImageBitmap(value) else iconView.setThemedIcon(iconRes)
            area.notifyWindowsChanged()
        }

    var isActiveWindow = false
        set(value) {
            field = value
            applyStyle()
        }

    private val border = dpi(3)
    private val titleBar = LinearLayout(context)
    private val iconView = ImageView(context)
    private val titleView = TextView(context)
    private val maximizeButton: ImageButton
    private var resizeEdges = 0

    init {
        orientation = VERTICAL
        clipToOutline = true
        // The window itself can hold focus when its content has no focusable views.
        isFocusable = true
        isFocusableInTouchMode = true
        defaultFocusHighlightEnabled = false // no white veil over the window after a key
        descendantFocusability = FOCUS_AFTER_DESCENDANTS
        // Files dropped on a window that does not take them stay out of the desktop below; the
        // drop itself fails (a Linux program that dragged them hears it was cancelled).
        setOnDragListener { _, e ->
            (e.localState is FileDrag || e.localState is ProgramDrag) && e.action != DragEvent.ACTION_DROP
        }

        titleBar.orientation = HORIZONTAL
        titleBar.gravity = Gravity.CENTER_VERTICAL

        iconView.setThemedIcon(iconRes)
        titleBar.addView(iconView, LayoutParams(dpi(18), dpi(18)).apply {
            marginStart = dpi(10)
            marginEnd = dpi(8)
        })

        titleView.text = title
        titleView.textSize = 13f
        if (Themes.current.titleBold) titleView.setTypeface(titleView.typeface, Typeface.BOLD)
        if (Themes.current.titleCentered) titleView.gravity = Gravity.CENTER
        titleView.isSingleLine = true
        titleView.ellipsize = TextUtils.TruncateAt.END
        titleBar.addView(titleView, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

        for (action in content.titleActions) {
            val button = makeButton(action.icon, action.label, false) { action.onClick() }
            val refresh = { button.background = Themes.current.titleButton(context, close = false, checked = action.checked) }
            action.onChange = refresh
            refresh()
            titleBar.addView(button)
        }
        titleBar.addView(makeButton(R.drawable.ic_win_minimize, R.string.action_minimize, false) {
            area.minimize(this)
        })
        maximizeButton = makeButton(R.drawable.ic_win_maximize, R.string.action_maximize, false) {
            area.toggleMaximize(this)
        }
        titleBar.addView(maximizeButton)
        titleBar.addView(makeButton(R.drawable.ic_win_close, R.string.action_close, true) { requestClose() })

        addView(titleBar, LayoutParams(LayoutParams.MATCH_PARENT, dpi(TITLE_HEIGHT_DP)))
        addView(content.view, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        setupTitleBarGestures()
        applyStyle()
        content.attach(this)
    }

    // ---- WindowHost ----

    override fun setTitle(title: CharSequence) {
        this.title = title
        titleView.text = title
        area.notifyWindowsChanged()
    }

    override fun close() = area.closeWindow(this)

    /** Close button / Alt+F4: the content may intercept it (see [WindowContent.onCloseRequest]). */
    fun requestClose() {
        if (!content.onCloseRequest()) close()
    }

    /** Outer window size for a content area of [contentWidth] x [contentHeight] pixels. */
    fun frameSizeFor(contentWidth: Int, contentHeight: Int): Pair<Int, Int> {
        val title = if (decorated) dpi(TITLE_HEIGHT_DP) else 0
        return (contentWidth + 2 * border) to (contentHeight + title + 2 * border)
    }

    /**
     * Whether HandTop draws the title bar. Off for programs that draw their own
     * (client-side decorations); the thin frame stays for resizing.
     */
    var decorated = true
        set(value) {
            if (field == value) return
            field = value
            titleBar.visibility = if (value && mode != Mode.FULLSCREEN) VISIBLE else GONE
            area.requestLayout()
        }

    /**
     * Off for fixed-size windows (dialogs): no resizing by the frame, no maximizing.
     */
    var resizable = true
        set(value) {
            field = value
            maximizeButton.visibility = if (value && !portrait) VISIBLE else GONE
            if (!value && mode != Mode.NORMAL && mode != Mode.FULLSCREEN) setMode(Mode.NORMAL)
        }

    /** A dialog (over a parent, or of a fixed size): it stays floating, even in portrait mode. */
    var isDialog = false

    /** The window a dialog belongs to: after a turn the dialog is centred over it again. */
    var dialogParent: DesktopWindow? = null

    /**
     * A program's small helper beside the window being typed in (see [HelperWindows]): opens
     * without taking the keyboard and has no taskbar button. A click still activates it.
     */
    var helper = false
        set(value) {
            field = value
            applyStyle()
        }

    /**
     * Portrait mode on a phone's screen (not for dialogs): the window stays full screen — no
     * maximize button, no moving by the title, no double tap to restore.
     */
    var portrait = false
        set(value) {
            field = value
            maximizeButton.visibility = if (resizable && !value) VISIBLE else GONE
        }

    /** The mode the window had when portrait mode began (given back when it ends); null if opened in portrait. */
    var modeBeforePortrait: Mode? = null

    // ---- state ----

    fun setMode(newMode: Mode) {
        if (mode == newMode) return
        mode = newMode
        applyStyle()
        area.requestLayout()
    }

    private fun applyStyle() {
        val theme = Themes.current
        val floating = mode == Mode.NORMAL
        val fullscreen = mode == Mode.FULLSCREEN
        titleBar.visibility = if (decorated && !fullscreen) VISIBLE else GONE
        background = theme.windowFrame(context, isActiveWindow, floating)
        titleBar.background = theme.titleBar(context, isActiveWindow, floating)
        val pad = if (floating) border else 0
        setPadding(pad, pad, pad, pad)
        titleView.setTextColor(if (isActiveWindow) Palette.TITLE_TEXT_ACTIVE else Palette.TITLE_TEXT_INACTIVE)
        iconView.alpha = if (isActiveWindow) 1f else 0.6f
        // Windows stack by elevation too: a full screen window keeps it (above the others while
        // active), but casts no shadow and has square corners (no outline).
        elevation = if (!theme.shadows) 0f else if (HelperWindows.raised(isActiveWindow, helper)) dp(18f) else dp(6f)
        outlineProvider = if (fullscreen) null else ViewOutlineProvider.BACKGROUND
        maximizeButton.setTitleGlyph(if (mode == Mode.MAXIMIZED) R.drawable.ic_win_restore else R.drawable.ic_win_maximize)
        invalidateOutline()
    }

    private fun makeButton(@DrawableRes icon: Int, @StringRes desc: Int, danger: Boolean, onClick: () -> Unit) =
        ImageButton(context).apply {
            setTitleGlyph(icon)
            contentDescription = context.getString(desc)
            tooltipText = contentDescription
            scaleType = ImageView.ScaleType.CENTER
            background = Themes.current.titleButton(context, close = danger)
            isFocusable = false
            setOnClickListener { onClick() }
            layoutParams = LayoutParams(dpi(44), LayoutParams.MATCH_PARENT)
        }

    /** A title button's glyph: in the theme's [ThemeColors.titleGlyph] colour when it has one (the white icon, tinted). */
    private fun ImageView.setTitleGlyph(@DrawableRes icon: Int) {
        val glyph = Themes.current.colors.titleGlyph
        if (glyph == 0) setThemedIcon(icon) else setGlyph(icon, glyph)
    }

    // ---- dragging by the title bar ----

    private fun setupTitleBarGestures() {
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        val doubleTap = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                area.toggleMaximize(this@DesktopWindow)
                return true
            }
        })
        var downX = 0f
        var downY = 0f
        var dragging = false
        titleBar.setOnTouchListener { _, ev ->
            doubleTap.onTouchEvent(ev)
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && !portrait && hypot(ev.rawX - downX, ev.rawY - downY) > slop) {
                        dragging = true
                        area.beginMove(this, downX, downY)
                    }
                    if (dragging) area.moveTo(this, ev.rawX, ev.rawY)
                }
                MotionEvent.ACTION_UP -> if (dragging) area.endMove(this, ev.rawX, ev.rawY)
                MotionEvent.ACTION_CANCEL -> if (dragging) area.endMove(this, ev.rawX, ev.rawY, cancelled = true)
            }
            true
        }
    }

    // ---- resizing by the frame ----

    /** Which frame edges are under (x, y). Thin zones for a mouse, wider ones for fingers. */
    private fun edgesAt(x: Float, y: Float, mouse: Boolean): Int {
        if (mode != Mode.NORMAL || !resizable) return 0
        val w = width
        val h = height
        val zone = if (mouse) dpi(6) else dpi(12)
        val topZone = if (mouse) dpi(5) else border
        val corner = if (mouse) dpi(14) else dpi(28)
        var edges = 0
        if (x < zone) edges = edges or EDGE_LEFT
        if (x > w - zone) edges = edges or EDGE_RIGHT
        if (y < topZone) edges = edges or EDGE_TOP
        if (y > h - zone) edges = edges or EDGE_BOTTOM
        // Generous corner grips at the bottom (top corners would cover the title bar buttons).
        if (y > h - corner) {
            if (x < corner) edges = EDGE_LEFT or EDGE_BOTTOM
            if (x > w - corner) edges = EDGE_RIGHT or EDGE_BOTTOM
        }
        return edges
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            val edges = edgesAt(ev.x, ev.y, ev.isFromSource(InputDevice.SOURCE_MOUSE))
            if (edges != 0) {
                resizeEdges = edges
                area.beginResize(this, edges, ev.rawX, ev.rawY)
                return true
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (resizeEdges != 0) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> area.resizeTo(this, ev.rawX, ev.rawY)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    area.endResize(this)
                    resizeEdges = 0
                }
            }
        }
        // Always consume: touches on a window must never fall through to the desktop below.
        return true
    }

    override fun onResolvePointerIcon(event: MotionEvent, pointerIndex: Int): PointerIcon? {
        val type = when (edgesAt(event.getX(pointerIndex), event.getY(pointerIndex), mouse = true)) {
            EDGE_LEFT, EDGE_RIGHT -> PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW
            EDGE_TOP, EDGE_BOTTOM -> PointerIcon.TYPE_VERTICAL_DOUBLE_ARROW
            EDGE_LEFT or EDGE_TOP, EDGE_RIGHT or EDGE_BOTTOM -> PointerIcon.TYPE_TOP_LEFT_DIAGONAL_DOUBLE_ARROW
            EDGE_RIGHT or EDGE_TOP, EDGE_LEFT or EDGE_BOTTOM -> PointerIcon.TYPE_TOP_RIGHT_DIAGONAL_DOUBLE_ARROW
            else -> null
        }
        return if (type != null) PointerIcon.getSystemIcon(context, type)
        else super.onResolvePointerIcon(event, pointerIndex)
    }
}
