package org.handtop.desktop.shell.start

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import org.handtop.desktop.R
import org.handtop.desktop.linux.LinuxApp
import org.handtop.desktop.linux.LinuxApps
import org.handtop.desktop.linux.LinuxEnv
import org.handtop.desktop.linux.LinuxIcons
import org.handtop.desktop.shell.DesktopIcons
import org.handtop.desktop.shell.Shortcut
import org.handtop.desktop.shell.StartBand
import org.handtop.desktop.ui.MenuEntry
import org.handtop.desktop.ui.Palette
import org.handtop.desktop.ui.Themes
import org.handtop.desktop.ui.applyTheme
import org.handtop.desktop.ui.dp
import org.handtop.desktop.ui.dpi
import org.handtop.desktop.ui.menuDivider
import org.handtop.desktop.ui.pushButton
import org.handtop.desktop.ui.roundedRect
import org.handtop.desktop.ui.setThemedIcon
import org.handtop.desktop.ui.showPopupMenu
import org.handtop.desktop.ui.styleField
import org.handtop.desktop.ui.styleMenuText
import java.util.concurrent.ConcurrentHashMap

/**
 * The Start menu: a search box; on the left Favorites, Recent, All programs and the Linux
 * sections that have programs; on the right the chosen list's programs; Settings, About and
 * Exit at the bottom. It shows the programs found last time at once and reads them again
 * in the background, then updates in place. Its height is fixed while it is open.
 */
@SuppressLint("ClickableViewAccessibility")
class StartMenu(private val context: Context, private val actions: Actions) {

    /** What the menu asks the desktop to do. */
    interface Actions {
        fun openHandTop(id: String)
        fun launch(app: LinuxApp)
        fun addToDesktop(shortcut: Shortcut, name: String)
        fun openSettings()
        fun openAbout()
        fun exitAll()
        fun openLinuxSetup()
    }

    /** A line of the right column. */
    private sealed class Row {
        data class Program(val item: StartItem) : Row()
        data class Message(val text: String, val withSetup: Boolean = false) : Row()
    }

    private val theme = Themes.current
    private val band = theme.startMenuBand
    private val main = Handler(Looper.getMainLooper())
    private val sectionRowPx = context.dpi(if (band) 30 else 34)
    private val programRowPx = context.dpi(if (band) 36 else 40)
    private val iconPx = context.dpi(24)

    private val installed = LinuxEnv.isInstalled(context)
    private var apps: List<LinuxApp> = if (installed) LinuxApps.lastScan() else emptyList()
    /** The Linux programs have been read (now or before): no "looking for programs" line. */
    private var scanned = !installed || apps.isNotEmpty()
    private var sections: Map<LinuxSection, List<LinuxApp>> = StartCatalog.sections(apps)
    private var page: StartPage = StartPage.Favorites
    private var rows: List<Row> = emptyList()

    /** The desktop the menu opened over: a program's menu hangs from it (a popup cannot hang from a popup). */
    private var desktop: View? = null
    private var rawX = 0f
    private var rawY = 0f
    private var hoverTarget: StartPage? = null
    private val hoverOpen = Runnable { hoverTarget?.let { choose(it) } }

    /** Called when the menu closes, however it closes. */
    var onDismiss: (() -> Unit)? = null

