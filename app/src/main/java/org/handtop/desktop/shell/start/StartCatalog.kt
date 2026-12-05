package org.handtop.desktop.shell.start

import androidx.annotation.StringRes
import org.handtop.desktop.R
import org.handtop.desktop.linux.LinuxApp
import org.handtop.desktop.shell.Shortcuts
import org.handtop.desktop.windows.WindowsMenu
import java.util.Locale

/**
 * A section of the Start menu for Linux programs, by the freedesktop main categories in a
 * program's `Categories=`. The order here is the menu's order; [OTHER] takes programs with
 * none of the keys.
 */
enum class LinuxSection(val keys: Set<String>, @param:StringRes val title: Int) {
    /** Windows programs (HandTop's entries for their Start menu shortcuts, see WindowsMenu). */
    WINDOWS(setOf(WindowsMenu.CATEGORY), R.string.start_section_windows),
    INTERNET(setOf("Network"), R.string.start_section_internet),
    OFFICE(setOf("Office"), R.string.start_section_office),
    GRAPHICS(setOf("Graphics"), R.string.start_section_graphics),
    MULTIMEDIA(setOf("AudioVideo", "Audio", "Video"), R.string.start_section_multimedia),
    GAMES(setOf("Game"), R.string.start_section_games),
    DEVELOPMENT(setOf("Development"), R.string.start_section_development),
    EDUCATION(setOf("Education"), R.string.start_section_education),
    SCIENCE(setOf("Science"), R.string.start_section_science),
    ACCESSORIES(setOf("Utility"), R.string.start_section_accessories),
    SYSTEM(setOf("System"), R.string.start_section_system),
    PREFERENCES(setOf("Settings"), R.string.start_section_preferences),
    OTHER(emptySet(), R.string.start_section_other),
}

/** A program in the Start menu: one of HandTop's own windows, or a Linux program. */
sealed class StartItem {
    /** How favorites and recent store it. */
    abstract val key: String

    data class HandTop(val id: String) : StartItem() {
        override val key get() = "$BUILTIN$id"
    }

    data class Linux(val app: LinuxApp) : StartItem() {
        override val key get() = "$LINUX${app.id}"
    }

    companion object {
        const val BUILTIN = "builtin:"
        const val LINUX = "linux:"
    }
}

/** What the Start menu's right column shows. */
sealed class StartPage {
    object Favorites : StartPage()
    object Recent : StartPage()
    object All : StartPage()
    data class Section(val section: LinuxSection) : StartPage()
}

/** The Start menu's lists, from the Linux programs found: pure, no Android. */
object StartCatalog {

    /** HandTop's programs in the menu, in this order (Settings, About and Exit are at the bottom). */
    val HANDTOP_IDS = listOf(Shortcuts.LINUX_TERMINAL, Shortcuts.ANDROID_TERMINAL, Shortcuts.FILES, Shortcuts.MUSIC)

    private val byName = compareBy<LinuxApp> { it.name.lowercase(Locale.ROOT) }

    /** The sections a program with [categories] is in, in the menu's order. */
    fun sectionsOf(categories: List<String>): List<LinuxSection> {
        val found = LinuxSection.entries.filter { s -> s.keys.any { it in categories } }
        return found.ifEmpty { listOf(LinuxSection.OTHER) }
    }

    /** Every section that has programs, in the menu's order, each with its programs by name. */
    fun sections(apps: List<LinuxApp>): Map<LinuxSection, List<LinuxApp>> {
        val bySection = LinkedHashMap<LinuxSection, MutableList<LinuxApp>>()
        LinuxSection.entries.forEach { bySection[it] = ArrayList() }
        for (app in apps) sectionsOf(app.categories).forEach { bySection.getValue(it) += app }
        val result = LinkedHashMap<LinuxSection, List<LinuxApp>>()
        for ((section, list) in bySection) if (list.isNotEmpty()) result[section] = list.sortedWith(byName)
        return result
    }

    /** HandTop's programs, then every Linux program by name. */
    fun allPrograms(apps: List<LinuxApp>): List<StartItem> =
        HANDTOP_IDS.map { StartItem.HandTop(it) } + apps.sortedWith(byName).map { StartItem.Linux(it) }

    /** Every word of [query] is in [searchText] (already lower case); a blank query matches. */
    fun matches(searchText: String, query: String): Boolean {
        val q = query.trim().lowercase(Locale.getDefault())
        return q.split(' ').all { it in searchText }
    }

    /** The [items] [query] finds: Linux programs by their search text, HandTop's by [handTopName]. */
    fun search(items: List<StartItem>, query: String, handTopName: (String) -> String): List<StartItem> = items.filter {
        when (it) {
            is StartItem.Linux -> matches(it.app.searchText, query)
            is StartItem.HandTop -> matches(handTopName(it.id).lowercase(Locale.getDefault()), query)
        }
    }

    /** The items behind stored [keys], in order; unknown HandTop ids and programs not in [apps] are left out. */
    fun resolve(keys: List<String>, apps: List<LinuxApp>): List<StartItem> {
        val byId = apps.associateBy { it.id }
        return keys.mapNotNull { key ->
            when {
                key.startsWith(StartItem.BUILTIN) -> key.removePrefix(StartItem.BUILTIN).takeIf { it in HANDTOP_IDS }?.let { StartItem.HandTop(it) }
                key.startsWith(StartItem.LINUX) -> byId[key.removePrefix(StartItem.LINUX)]?.let { StartItem.Linux(it) }
                else -> null
            }
        }
    }

    /** [page] after the programs were read again: a section that is gone falls back to favorites. */
    fun keepPage(page: StartPage, sections: Set<LinuxSection>): StartPage =
        if (page is StartPage.Section && page.section !in sections) StartPage.Favorites else page
}
