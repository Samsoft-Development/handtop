package am.samsoft.handtop.ui

import am.samsoft.handtop.R
import am.samsoft.handtop.shell.Launchpad
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {

    @Test
    fun fromKeyDefaultsToModern() {
        assertEquals(ThemeId.MODERN, ThemeId.fromKey(null))
        assertEquals(ThemeId.MODERN, ThemeId.fromKey("modern"))
        assertEquals(ThemeId.CLASSIC, ThemeId.fromKey("classic"))
        assertEquals(ThemeId.MODERN, ThemeId.fromKey("nonsense"))
    }

    @Test
    fun classicColoursAreTheSpecs() = with(ClassicTheme.colors) {
        assertEquals(0xFFC0C0C0.toInt(), face)
        assertEquals(0xFFFFFFFF.toInt(), light)
        assertEquals(0xFFDFDFDF.toInt(), innerLight)
        assertEquals(0xFF808080.toInt(), shadow)
        assertEquals(0xFF0A0A0A.toInt(), darkShadow)
        assertEquals(0xFF000080.toInt(), titleActive)
        assertEquals(0xFF1084D0.toInt(), titleActiveEnd)
        assertEquals(0xFF808080.toInt(), titleInactive)
        assertEquals(0xFFB4B4B4.toInt(), titleInactiveEnd)
        assertEquals(0xFFDFDFDF.toInt(), titleTextInactive)
        assertEquals(0xFFFFFFFF.toInt(), titleTextActive)
        assertEquals(0xFF000080.toInt(), selection)
        assertEquals(0xFFFFFFFF.toInt(), selectionText)
        assertEquals(0xFFFFFFFF.toInt(), field)
        assertEquals(0xFF000000.toInt(), text)
        assertEquals(0xFF808080.toInt(), textDisabled)
        assertEquals(0xFFFFFFFF.toInt(), desktopLabel)
    }

    @Test
    fun classicHasNoEffects() = with(ClassicTheme) {
        assertFalse(animations)
        assertFalse(blur)
        assertFalse(shadows)
        assertFalse(tintIcons)
        assertFalse(roundedCorners)
    }

    @Test
    fun modernKeepsTodaysColours() = with(ModernTheme.colors) {
        assertEquals(0xFFE6EAF2.toInt(), text)
        assertEquals(0xFF4F8CFF.toInt(), accent)
        assertEquals(0xF0101522.toInt(), taskbar)
        assertEquals(0xFF26324A.toInt(), titleActive)
        assertEquals(0xFF0F1420.toInt(), windowBg)
        assertEquals(0xFFFFFFFF.toInt(), desktopLabel)
    }

    /** Perceived brightness 0..1 of an ARGB colour (android.graphics.Color is a stub here). */
    private fun brightness(argb: Int): Double {
        val r = argb shr 16 and 0xFF
        val g = argb shr 8 and 0xFF
        val b = argb and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000.0 / 255.0
    }

    @Test
    fun classicSnapPreviewHasALightAndADarkLine() = with(ClassicTheme.colors) {
        // Most wallpapers are dark, turquoise is mid: one light and one dark line show on both.
        assertTrue(brightness(snapPreviewHalo) > 0.8)
        assertTrue(brightness(snapPreviewStroke) < 0.2)
        assertEquals(0xFF, snapPreviewHalo ushr 24)
    }

    @Test
    fun modernSnapPreviewHasNoHalo() = assertEquals(0, ModernTheme.colors.snapPreviewHalo)

    @Test
    fun modernHasItsEffects() = with(ModernTheme) {
        assertTrue(animations)
        assertTrue(blur)
        assertTrue(shadows)
        assertTrue(tintIcons)
        assertTrue(roundedCorners)
    }
    @Test
    fun taskbarTextIsTodaysTextInModernAndClassic() {
        for (t in listOf(ModernTheme, ClassicTheme)) with(t.colors) {
            assertEquals(text, taskbarText)
            assertEquals(textDim, taskbarTextDim)
            assertEquals(0, iconTint)
            assertEquals(0, titleGlyph)
        }
        assertEquals(ModernTheme.colors.text, ModernTheme.colors.onAccent)
    }

    @Test
    fun barWarningAndNotesAreTodaysInModernAndClassic() {
        for (t in listOf(ModernTheme, ClassicTheme)) assertEquals(t.colors.warning, t.colors.taskbarWarning)
        assertEquals(ModernTheme.colors.textDim, ModernTheme.colors.noteText)
        assertEquals(ClassicTheme.colors.shadow, ClassicTheme.colors.noteText)
    }

    @Test
    fun colouredIconsKeepTheirColoursOnTheBar() {
        // Soft tints the bar's white icons light; the red Linux terminal and the yellow folder stay as they are.
        assertEquals(null, barIconTint(SoftTheme.colors, R.drawable.ic_linux, null))
        assertEquals(null, barIconTint(SoftTheme.colors, R.drawable.ic_files, null))
        assertEquals(SoftTheme.colors.taskbarIcon, barIconTint(SoftTheme.colors, R.drawable.ic_settings, null))
        // Modern keeps the usual tint.
        assertEquals(0xFF123456.toInt(), barIconTint(ModernTheme.colors, R.drawable.ic_apps, 0xFF123456.toInt()))
        assertEquals(null, barIconTint(ModernTheme.colors, R.drawable.ic_settings, null))
    }

    @Test
    fun modernAndClassicKeepTheirBaseAndTitles() {
        for (t in listOf(ModernTheme, ClassicTheme)) {
            assertFalse(t.light)
            assertFalse(t.titleCentered)
        }
        assertEquals(0, ModernTheme.dialogStyle)
        assertEquals(0, ModernTheme.calendarStyle)
        assertEquals(R.style.HandTop_ClassicDialog, ClassicTheme.dialogStyle)
        assertEquals(R.style.HandTop_ClassicCalendar, ClassicTheme.calendarStyle)
    }

    @Test
    fun contrastOfBlackOnWhiteIs21() {
        assertEquals(21.0, contrast(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 0.01)
        assertEquals(1.0, contrast(0xFF808080.toInt(), 0xFF808080.toInt()), 0.001)
        // Half-transparent black over white is mid gray.
        assertEquals(0xFF7F7F7F.toInt(), over(0x80000000.toInt(), 0xFFFFFFFF.toInt()))
    }

    @Test
    fun softKey() {
        assertEquals(ThemeId.SOFT, ThemeId.fromKey("soft"))
        assertEquals("soft", ThemeId.SOFT.key)
    }

    @Test
    fun softIsLightRoundedAndCentered() = with(SoftTheme) {
        assertTrue(light); assertFalse(bevelled); assertTrue(titleCentered); assertTrue(titleBold)
        assertTrue(tintIcons); assertTrue(roundedCorners); assertTrue(shadows); assertTrue(blur); assertTrue(animations)
        assertFalse(startLabel); assertFalse(startMenuBand); assertFalse(embossDisabled)
        assertEquals(0, dialogStyle); assertEquals(0, calendarStyle)
    }

    @Test
    fun softColoursAreTheSpecs() = with(SoftTheme.colors) {
        assertEquals(0xFFEBEBED.toInt(), titleActive)
        assertEquals(0xFFF4F4F5.toInt(), titleInactive)
        assertEquals(0xFF1F1F23.toInt(), titleTextActive)
        assertEquals(0xFF6E6E73.toInt(), titleTextInactive)
        assertEquals(0xFFFAFAFB.toInt(), windowBg)
        assertEquals(0xFFF0F0F2.toInt(), sidebarBg)
        assertEquals(0xFFEBEBED.toInt(), barBg)
        assertEquals(0xFFFFFFFF.toInt(), menuBg)
        assertEquals(0xFF1F1F23.toInt(), text)
        assertEquals(0xFF6A6A6F.toInt(), textDim)
        assertEquals(0xFF2A68C8.toInt(), accent)
        assertEquals(0xFFF2F2F7.toInt(), taskbarText)
        assertEquals(0xFFE4E4E7.toInt(), keyBarBg)
    }

    @Test
    fun softIsReadable() = with(SoftTheme.colors) {
        for (bg in listOf(windowBg, sidebarBg, barBg, menuBg, card)) {
            assertReadable("text", text, bg)
            assertReadable("textDim", textDim, bg)
            assertReadable("accent", accent, bg)
        }
        assertReadable("taskbarText", taskbarText, taskbar)
        assertReadable("taskbarTextDim", taskbarTextDim, taskbar)
        assertReadable("taskbarIcon", taskbarIcon, taskbar)
        assertReadable("selection", selectionText, over(selection, windowBg))
        assertReadable("title", titleTextActive, titleActive)
        assertReadable("inactive title", titleTextInactive, titleInactive, 3.0)
        assertReadable("onAccent", onAccent, accent)
        assertReadable("warning", warning, windowBg)
        assertReadable("taskbarWarning", taskbarWarning, taskbar)
        assertReadable("noteText", noteText, windowBg)
        assertReadable("keyOn", keyOn, keyBarBg)
    }

    @Test
    fun hotColoursReadOnTheBar() {
        // Temperatures on the taskbar: getting hot, too hot (Glossy: at every stop, below).
        for (t in listOf(ModernTheme, SoftTheme, ClassicTheme)) with(t.colors) {
            assertReadable("${t.id.key} taskbarHot", taskbarHot, taskbar)
            assertReadable("${t.id.key} taskbarDanger", taskbarDanger, taskbar)
        }
    }

    @Test
    fun hotColoursStandOutFromTheText() {
        // On the phone Glossy's first pale pink (#FFD0D0) next to white read as white.
        fun distance(a: Int, b: Int): Double {
            val dr = ((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)
            val dg = ((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)
            val db = (a and 0xFF) - (b and 0xFF)
            return Math.sqrt((dr * dr + dg * dg + db * db).toDouble())
        }
        for (t in listOf(ModernTheme, SoftTheme, ClassicTheme, GlossyTheme)) with(t.colors) {
            assertTrue("${t.id.key} taskbarHot", distance(taskbarHot, taskbarText) >= 90.0)
            assertTrue("${t.id.key} taskbarDanger", distance(taskbarDanger, taskbarText) >= 90.0)
            assertTrue("${t.id.key} hot vs danger", distance(taskbarHot, taskbarDanger) >= 60.0) // Modern: 76, clearly orange vs red
        }
    }

    @Test
    fun hotColoursDiffer() {
        for (t in listOf(ModernTheme, SoftTheme, ClassicTheme, GlossyTheme)) with(t.colors) {
            assertEquals(t.id.key, 3, setOf(taskbarText, taskbarHot, taskbarDanger).size)
        }
    }

    @Test
    fun softFeedbackShowsOnTheDarkBar() = with(SoftTheme) {
        // Hover and press on the taskbar and the wallpaper: light, not the light base's dark ripple.
        assertTrue(contrast(over(FEEDBACK_HOVER, colors.taskbar), over(colors.taskbar, 0xFF000000.toInt())) >= 1.2)
        assertTrue(contrast(over(FEEDBACK_PRESSED, colors.taskbar), over(colors.taskbar, 0xFF000000.toInt())) >= 1.5)
    }

    @Test
    fun softLaunchpadVeilIsLight() {
        // The programs' names (dark text) read on it over any desktop, dark or light.
        for (blurred in listOf(true, false)) {
            val veil = Launchpad.veil(SoftTheme, blurred)
            assertTrue(luminance(over(veil, 0xFF000000.toInt())) > 0.4)
            assertReadable("launchpad", SoftTheme.colors.text, veil)
            assertReadable("launchpad dim", SoftTheme.colors.textDim, veil)
        }
        // The other themes keep theirs.
        assertEquals(0x990B1023.toInt(), Launchpad.veil(ModernTheme, blurred = true))
        assertEquals(0xD90B1023.toInt(), Launchpad.veil(ModernTheme, blurred = false))
        assertEquals(ClassicTheme.colors.windowBg, Launchpad.veil(ClassicTheme, blurred = true))
    }

    @Test
    fun glossyKey() {
        assertEquals(ThemeId.GLOSSY, ThemeId.fromKey("glossy"))
        assertEquals("glossy", ThemeId.GLOSSY.key)
    }

    @Test
    fun glossyIsBevelledWithColourIcons() = with(GlossyTheme) {
        assertTrue(bevelled); assertFalse(light); assertFalse(tintIcons); assertFalse(roundedCorners)
        assertTrue(animations); assertFalse(blur); assertFalse(shadows)
        assertTrue(titleBold); assertFalse(titleCentered); assertFalse(embossDisabled)
        assertTrue(startMenuBand); assertTrue(startLabel)
        assertEquals(R.style.HandTop_GlossyDialog, dialogStyle)
        assertEquals(R.style.HandTop_GlossyCalendar, calendarStyle)
    }

    @Test
    fun glossyColoursAreTheSpecs() = with(GlossyTheme.colors) {
        assertEquals(0xFFECE9D8.toInt(), face)
        assertEquals(0xFFFFFFFF.toInt(), light)
        assertEquals(0xFFF5F4EA.toInt(), innerLight)
        assertEquals(0xFFACA899.toInt(), shadow)
        assertEquals(0xFF716F64.toInt(), darkShadow)
        assertEquals(0xFF316AC5.toInt(), selection)
        assertEquals(0xFFFFFFFF.toInt(), selectionText)
        assertEquals(0xFF000000.toInt(), text)
        assertEquals(0xFFFFFFFF.toInt(), titleGlyph)
        assertEquals(0xFFFFFFFF.toInt(), taskbarText)
        assertArrayEquals(intArrayOf(0xFF2A72E0.toInt(), 0xFF0A58CE.toInt(), 0xFF0846B0.toInt()), GlossyTheme.TITLE_ACTIVE_STOPS)
    }

    @Test
    fun glossyIsReadableAtEveryStop() = with(GlossyTheme) {
        val white = 0xFFFFFFFF.toInt()
        for (s in TITLE_ACTIVE_STOPS + TASKBAR_STOPS + START_STOPS + TRAY_STOPS) assertReadable("stop #%08X".format(s), white, s)
        for (s in TITLE_INACTIVE_STOPS) assertReadable("inactive title", colors.titleTextInactive, s, 3.0)
        assertReadable("task button", colors.taskbarText, TASK_BUTTON)
        assertReadable("front", colors.taskbarText, TASK_BUTTON_FRONT)
        assertReadable("minimized", colors.taskbarText, TASK_BUTTON_MINIMIZED, 3.0)
        with(colors) {
            for (bg in listOf(windowBg, sidebarBg, barBg, menuBg, card, face, field)) {
                assertReadable("text", text, bg)
                assertReadable("textDim", textDim, bg)
            }
            assertReadable("selection", selectionText, selection)
            assertReadable("onAccent", onAccent, accent)
            for (s in TASKBAR_STOPS + TRAY_STOPS) assertReadable("taskbarTextDim", taskbarTextDim, s)
            for (s in TASKBAR_STOPS) assertReadable("taskbarWarning", taskbarWarning, s)
            // On this blue a red that reads at 4.5 : 1 is nearly white, too close to the usual white
            // text to tell apart; a short coloured label next to it keeps 3 : 1.
            for (s in TASKBAR_STOPS + TRAY_STOPS) {
                assertReadable("taskbarHot", taskbarHot, s, 3.0)
                assertReadable("taskbarDanger", taskbarDanger, s, 3.0)
            }
            for (bg in listOf(windowBg, field)) assertReadable("noteText", noteText, bg)
            assertReadable("keyOn", keyOn, keyBarBg)
        }
        // The bar's buttons, pressed, hovered or on (the touchpad), keep their white glyph readable.
        for (s in listOf(BAR_PRESSED, BAR_HOVER, BAR_ON)) assertReadable("bar button", colors.taskbarIcon, s)
    }

    @Test
    fun widgetTextReadsInEveryTheme() {
        for (t in listOf(ModernTheme, ClassicTheme, SoftTheme, GlossyTheme)) with(t.widgetColors) {
            assertTrue(under.isNotEmpty())
            for (bg in under) {
                assertReadable("${t.id} widget text", text, bg)
                assertReadable("${t.id} widget dim", textDim, bg)
            }
        }
    }

    @Test
    fun playGlyphShowsOnTheAccent() {
        // The player's ⏯ is a white glyph on a circle of the accent: a symbol, 3 : 1 (WCAG non-text).
        for (t in listOf(ModernTheme, ClassicTheme, SoftTheme, GlossyTheme)) assertReadable("${t.id} play", 0xFFFFFFFF.toInt(), t.colors.accent, 3.0)
    }

    @Test
    fun modernWidgetCardIsDarkGlass() = with(ModernTheme.widgetColors) {
        assertEquals(0xB30F1420.toInt(), under.single())
        assertEquals(0xFFFFFFFF.toInt(), text)
    }

    @Test
    fun musicPlayingTrackReads() {
        // The playing track's title is in the accent colour, on the list (a sunken field when bevelled).
        for (t in listOf(ModernTheme, ClassicTheme, SoftTheme, GlossyTheme)) {
            assertReadable("${t.id} playing track", t.colors.accent, if (t.bevelled) t.colors.field else t.colors.windowBg)
        }
    }

    @Test
    fun musicPickedRowsAndTogglesRead() {
        for (t in listOf(ModernTheme, ClassicTheme, SoftTheme, GlossyTheme)) {
            val c = t.colors
            // A picked row: all its text in the selection text colour, on the list.
            assertReadable("${t.id} picked row", c.selectionText, over(c.selection, if (t.bevelled) c.field else c.windowBg))
            // The current row of "Up next", on the panel.
            assertReadable("${t.id} current queue row", c.selectionText, over(c.selection, if (t.bevelled) c.field else c.sidebarBg))
            // Shuffle / repeat when on: a glyph on a selection chip in the bar.
            assertReadable("${t.id} toggle on", if (t.bevelled) c.selectionText else c.accent, over(c.selection, c.barBg), 3.0)
        }
    }

    @Test
    fun startMenuReadsInEveryTheme() {
        for (t in listOf(ModernTheme, ClassicTheme, SoftTheme, GlossyTheme)) {
            val c = t.colors
            val sections = if (t.startSectionsFill != 0) t.startSectionsFill else c.menuBg
            for (bg in listOf(c.menuBg, sections)) {
                assertReadable("${t.id} start text", c.text, bg)
                assertReadable("${t.id} start hint", c.textDim, bg)
                assertReadable("${t.id} start chosen", c.selectionText, over(c.selection, over(bg, 0xFF000000.toInt())))
            }
            for (stop in t.startFooterFill ?: intArrayOf(c.menuBg)) assertReadable("${t.id} start footer", t.startFooterText, stop)
        }
    }

    @Test
    fun glossyStartFooterIsBlueWithWhiteText() = with(GlossyTheme) {
        assertArrayEquals(intArrayOf(colors.titleActive, colors.titleActiveEnd), startFooterFill)
        assertEquals(0xFFFFFFFF.toInt(), startFooterText)
        assertEquals(0xFFEEF3FB.toInt(), startSectionsFill)
    }

    // ---- readability (WCAG 2 contrast) ----

    /** Relative luminance of an opaque ARGB colour. */
    private fun luminance(argb: Int): Double {
        fun channel(v: Int): Double {
            val c = v / 255.0
            return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(argb shr 16 and 0xFF) + 0.7152 * channel(argb shr 8 and 0xFF) + 0.0722 * channel(argb and 0xFF)
    }

    /** [top] (maybe translucent) composited over opaque [bottom]. */
    private fun over(top: Int, bottom: Int): Int {
        val a = (top ushr 24) / 255.0
        fun mix(shift: Int) = Math.round((top shr shift and 0xFF) * a + (bottom shr shift and 0xFF) * (1 - a)).toInt()
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    private fun contrast(fg: Int, bg: Int): Double {
        val a = luminance(fg)
        val b = luminance(bg)
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }

    /** [fg] reads on [bg] at [min] : 1 or better; a translucent [bg] over white and over black. */
    private fun assertReadable(what: String, fg: Int, bg: Int, min: Double = 4.5) {
        for (backdrop in listOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt())) {
            val under = over(bg, backdrop)
            val ratio = contrast(over(fg, under), under)
            assertTrue("$what: %.2f < $min on #%08X".format(ratio, under), ratio >= min)
        }
    }
}
