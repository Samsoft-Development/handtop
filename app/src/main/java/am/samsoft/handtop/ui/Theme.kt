package am.samsoft.handtop.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.InsetDrawable

/** The themes HandTop can wear; [key] is how the choice is stored. */
enum class ThemeId(val key: String) {
    MODERN("modern"),
    CLASSIC("classic"),
    SOFT("soft"),
    GLOSSY("glossy");

    companion object {
        /** The stored theme, Modern for nothing stored or anything unknown. */
        fun fromKey(key: String?): ThemeId = entries.firstOrNull { it.key == key } ?: MODERN
    }
}

/**
 * Every colour the shell draws with. The names are roles, not looks: [face], [light],
 * [shadow] and friends are the parts of a bevelled 3D edge, which only the classic theme
 * draws, but the modern theme has an answer for them too.
 */
class ThemeColors(
    val titleActive: Int,
    val titleActiveEnd: Int,
    val titleInactive: Int,
    val titleInactiveEnd: Int,
    val titleTextActive: Int,
    val titleTextInactive: Int,
    val taskbar: Int,
    val taskbarItemActive: Int,
    val taskbarIndicator: Int,
    val accent: Int,
    val snapPreviewFill: Int,
    val snapPreviewStroke: Int,
    /** A second, light line inside the preview's outline (0 for none): it shows on dark wallpapers. */
    val snapPreviewHalo: Int,
    val closeHover: Int,
    val closePressed: Int,
    val menuBg: Int,
    val menuDivider: Int,
    val text: Int,
    val textDim: Int,
    val textSoft: Int,
    val textDisabled: Int,
    val statusIconOff: Int,
    val chip: Int,
    val card: Int,
    val batteryLow: Int,
    val batteryCharging: Int,
    val keyBarBg: Int,
    val keyOn: Int,
    /** Background of a window's content (Settings, Files, About...). */
    val windowBg: Int,
    /** Side lists (Settings' categories, Files' places). */
    val sidebarBg: Int,
    /** Tool and status bars inside windows. */
    val barBg: Int,
    val warning: Int,
    /** The chosen row of a list. */
    val selection: Int,
    val selectionText: Int,
    /** Text fields (search, rename). */
    val fieldBg: Int,
    /** Lists and fields drawn as white sunken boxes in the classic theme. */
    val field: Int,
    /** Labels of the desktop's icons: they sit on the wallpaper, whatever the theme. */
    val desktopLabel: Int,
    val face: Int,
    val light: Int,
    val innerLight: Int,
    val shadow: Int,
    val darkShadow: Int,
    /** Text and icons on the taskbar itself (window buttons, clock, status icons); popups use [text]. */
    val taskbarText: Int,
    val taskbarTextDim: Int,
    /** Tint of the icons on the taskbar; 0 keeps each icon's usual tint. */
    val taskbarIcon: Int,
    /** The tint of a monochrome icon given no tint of its own; 0 leaves the white icon as it is. */
    val iconTint: Int,
    /** The glyph on title bar buttons; 0 for the theme's usual icons. */
    val titleGlyph: Int,
    /** Text on an [accent] fill (a chosen chip). */
    val onAccent: Int,
    /** A warning on the taskbar itself (Linux setup failed). */
    val taskbarWarning: Int,
    /** A temperature on the taskbar: getting hot (the phone starts to slow itself down). */
    val taskbarHot: Int,
    /** A temperature on the taskbar: too hot. */
    val taskbarDanger: Int,
    /** The quieter second line under a choice, and a field's hint, in the classic controls. */
    val noteText: Int,
)

/**
 * The colours of a desktop widget's content in a theme: text, quieter text, a meter's track
 * and its two fills (processor, memory), and [under]: what the text sits on — the card's
 * colour, or each stop of its gradient (a translucent one over the wallpaper).
 */
class WidgetColors(
    val text: Int,
    val textDim: Int,
    val track: Int,
    val cpu: Int,
    val memory: Int,
    val under: IntArray,
)

/**
 * A look of the whole shell: its colours and what it allows itself (animations, blur,
 * shadows, rounded corners, tinting the monochrome icons).
 */
abstract class Theme(val id: ThemeId, val colors: ThemeColors) {
    abstract val animations: Boolean
    abstract val blur: Boolean
    abstract val shadows: Boolean
    abstract val tintIcons: Boolean
    abstract val roundedCorners: Boolean

    /** Controls are drawn as classic 3D: raised buttons, sunken lists and fields, etched groups. */
    abstract val bevelled: Boolean

    /**
     * Light content with flat (not [bevelled]) controls: the desktop takes Android's light
     * base theme, so its buttons, fields, ripples, dialogs and the calendar come out light.
     */
    abstract val light: Boolean

    /** Dialogs are built with this style (0: the desktop's own). */
    open val dialogStyle: Int = 0

    /** The calendar's context is wrapped in this style (0: none). */
    open val calendarStyle: Int = 0

    // ---- windows ----