    val search = EditText(context)
    private val sectionsColumn = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val sectionsScroll = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        addView(sectionsColumn)
        if (theme.startSectionsFill != 0) setBackgroundColor(theme.startSectionsFill)
    }
    private val adapter = ProgramsAdapter()
    private val programs = ListView(context).apply {
        divider = null
        selector = ColorDrawable(Color.TRANSPARENT)
        cacheColorHint = Color.TRANSPARENT
        isVerticalScrollBarEnabled = true
        adapter = this@StartMenu.adapter
    }
    private val header: View? = if (band) null else headerView()
    private val footer = footerView()
    private val mainColumn = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, 0, 0, 0)
    }
    private val content: View
    val popup: PopupWindow

    init {
        styleSearch()
        header?.let { mainColumn.addView(it) }
        mainColumn.addView(search, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            val side = context.dpi(10)
            setMargins(side, if (band) context.dpi(8) else context.dpi(2), side, context.dpi(8))
        })
        val columns = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        columns.addView(sectionsScroll, LinearLayout.LayoutParams(context.dpi(170), MATCH_PARENT))
        theme.startColumnsLine(context)?.let { line ->
            columns.addView(View(context).apply { background = line },
                LinearLayout.LayoutParams(line.intrinsicWidth.coerceAtLeast(1), MATCH_PARENT))
        }
        columns.addView(programs, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        mainColumn.addView(columns, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        if (theme.startFooterFill == null) {
            mainColumn.addView(menuDivider(context), LinearLayout.LayoutParams(MATCH_PARENT, theme.dividerHeight(context)).apply {
                setMargins(context.dpi(8), context.dpi(4), context.dpi(8), 0)
            })
        }
        mainColumn.addView(footer, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        content = if (!band) mainColumn.apply { setPadding(context.dpi(6), context.dpi(8), context.dpi(6), context.dpi(4)) }
        else LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            val edge = context.dpi(3)
            setPadding(edge, edge, edge, edge)
            addView(StartBand(context), LinearLayout.LayoutParams(context.dpi(26), MATCH_PARENT))
            addView(mainColumn, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        }
        // Something other than the search box holds the focus: no keyboard pops up on its own.
        content.isFocusableInTouchMode = true

        popup = PopupWindow(content, WRAP_CONTENT, WRAP_CONTENT, true).apply {
            applyTheme(context, theme.panel(context, 14f), 20f)
            isOutsideTouchable = true
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            setOnDismissListener {
                main.removeCallbacks(hoverOpen)
                onDismiss?.invoke()
            }
        }
        rebuildSections()
        rebuildPrograms()
    }

    /** Opens the menu over [root]: its bottom left corner [x] from the left and [fromBottom] above the bottom. */
    fun show(root: View, x: Int, fromBottom: Int, availableHeight: Int) {
        desktop = root
        val width = minOf(context.dpi(480), root.width - context.dpi(16))
        popup.width = width
        popup.height = height(width, availableHeight)
        popup.showAtLocation(root, Gravity.BOTTOM or Gravity.START, x, fromBottom)
        content.requestFocus()
        if (installed) rescan()
    }

    fun dismiss() = popup.dismiss()

    // ---- size ----

    /** Fixed for as long as the menu is open: the tallest list, capped by the room above the taskbar. */
    private fun height(width: Int, available: Int): Int {
        // Programs not read yet: their lists will be long; take all the room rather than grow later.
        if (!scanned) return available
        val chrome = chromeHeight(width)
        val leftPx = (3 + sections.size) * sectionRowPx + context.dpi(10)
        val lists = listOf(
            favoriteItems().size, recentItems().size, StartCatalog.allPrograms(apps).size + if (installed) 0 else 2,
        ) + sections.values.map { it.size }
        val rightRows = maxOf(lists.max(), 2) // room for a hint of two lines in an empty list
        val tallestRows = maxOf(rightRows, (leftPx + programRowPx - 1) / programRowPx)
        return StartRules.menuHeight(chrome, tallestRows, programRowPx, available)
    }

    /** Everything but the two columns, measured at [width]. */
    private fun chromeHeight(width: Int): Int {
        val unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val exactly = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
        var total = mainColumn.paddingTop + mainColumn.paddingBottom +
            if (content !== mainColumn) content.paddingTop + content.paddingBottom else 0
        for (i in 0 until mainColumn.childCount) {
            val child = mainColumn.getChildAt(i)
            if ((child.layoutParams as LinearLayout.LayoutParams).weight > 0f) continue // the columns
            child.measure(exactly, unspecified)
            val lp = child.layoutParams as ViewGroup.MarginLayoutParams
            total += maxOf(child.measuredHeight, lp.height.coerceAtLeast(0)) + lp.topMargin + lp.bottomMargin
        }
        return total + context.dpi(4)
    }

    // ---- the programs ----

    private fun rescan() {
        val app = context.applicationContext
        Thread({
            val found = LinuxApps.scan(app)
            for (a in found) cachedIcon(a) ?: decodeIcon(a)
            main.post { if (popup.isShowing) refresh(found) }
        }, "start-scan").start()
    }

    /** New programs read: lists rebuilt in place, the page (if it still exists) and the search kept. */
    private fun refresh(found: List<LinuxApp>) {
        apps = found
        scanned = true
        sections = StartCatalog.sections(apps)
        page = StartCatalog.keepPage(page, sections.keys)
        rebuildSections()
        rebuildPrograms()
    }

    private fun favoriteItems() = StartCatalog.resolve(StartLists.favorites(context), apps)

    private fun recentItems() = StartCatalog.resolve(StartLists.recent(context), apps)

    private fun query() = search.text.toString()

    /** The right column for the page, or the search results. */
    private fun rebuildPrograms() {
        val q = query()
        val loading = !scanned
        rows = if (q.isNotBlank()) {
            val found = StartCatalog.search(StartCatalog.allPrograms(apps), q) { handTopName(it) }
            if (found.isNotEmpty()) found.map { Row.Program(it) }
            else listOf(Row.Message(context.getString(R.string.launchpad_nothing, q.trim())))
        } else when (val p = page) {
            StartPage.Favorites -> favoriteItems().map { Row.Program(it) }
                .ifEmpty { listOf(Row.Message(context.getString(R.string.start_favorites_empty))) }
            StartPage.Recent -> if (loading) listOf(Row.Message(context.getString(R.string.apps_loading)))
            else recentItems().map { Row.Program(it) }.ifEmpty { listOf(Row.Message(context.getString(R.string.start_recent_empty))) }
            StartPage.All -> StartCatalog.allPrograms(apps).map<StartItem, Row> { Row.Program(it) } + when {
                !installed -> listOf(Row.Message(context.getString(R.string.apps_not_installed), withSetup = true))
                loading -> listOf(Row.Message(context.getString(R.string.apps_loading)))
                else -> emptyList()
            }
            is StartPage.Section -> sections[p.section].orEmpty().map { Row.Program(StartItem.Linux(it)) }
        }
        adapter.notifyDataSetChanged()
        programs.setSelection(0)
    }

    // ---- the left column ----

    private fun rebuildSections() {
        sectionsColumn.removeAllViews()
        sectionsColumn.setPadding(context.dpi(4), context.dpi(2), context.dpi(4), context.dpi(4))
        sectionsColumn.addView(sectionRow(StartPage.Favorites, context.getString(R.string.start_favorites)))
        sectionsColumn.addView(sectionRow(StartPage.Recent, context.getString(R.string.start_recent)))
        sectionsColumn.addView(sectionRow(StartPage.All, context.getString(R.string.start_all)))
        if (sections.isNotEmpty()) {
            sectionsColumn.addView(menuDivider(context), LinearLayout.LayoutParams(MATCH_PARENT, theme.dividerHeight(context)).apply {
                setMargins(context.dpi(6), context.dpi(4), context.dpi(6), context.dpi(4))
            })
        }
        for (section in sections.keys) sectionsColumn.addView(sectionRow(StartPage.Section(section), context.getString(section.title)))
    }

    private fun sectionRow(target: StartPage, label: String): View {
        // While searching nothing on the left is chosen.
        val chosen = target == page && query().isBlank()
        return TextView(context).apply {
            text = label
            textSize = 14f
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dpi(10), 0, context.dpi(8), 0)
            if (chosen) {
                background = chosenBackground()
                setTextColor(theme.colors.selectionText)
            } else {
                background = theme.menuItemBackground(context)
                styleMenuText(enabled = true)
            }
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, sectionRowPx)
            setOnClickListener { choose(target) }
            setOnHoverListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_HOVER_ENTER -> if (StartRules.hoverOpens(query()) && target != page) {
                        hoverTarget = target
                        main.removeCallbacks(hoverOpen)
                        main.postDelayed(hoverOpen, HOVER_MS)
                    }
                    MotionEvent.ACTION_HOVER_EXIT -> if (hoverTarget == target) {
                        main.removeCallbacks(hoverOpen)
                        hoverTarget = null
                    }
                }
                false // the row still shows its hover highlight
            }
        }
    }

    private fun chosenBackground() =
        if (theme.roundedCorners) roundedRect(theme.colors.selection, context.dp(7f)) else ColorDrawable(theme.colors.selection)

    /** A section, or Favorites / Recent / All, was chosen: the search is cleared. */
    private fun choose(target: StartPage) {
        main.removeCallbacks(hoverOpen)
        hoverTarget = null
        page = target
        if (query().isNotEmpty()) search.setText("") // its watcher rebuilds both columns
        else {
            rebuildSections()
            rebuildPrograms()
        }
    }

    // ---- search ----

    private fun styleSearch() = search.apply {
        hint = context.getString(R.string.launchpad_search)
        setSingleLine()
        textSize = 14f
        imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        setTextColor(Palette.TEXT)
        setHintTextColor(Palette.TEXT_DIM)
        if (theme.bevelled) styleField() else {
            background = roundedRect(Palette.FIELD_BG, context.dp(8f))
            setPadding(context.dpi(10), context.dpi(7), context.dpi(10), context.dpi(7))
        }
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                rebuildSections() // the chosen row shows only while nothing is searched
                rebuildPrograms()
            }
        })
    }

    // ---- a program ----

    private fun handTopName(id: String) = context.getString(DesktopIcons.builtIn(id).second)

    private fun open(item: StartItem) {
        popup.dismiss()
        when (item) {
            is StartItem.HandTop -> actions.openHandTop(item.id)
            is StartItem.Linux -> actions.launch(item.app)
        }
    }

    private fun programMenu(item: StartItem, x: Float, y: Float) {
        val anchor = desktop ?: return
        val pinned = item.key in StartLists.favorites(context)
        showPopupMenu(anchor, x, y, listOf(
            MenuEntry(context.getString(R.string.shortcut_open)) { open(item) },
            MenuEntry(context.getString(if (pinned) R.string.start_unpin else R.string.start_pin)) {
                if (pinned) StartLists.unpin(context, item.key) else StartLists.pin(context, item.key)
                rebuildPrograms()
            },
            MenuEntry(context.getString(R.string.shortcut_add), R.drawable.ic_home) {
                when (item) {
                    is StartItem.HandTop -> actions.addToDesktop(Shortcut.BuiltIn(item.id), handTopName(item.id))
                    is StartItem.Linux -> actions.addToDesktop(Shortcut.LinuxProgram(item.app.id, item.app.name), item.app.name)
                }
            },
        ))
    }

    /** A program's row, made once and bound to an item again as the list scrolls. */
    private inner class ProgramRow {
        var item: StartItem? = null
        val icon = ImageView(context).apply { isDuplicateParentStateEnabled = true }
        val label = TextView(context).apply {
            textSize = 14f
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            styleMenuText(enabled = true)
            setPadding(context.dpi(12), 0, 0, 0)
        }
        val view = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dpi(10), 0, context.dpi(10), 0)
            background = theme.menuItemBackground(context)
            layoutParams = AbsListView.LayoutParams(MATCH_PARENT, programRowPx)
            addView(icon, LinearLayout.LayoutParams(iconPx, iconPx))
            addView(label, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            tag = this@ProgramRow
            setOnClickListener { item?.let(::open) }
            setOnTouchListener { _, e ->
                if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                    rawX = e.rawX
                    rawY = e.rawY
                    if (e.buttonState and MotionEvent.BUTTON_SECONDARY != 0) {
                        item?.let { programMenu(it, e.rawX, e.rawY) }
                        return@setOnTouchListener true
                    }
                }
                false
            }
            setOnLongClickListener {
                item?.let { programMenu(it, rawX, rawY) }
                true
            }
        }

        fun bind(item: StartItem) {
            this.item = item
            when (item) {
                is StartItem.HandTop -> {
                    val (res, name) = DesktopIcons.builtIn(item.id)
                    icon.setThemedIcon(res)
                    label.setText(name)
                    view.tooltipText = null
                }
                is StartItem.Linux -> {
                    val bitmap = cachedIcon(item.app)
                    if (bitmap != null) {
                        icon.clearColorFilter() // a recycled row may carry a tinted HandTop icon
                        icon.setImageBitmap(bitmap)
                    } else icon.setThemedIcon(genericIcon(item.app), Palette.TEXT_SOFT)
                    label.text = item.app.name
                    view.tooltipText = item.app.comment
                }
            }
        }
    }

    @DrawableRes
    private fun genericIcon(app: LinuxApp) = if (app.terminal) R.drawable.ic_terminal else R.drawable.ic_app_generic

    private fun messageRow(row: Row.Message): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.dpi(12), context.dpi(10), context.dpi(12), context.dpi(10))
        addView(TextView(context).apply {
            text = row.text
            textSize = 13f
            setTextColor(Palette.TEXT_DIM)
        })
        if (row.withSetup) addView(context.pushButton(context.getString(R.string.settings_linux_manage)) {
            popup.dismiss()
            actions.openLinuxSetup()
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dpi(8) })
    }

    private inner class ProgramsAdapter : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (rows[position] is Row.Program) 0 else 1
        override fun isEnabled(position: Int) = false // rows handle their own taps
        override fun areAllItemsEnabled() = false

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View =
            when (val row = rows[position]) {
                is Row.Program -> {
                    val holder = convertView?.tag as? ProgramRow ?: ProgramRow()
                    holder.bind(row.item)
                    holder.view
                }
                is Row.Message -> messageRow(row) // a hint or two at most: not worth recycling
            }
    }

    // ---- the bottom strip ----

    private fun headerView(): View = TextView(context).apply {
        text = context.getString(R.string.app_name)
        setTextColor(Palette.TEXT)
        textSize = 18f
        gravity = Gravity.CENTER_VERTICAL
        val mark = context.getDrawable(R.drawable.ic_handtop)?.mutate()?.apply {
            setTint(Palette.ACCENT)
            setBounds(0, 0, context.dpi(22), context.dpi(22))
        }
        setCompoundDrawablesRelative(mark, null, null, null)
        compoundDrawablePadding = context.dpi(10)
        setPadding(context.dpi(14), context.dpi(4), context.dpi(14), context.dpi(8))
    }

    private fun footerView(): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dpi(4), context.dpi(4), context.dpi(4), context.dpi(4))
        theme.startFooterFill?.let { background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, it) }
        addView(footerButton(R.drawable.ic_settings, R.string.app_settings) { actions.openSettings() })
        addView(footerButton(R.drawable.ic_info, R.string.app_about) { actions.openAbout() })
        addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        addView(footerButton(R.drawable.ic_power, R.string.action_exit) { actions.exitAll() })
    }

    private fun footerButton(@DrawableRes icon: Int, label: Int, action: () -> Unit): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dpi(10), 0, context.dpi(10), 0)
        background = theme.menuItemBackground(context)
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, context.dpi(if (band) 30 else 36))
        val onStrip = theme.startFooterFill != null
        addView(ImageView(context).apply {
            if (onStrip) setThemedIcon(icon, theme.startFooterText) else setThemedIcon(icon)
            isDuplicateParentStateEnabled = true
        }, LinearLayout.LayoutParams(context.dpi(18), context.dpi(18)))
        addView(TextView(context).apply {
            setText(label)
            textSize = 13f
            isSingleLine = true
            if (onStrip) setTextColor(theme.startFooterText) else styleMenuText(enabled = true)
            setPadding(context.dpi(8), 0, 0, 0)
        })
        setOnClickListener {
            popup.dismiss()
            action()
        }
    }

    // ---- icons ----

    private fun iconKey(app: LinuxApp) = "${app.id}@$iconPx"

    private fun cachedIcon(app: LinuxApp): Bitmap? = icons[iconKey(app)]

    /** On the scan's thread: the program's own icon, kept for every later menu. */
    private fun decodeIcon(app: LinuxApp): Bitmap? {
        val file = app.iconFile ?: return null
        val bitmap = LinuxIcons.decode(file, iconPx) ?: return null
        icons[iconKey(app)] = bitmap
        return bitmap
    }

    private companion object {
        const val HOVER_MS = 150L

        /** Program icons at the menu's size, for the whole process (a few hundred small bitmaps at most). */
        val icons = ConcurrentHashMap<String, Bitmap>()
    }
}