    /** The frame around a window: [floating] is false when maximized or snapped to a side. */
    abstract fun windowFrame(context: Context, active: Boolean, floating: Boolean): Drawable

    /** The title bar's own background, or null to let the frame show through; [floating] as for [windowFrame]. */
    abstract fun titleBar(context: Context, active: Boolean, floating: Boolean): Drawable?

    /** A button of the title bar: minimize, maximize, close ([close]), or a toggle that is on ([checked]). */
    abstract fun titleButton(context: Context, close: Boolean, checked: Boolean = false): Drawable

    abstract val titleBold: Boolean

    /** The window's title is centered in its title bar instead of following the icon. */
    abstract val titleCentered: Boolean

    // ---- menus and popups ----

    /** Background of a popup panel: menus, the start menu, the calendar, notifications. */
    abstract fun panel(context: Context, cornerDp: Float): Drawable

    /** Background of one menu line, showing when it is pressed or under the pointer. */
    abstract fun menuItemBackground(context: Context): Drawable

    /** Text of a menu line: normal, highlighted (with [menuItemBackground]) and disabled. */
    abstract fun menuTextColors(): ColorStateList

    /** Disabled text is engraved: a light copy one point down and right. */
    abstract val embossDisabled: Boolean

    /** The line between groups of menu items, and its height in pixels. */
    abstract fun divider(context: Context): Drawable
    abstract fun dividerHeight(context: Context): Int

    /** The start menu has a vertical band with HandTop's name along its left side. */
    abstract val startMenuBand: Boolean

    /** The start menu's sections column: its own fill, or 0 for the menu's panel. */
    open val startSectionsFill: Int get() = 0

    /** The line between the start menu's two columns (its intrinsic width is the line's), or none. */
    open fun startColumnsLine(context: Context): Drawable? = null

    /** The start menu's bottom strip (Settings, About, Exit): a gradient from top to bottom, or null for the panel. */
    open val startFooterFill: IntArray? get() = null

    /** Text and icons on the start menu's bottom strip. */
    open val startFooterText: Int get() = colors.text

    // ---- taskbar ----

    abstract fun taskbarBackground(context: Context): Drawable

    /** A window's button on the taskbar: the [front] window's stands out, a [minimized] one is quieter. */
    abstract fun taskButton(context: Context, front: Boolean, minimized: Boolean): Drawable

    /** The start button carries the word "Start" next to HandTop's mark. */
    abstract val startLabel: Boolean

    /** The start button: [open] while the start menu is showing. Null for a plain icon button. */
    abstract fun startButton(context: Context, open: Boolean): Drawable?

    /** Around the status icons and the clock, or null for none. */
    abstract fun trayBackground(context: Context): Drawable?

    /** A flat icon button (taskbar, toolbars): only its press shows. */
    abstract fun toolButton(context: Context): Drawable

    /** A tool button on the taskbar (start, programs, keyboard): its press shows in the bar's colours. */
    open fun barButton(context: Context): Drawable = toolButton(context)

    /** The keyboard button while the touchpad is on, for themes whose icons cannot change colour. */
    open fun barButtonOn(context: Context): Drawable =
        InsetDrawable(context.bevel(Bevel.PRESSED), context.dpi(2), context.dpi(5), context.dpi(2), context.dpi(5))

    /** Hover and press feedback over a dark surface: the taskbar and the wallpaper. */
    open fun darkFeedback(context: Context): Drawable? = context.selectableBackground()

    // ---- desktop widgets ----

    abstract val widgetColors: WidgetColors

    /** The card a desktop widget sits on, on the wallpaper. */
    abstract fun widgetBackground(context: Context): Drawable

    /**
     * A widget's meter: its track and a [fill] that shows as far as the drawable's level
     * (0..10000), as a progress bar's layers.
     */
    open fun widgetMeter(context: Context, fill: Int): Drawable {
        val r = context.dp(3f)
        val track = GradientDrawable().apply { setColor(widgetColors.track); cornerRadius = r }
        val bar = ClipDrawable(GradientDrawable().apply { setColor(fill); cornerRadius = r }, Gravity.START, ClipDrawable.HORIZONTAL)
        return LayerDrawable(arrayOf(track, bar)).apply { setId(1, android.R.id.progress) }
    }
}

/**
 * The theme in use. It is read once when the desktop is created and stays until the
 * desktop is created again: switching themes re-creates the activity, as a scale change does.
 */
object Themes {
    const val PREFS = "settings"
    const val KEY = "theme"

    @Volatile
    var current: Theme = ModernTheme
        private set

    fun load(context: Context) {
        val key = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        current = of(ThemeId.fromKey(key))
    }

    fun choose(context: Context, id: ThemeId) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, id.key).apply()
        current = of(id)
    }

    private fun of(id: ThemeId): Theme = when (id) {
        ThemeId.MODERN -> ModernTheme
        ThemeId.CLASSIC -> ClassicTheme
        ThemeId.SOFT -> SoftTheme
        ThemeId.GLOSSY -> GlossyTheme
    }
}
