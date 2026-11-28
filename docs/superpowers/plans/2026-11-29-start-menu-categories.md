# Start Menu in Two Columns Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the Start menu's short list with a two-column menu: search on top; Favorites, Recent, All programs and the Linux sections (from `Categories=`) on the left; the chosen list's programs on the right; Settings, About, Exit at the bottom — in all four themes, on the phone and in DeX.

**Architecture:** A pure, JVM-tested model in `shell/start/` (`StartCatalog`: sections, items, search, pages; `StartLists`: favorites and recent, JSON in prefs `start`). `StartMenu` is the popup view (sections column, a recycled `ListView` of programs, footer) that `DesktopActivity.toggleStartMenu()` creates and tracks as today. Themes get three small hooks for the parts only some themes draw (Glossy's blue sections column and footer, Classic's etched column line).

**Tech Stack:** Kotlin, Android views (`PopupWindow`, `ListView`), JUnit 4 + org.json. No new dependencies.

**Spec:** `docs/superpowers/specs/2026-11-29-start-menu-categories-design.md`

## Global Constraints

- English code, comments, commits, CHANGELOG; Russian ROADMAP and spec. Every new string in `res/values/` and `res/values-ru/`. Commits look like `Start: …` and end with the `Co-Authored-By:` line.
- Work on branch `start-menu` from `main`. Commit after each task; ask the user before any push or merge.
- Section order and keys exactly as the spec's table: Internet `Network` · Office `Office` · Graphics `Graphics` · Multimedia `AudioVideo`,`Audio`,`Video` · Games `Game` · Development `Development` · Education `Education` · Science `Science` · Accessories `Utility` · System `System` · Preferences `Settings` · Other (none of these). ru: Интернет, Офис, Графика, Мультимедиа, Игры, Разработка, Образование, Наука, Стандартные, Системные, Параметры, Другие.
- HandTop's programs in the menu: `linux_terminal`, `android_terminal`, `files`, `music` (in this order) — the default Favorites and the head of All programs; never in Linux sections, never in Recent.
- Prefs file `start`: `favorites` (JSON array of keys `builtin:<id>` / `linux:<desktop id>`; absent → the four defaults), `recent` (JSON array of keys, newest first, at most 10).
- `Shortcuts.BUILT_IN` does not change (nobody's desktop changes); the Music icon is add-only.
- Nothing slow on the main thread: `.desktop` scanning and icon decoding run on a worker; the programs column recycles rows.
- Readability in all four themes (Modern, Classic, Soft, Glossy): text ≥ 4.5 : 1, icons ≥ 3 : 1, checked in `ThemeTest`; colours only from `Palette` / `Theme`.
- Menu: width 480 dp, at most screen width − 16 dp; height computed once at open (tallest list, capped by the space above the taskbar − 12 dp) and fixed while open; hover opens a section after 150 ms and never while the search has text.
- Device checks: DeX first. Checks on the phone's own screen (on-screen keyboard, 70 % scale) only after the user says the phone is free; stop and ask if it is in use. Never capture the user's personal content (check every screenshot; `uiautomator dump` only while HandTop has focus). A test package installed with apt is removed at the end.

## Review Focus

1. The program list changes under an open menu (the background scan finishes, a program was installed or removed) — the menu updates in place, keeps the chosen page and the query; a vanished section falls back to Favorites; a vanished pinned program just disappears. Pinned by `pageFallsBackToFavoritesWhenItsSectionIsGone` and `resolveDropsMissingAndUnknown` (Task 2) and the in-place refresh check (Task 4).
2. Hundreds of programs, long names, broken or missing icons — rows are single-line and ellipsized, scrolling stays smooth, a program without a decodable icon shows `ic_app_generic`. Pinned by the 300-row device check (Task 4).
3. Linux not installed (or the rootfs unreadable) — HandTop's favorites still work, Linux pins are hidden, All programs ends with «Linux не установлен» and «Установить…». Pinned by `resolveWithoutLinuxKeepsHandTopOnly` (Task 2); the device has Linux, so the not-installed view is checked by forcing `LinuxEnv.isInstalled` false in a debug run only if cheap, otherwise reported as unverified (Task 6).
4. The menu open during an activity re-creation (theme or scale switch, DeX connect) — no crash, no second menu, nothing leaked by the menu. Pinned by `startMenu?.dismiss()` staying in `onDestroy` (Task 4) and a theme switch with the menu open (Task 6).
5. Keys while typing — Esc first clears the query, then closes; Enter with no highlight starts the first result; hover during a search does nothing. Pinned by `escapeClearsThenCloses` and `hoverOpensOnlyWithoutQuery` (Task 5 / Task 4).

---

### Task 1: Music as an add-only desktop icon

**Files:**
- Modify: `app/src/main/java/org/handtop/desktop/shell/Shortcuts.kt` (constants, `fromJson`), `shell/DesktopIcons.kt` (`builtIn`), `DesktopActivity.kt` (`openShortcut`)
- Test: `app/src/test/java/org/handtop/desktop/shell/ShortcutsJsonTest.kt`

**Interfaces:**
- Produces: `const val Shortcuts.MUSIC = "music"`; `val Shortcuts.ADDABLE = BUILT_IN + MUSIC` (ids a saved desktop may hold); `internal fun Shortcuts.fromJson(json: JSONObject): Shortcut?` (was private).

- [ ] **Step 1: Write the failing tests** in `ShortcutsJsonTest`:

```kotlin
@Test fun musicShortcutIsReadBack() =
    assertEquals(Shortcut.BuiltIn("music"), Shortcuts.fromJson(JSONObject("""{"type":"builtin","id":"music"}""")))
@Test fun musicIsNotADefault() = assertFalse(Shortcuts.MUSIC in Shortcuts.BUILT_IN)
@Test fun unknownBuiltInIsDropped() = assertNull(Shortcuts.fromJson(JSONObject("""{"type":"builtin","id":"radio"}""")))
```

- [ ] **Step 2: Run to verify failure.** Run: `./gradlew :app:testDebugUnitTest --tests 'org.handtop.desktop.shell.ShortcutsJsonTest'`. Expected: compilation FAILS (`MUSIC` unresolved, `fromJson` private).
- [ ] **Step 3: Implement.** Add `MUSIC` and `ADDABLE`; `fromJson` accepts ids in `ADDABLE`; `DesktopIcons.builtIn(MUSIC)` → `R.drawable.ic_music to R.string.music_title`; `openShortcut` maps `MUSIC` → `openMusic()`. `missingBuiltIns` / `restoreBuiltIns` keep using `BUILT_IN`.
- [ ] **Step 4: Run to verify pass.** Same command, then the whole suite `./gradlew :app:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Commit** — `git commit -m "Start: Music can be a desktop icon (added by hand only)"`.

---

### Task 2: The menu's model: sections, items, search, favorites, recent

**Files:**
- Create: `app/src/main/java/org/handtop/desktop/shell/start/StartCatalog.kt`, `shell/start/StartLists.kt`
- Modify: `shell/Launchpad.kt` (search uses `StartCatalog.matches`), `DesktopActivity.launchLinuxApp` (records a launch), `res/values*/strings.xml` (section names)
- Test: `app/src/test/java/org/handtop/desktop/shell/start/StartCatalogTest.kt`, `shell/start/StartListsTest.kt`

**Interfaces:**
- Consumes: `LinuxApp` (`id`, `name`, `searchText`, `categories`), `Shortcuts.MUSIC` (Task 1).
- Produces:
  - `enum class LinuxSection(val keys: Set<String>, @param:StringRes val title: Int)` — `INTERNET, OFFICE, GRAPHICS, MULTIMEDIA, GAMES, DEVELOPMENT, EDUCATION, SCIENCE, ACCESSORIES, SYSTEM, PREFERENCES, OTHER` (keys per Global Constraints; `OTHER` empty); strings `start_section_<name>`.
  - `sealed class StartItem { abstract val key: String }` with `data class HandTop(val id: String)` (key `builtin:$id`) and `data class Linux(val app: LinuxApp)` (key `linux:${app.id}`).
  - `sealed class StartPage` — `object Favorites`, `object Recent`, `object All`, `data class Section(val section: LinuxSection)`.
  - `object StartCatalog`:
    - `val HANDTOP_IDS: List<String>` (the four ids, in order);
    - `fun sectionsOf(categories: List<String>): List<LinuxSection>` (enum order, no repeats, `[OTHER]` when none match);
    - `fun sections(apps: List<LinuxApp>): Map<LinuxSection, List<LinuxApp>>` (enum order, non-empty only, each by name ignoring case);
    - `fun allPrograms(apps: List<LinuxApp>): List<StartItem>` (HandTop first, then Linux by name);
    - `fun matches(searchText: String, query: String): Boolean` (every space-separated word of the lower-cased, trimmed query is in `searchText`; a blank query matches);
    - `fun search(items: List<StartItem>, query: String, handTopName: (String) -> String): List<StartItem>` (Linux by `searchText`, HandTop by its lower-cased name);
    - `fun resolve(keys: List<String>, apps: List<LinuxApp>): List<StartItem>` (keeps order; drops unknown HandTop ids and programs not in `apps`);
    - `fun keepPage(page: StartPage, sections: Set<LinuxSection>): StartPage` (a `Section` no longer present → `Favorites`).
  - `object StartLists` (prefs `start`):
    - pure: `val DEFAULT_FAVORITES: List<String>`; `fun favoritesFromJson(text: String?): List<String>` (null or unreadable → defaults; `[]` → empty); `fun recentFromJson(text: String?): List<String>` (null or unreadable → empty); `fun toJson(keys: List<String>): String`; `fun pinned(list: List<String>, key: String): List<String>` (appended once); `fun unpinned(list: List<String>, key: String): List<String>`; `fun recorded(list: List<String>, key: String, limit: Int = 10): List<String>` (to the front, no repeats, capped);
    - stored: `favorites(context)`, `pin(context, key)`, `unpin(context, key)`, `recent(context)`, `recordLaunch(context, appId: String)` (stores `linux:$appId`).

- [ ] **Step 1: Write the failing tests.** Helper `fun app(id: String, name: String, vararg cats: String) = LinuxApp(id, name, null, id, false, null, name.lowercase(), null, categories = cats.toList())`. `StartCatalogTest`:

```kotlin
@Test fun firefoxIsInInternet() = assertEquals(listOf(LinuxSection.INTERNET), StartCatalog.sectionsOf(listOf("Network", "WebBrowser")))
@Test fun audioAndVideoAreMultimediaOnce() = assertEquals(listOf(LinuxSection.MULTIMEDIA), StartCatalog.sectionsOf(listOf("AudioVideo", "Audio", "Player")))
@Test fun programInTwoSectionsShowsInBoth() = assertEquals(listOf(LinuxSection.OFFICE, LinuxSection.DEVELOPMENT), StartCatalog.sectionsOf(listOf("Development", "Office")))
@Test fun settingsCategoryIsPreferences() = assertEquals(listOf(LinuxSection.SYSTEM, LinuxSection.PREFERENCES), StartCatalog.sectionsOf(listOf("Settings", "System")))
@Test fun unknownOrNoCategoryIsOther() {
    assertEquals(listOf(LinuxSection.OTHER), StartCatalog.sectionsOf(listOf("X-Custom")))
    assertEquals(listOf(LinuxSection.OTHER), StartCatalog.sectionsOf(emptyList()))
}
@Test fun sectionsKeepOrderAndHideEmpty() = assertEquals(
    listOf(LinuxSection.INTERNET, LinuxSection.OFFICE, LinuxSection.GRAPHICS, LinuxSection.ACCESSORIES),
    StartCatalog.sections(listOf(app("m", "Mousepad", "Utility"), app("g", "GIMP", "Graphics"), app("w", "Writer", "Office"), app("f", "Firefox", "Network"))).keys.toList())
@Test fun sectionListsAreByName() = assertEquals(listOf("Firefox", "thunderbird"),
    StartCatalog.sections(listOf(app("t", "thunderbird", "Network"), app("f", "Firefox", "Network")))[LinuxSection.INTERNET]!!.map { it.name })
@Test fun allProgramsStartWithHandTop() = assertEquals(
    listOf("builtin:linux_terminal", "builtin:android_terminal", "builtin:files", "builtin:music", "linux:a", "linux:b"),
    StartCatalog.allPrograms(listOf(app("b", "Beta"), app("a", "Alpha"))).map { it.key })
@Test fun searchMatchesEveryWord() {
    val writer = app("w", "LibreOffice Writer"); val calc = app("c", "LibreOffice Calc")
    val found = StartCatalog.search(listOf(StartItem.Linux(writer), StartItem.Linux(calc), StartItem.HandTop("files")), "libre  WRITER") { "Files" }
    assertEquals(listOf("linux:w"), found.map { it.key })
    assertEquals(listOf("builtin:files"), StartCatalog.search(listOf(StartItem.HandTop("files")), "fil") { "Files" }.map { it.key })
}
@Test fun resolveDropsMissingAndUnknown() = assertEquals(listOf("builtin:files", "linux:f"),
    StartCatalog.resolve(listOf("builtin:files", "linux:gone", "linux:f", "builtin:radio"), listOf(app("f", "Firefox"))).map { it.key })
@Test fun resolveWithoutLinuxKeepsHandTopOnly() = assertEquals(listOf("builtin:music"),
    StartCatalog.resolve(listOf("linux:f", "builtin:music"), emptyList()).map { it.key })
@Test fun pageFallsBackToFavoritesWhenItsSectionIsGone() {
    assertEquals(StartPage.Favorites, StartCatalog.keepPage(StartPage.Section(LinuxSection.GAMES), setOf(LinuxSection.OFFICE)))
    assertEquals(StartPage.Section(LinuxSection.OFFICE), StartCatalog.keepPage(StartPage.Section(LinuxSection.OFFICE), setOf(LinuxSection.OFFICE)))
    assertEquals(StartPage.Recent, StartCatalog.keepPage(StartPage.Recent, emptySet()))
}
```

`StartListsTest`: `favoritesDefaultToHandTop` (`favoritesFromJson(null)` and `("garbage")` equal `listOf("builtin:linux_terminal", "builtin:android_terminal", "builtin:files", "builtin:music")`); `emptyFavoritesStayEmpty` (`"[]"` → empty); `pinAppendsOnce` (`pinned(pinned(listOf("a"), "b"), "b") == listOf("a", "b")`); `unpinRemoves`; `recentIsNewestFirstWithoutRepeats` (`recorded(listOf("x", "y"), "y") == listOf("y", "x")`); `recentKeepsTen` (12 keys recorded one by one → size 10, last recorded first); `roundTrip` (`favoritesFromJson(toJson(l)) == l` for a non-empty `l`).

- [ ] **Step 2: Run to verify failure.** Run: `./gradlew :app:testDebugUnitTest --tests 'org.handtop.desktop.shell.start.*'`. Expected: compilation FAILS (`StartCatalog` unresolved).
- [ ] **Step 3: Implement** `StartCatalog` and `StartLists` as specified; the 12 section strings in both languages. `Launchpad` filters with `StartCatalog.matches(app.searchText, query)`. `launchLinuxApp` calls `StartLists.recordLaunch(this, app.id)` first; confirm with a grep that `LinuxApps.launch(` and terminal-program launches have no other caller (Start, grid, desktop icon and «Открыть с помощью» all go through `launchLinuxApp`).
- [ ] **Step 4: Run to verify pass.** Same command, then `./gradlew :app:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Commit** — `git commit -m "Start: sections, search, favorites and recent (model)"`.

---

### Task 3: Theme hooks for the new menu

**Files:**
- Modify: `app/src/main/java/org/handtop/desktop/ui/Theme.kt`, `ui/ClassicTheme.kt`, `ui/GlossyTheme.kt`
- Test: `app/src/test/java/org/handtop/desktop/ui/ThemeTest.kt`

**Interfaces:**
- Produces (in `Theme`, defaults for Modern and Soft):
  - `open val startSectionsFill: Int` — the sections column's fill; `0` = the panel's own. Glossy `0xFFEEF3FB`.
  - `open fun startColumnsLine(context: Context): Drawable?` — the line between the columns; default `null`; Classic: 2 dp etched (shadow, then light); Glossy: 1 dp `0xFFC5D3EA`.
  - `open val startFooterFill: IntArray?` — the bottom strip's gradient, top to bottom; `null` = the panel's own. Glossy `intArrayOf(colors.titleActive, colors.titleActiveEnd)`.
  - `open val startFooterText: Int` — default `colors.text`; Glossy white.

- [ ] **Step 1: Write the failing tests** in `ThemeTest`:

```kotlin
@Test fun startMenuReadsInEveryTheme() {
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
@Test fun glossyStartFooterIsBlueWithWhiteText() = with(GlossyTheme) {
    assertArrayEquals(intArrayOf(colors.titleActive, colors.titleActiveEnd), startFooterFill)
    assertEquals(0xFFFFFFFF.toInt(), startFooterText)
    assertEquals(0xFFEEF3FB.toInt(), startSectionsFill)
}
```

(`chosen` is composited over the column on black because Modern's `menuBg` is translucent; `assertReadable` then checks it over white and black too.)

- [ ] **Step 2: Run to verify failure.** Run: `./gradlew :app:testDebugUnitTest --tests 'org.handtop.desktop.ui.ThemeTest'`. Expected: compilation FAILS (`startSectionsFill` unresolved).
- [ ] **Step 3: Implement** the four members with the values above. If a theme's existing colour fails a line of the new test, fix the colour in that theme only for the menu (a new member), not the shared one, and note it in the commit message.
- [ ] **Step 4: Run to verify pass.** Same command, then `./gradlew :app:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Commit** — `git commit -m "Start: theme hooks for the two-column menu"`.

---

### Task 4: The two-column menu

**Files:**
- Create: `app/src/main/java/org/handtop/desktop/shell/start/StartMenu.kt` (view, popup, programs adapter, icon cache), `shell/start/StartRules.kt`
- Modify: `DesktopActivity.kt` (`toggleStartMenu`; old `menuItem` removed if unused), `linux/LinuxApps.kt` (`fun lastScan(): List<LinuxApp>` = `known`), `res/values*/strings.xml`
- Test: `app/src/test/java/org/handtop/desktop/shell/start/StartRulesTest.kt`

**Interfaces:**
- Consumes: Task 2 (`StartCatalog`, `StartLists`, `StartItem`, `StartPage`), Task 3 hooks, `Shortcuts.MUSIC`, `DesktopIcons.builtIn(id)` for HandTop icons and names, `LinuxApps.scan/icon`, `LinuxEnv.isInstalled`, `showPopupMenu`, `Themes.current`, `Theme.panel/menuItemBackground/menuTextColors/divider/startMenuBand`, `StartBand`, `EditText.styleField()`.
- Produces:
  - `class StartMenu(context: Context, actions: StartMenu.Actions)` with `interface Actions { fun openHandTop(id: String); fun launch(app: LinuxApp); fun addToDesktop(shortcut: Shortcut, name: String); fun openSettings(); fun openAbout(); fun exitAll(); fun openLinuxSetup() }`, `val popup: PopupWindow`, `fun show(root: View, x: Int, fromBottom: Int, availableHeight: Int)`.
  - `object StartRules { fun hoverOpens(query: CharSequence): Boolean; fun menuHeight(chromePx: Int, tallestRows: Int, rowPx: Int, availablePx: Int): Int }` (`chromePx + tallestRows * rowPx`, at most `availablePx`).
  - Strings: `start_search`, `start_favorites`, `start_recent`, `start_all`, `start_favorites_empty`, `start_recent_empty`, `start_nothing_found`, `start_open`, `start_pin`, `start_unpin`, `start_to_desktop` (en/ru per the spec; reuse existing `apps_loading`, `apps_not_installed` and the Launchpad's setup button string).

- [ ] **Step 1: Write the failing tests** in `StartRulesTest`:

```kotlin
@Test fun hoverOpensOnlyWithoutQuery() { assertTrue(StartRules.hoverOpens("")); assertTrue(StartRules.hoverOpens("  ")); assertFalse(StartRules.hoverOpens("fi")) }
@Test fun shortMenuFitsItsContent() = assertEquals(100 + 4 * 40, StartRules.menuHeight(100, 4, 40, 900))
@Test fun longMenuStopsAtTheTaskbar() = assertEquals(900, StartRules.menuHeight(100, 300, 40, 900))
```

- [ ] **Step 2: Run to verify failure.** Run: `./gradlew :app:testDebugUnitTest --tests 'org.handtop.desktop.shell.start.StartRulesTest'`. Expected: compilation FAILS.
- [ ] **Step 3: Implement `StartRules`, then `StartMenu`** to the spec's «Меню», «Программы HandTop», «Избранное», «Недавние», «Поиск» (typing and taps; the physical keyboard and on-screen keyboard parts are Task 5) and «Темы». Decisions the spec leaves here:
  - Layout: header «HandTop» with the mark when `!startMenuBand`, `StartBand` on the left when it is (as today); search field styled like Music's (`styleField()` when bevelled, else `roundedRect(Palette.FIELD_BG, 8dp)`, `IME_FLAG_NO_EXTRACT_UI`); sections column 170 dp, text only (no section icons), rows 34 dp (30 dp when `startMenuBand`); programs column a `ListView` with rows 40 dp (36 dp when `startMenuBand`), icon 24 dp, single line, ellipsized, tooltip = `comment`; footer row: Settings, About, then Exit at the end (icons `ic_settings`, `ic_info`, `ic_power`), filled with `startFooterFill` and in `startFooterText` when set.
  - Height: `StartRules.menuHeight` over the tallest of Favorites, Recent, All programs and every section, fixed while open.
  - Icons: a process-wide cache in `StartMenu`'s companion (`appId@px` → `Bitmap`), filled on the scan worker for every program; a row with no bitmap shows `ic_app_generic`. Do not rely on `LinuxApps.icon`'s 64-entry cache for the whole list.
  - Opening: page `Favorites`, empty query; programs from `LinuxApps.lastScan()` at once, a worker runs `LinuxApps.scan` + icon decoding, then the menu rebuilds in place with `StartCatalog.keepPage` and the same query. No list yet → «Загрузка…» (`apps_loading`) in Linux pages. Not installed → All programs ends with `apps_not_installed` and the setup button (`actions.openLinuxSetup()`).
  - Sections: tap or click selects at once and clears the query; hover selects after 150 ms if `StartRules.hoverOpens(query)`; leaving the row cancels.
  - Programs: tap / click → launch (HandTop → `actions.openHandTop(id)`, Linux → `actions.launch(app)`) and dismiss. Long press or right click (context click) → `showPopupMenu`: `start_open`, `start_pin` / `start_unpin` (by `StartLists.favorites`), `start_to_desktop` (`Shortcut.BuiltIn(id)` with the name from `DesktopIcons.builtIn`, or `Shortcut.LinuxProgram(app.id, app.name)`). Pin/unpin refreshes the open list.
  - `DesktopActivity.toggleStartMenu` builds a `StartMenu`, shows it where today's menu shows (`x = taskbar x + 6 dp`, `fromBottom` as today, `availableHeight` = space above the taskbar − 12 dp), keeps `startMenu = menu.popup` and a new `startMenuView: StartMenu?` (cleared in the dismiss listener; Task 5 talks to it), `Popups.track`, `hideSystemBarsOfWindow`, `taskbar.showStartMenu` and the dismiss listener; `onDestroy` keeps dismissing it. The «Программы Linux» entry is gone from the menu.
- [ ] **Step 4: Run tests and build.** Run: `./gradlew :app:testDebugUnitTest` then `./gradlew :app:assembleDebug`. Expected: PASS, BUILD SUCCESSFUL.
- [ ] **Step 5: Device check in DeX** (install the debug build): every theme opens the menu as in the mockup; hover with the mouse opens sections without flicker on a diagonal move; right click on a program opens its menu; pin and unpin; «На рабочий стол» for a Linux program, a terminal and Music (Music opens from the desktop); a program started from the grid shows up in Recent; a section list in a debug build padded to 300 rows scrolls smoothly (`dumpsys gfxinfo`), then the padding is removed; a theme switch with the menu open does not crash.
- [ ] **Step 6: Commit** — `git commit -m "Start: the two-column menu"`.

---

### Task 5: Keyboards: physical keys and the on-screen keyboard

**Files:**
- Modify: `shell/start/StartMenu.kt`, `shell/start/StartRules.kt`, `DesktopActivity.kt` (insets listener forwards to the open menu)
- Test: `app/src/test/java/org/handtop/desktop/shell/start/StartRulesTest.kt`

**Interfaces:**
- Consumes: Task 4's `StartMenu`, `StartRules`.
- Produces: `fun StartRules.focusSearchOnOpen(keyboard: Int, hardKeyboardHidden: Int): Boolean` (true only for `Configuration.KEYBOARD_QWERTY` with `HARDKEYBOARDHIDDEN_NO`); `enum class EscapeResult { CLEAR_QUERY, CLOSE }` and `fun StartRules.onEscape(query: CharSequence): EscapeResult`; `fun StartMenu.onKeyboard(visible: Boolean, coverPx: Int)`.

- [ ] **Step 1: Write the failing tests:**

```kotlin
@Test fun searchTakesFocusOnlyWithAKeyboard() {
    assertTrue(StartRules.focusSearchOnOpen(Configuration.KEYBOARD_QWERTY, Configuration.HARDKEYBOARDHIDDEN_NO))
    assertFalse(StartRules.focusSearchOnOpen(Configuration.KEYBOARD_NOKEYS, Configuration.HARDKEYBOARDHIDDEN_YES))
    assertFalse(StartRules.focusSearchOnOpen(Configuration.KEYBOARD_QWERTY, Configuration.HARDKEYBOARDHIDDEN_YES))
}
@Test fun escapeClearsThenCloses() {
    assertEquals(EscapeResult.CLEAR_QUERY, StartRules.onEscape("fir"))
    assertEquals(EscapeResult.CLOSE, StartRules.onEscape(""))
}
```

- [ ] **Step 2: Run to verify failure.** Run: `./gradlew :app:testDebugUnitTest --tests 'org.handtop.desktop.shell.start.StartRulesTest'`. Expected: compilation FAILS.
- [ ] **Step 3: Implement.**
  - On open, focus the search field only if `focusSearchOnOpen(resources.configuration.keyboard, …hardKeyboardHidden)`; otherwise nothing has focus and no keyboard is requested.
  - Keys: Enter → the highlighted program, or the first in the right column; ↓ from the field into the list, ↑ ↓ move the highlight, ← → between columns; Esc per `onEscape`.
  - On-screen keyboard: `DesktopActivity`'s insets listener calls `startMenuView?.onKeyboard(imeVisible, ime.bottom)`; while visible, the menu hides the header (or band), the sections column and the footer and `popup.update`s itself to sit above the keyboard with the remaining height; when it hides, the full menu and its fixed height come back, the query kept. If the activity window does not receive IME insets while the popup has focus, listen on the popup's content view instead — record which one worked in the commit message.
- [ ] **Step 4: Run tests and build.** `./gradlew :app:testDebugUnitTest` and `./gradlew :app:assembleDebug`. Expected: PASS, BUILD SUCCESSFUL.
- [ ] **Step 5: Device check.** DeX with the keyboard: open Start and type at once; arrows, Enter, Esc twice. Phone screen (only after the user says the phone is free): opening Start shows no keyboard; tap the field → menu above the keyboard with results visible; close the keyboard → whole menu, query kept; the menu fits at 70 %.
- [ ] **Step 6: Commit** — `git commit -m "Start: physical keyboard and on-screen keyboard"`.

---

### Task 6: Docs and the full check

**Files:**
- Modify: `docs/ROADMAP.md` (new «Пуск» section, «Дальше»: портретный режим), `CHANGELOG.md` (Unreleased), the spec (status, «Как вышло»)

- [ ] **Step 1: Full run.** `./gradlew :app:testDebugUnitTest` and `./gradlew :app:assembleDebug`. Expected: all tests PASS (count in the report), BUILD SUCCESSFUL.
- [ ] **Step 2: The spec's «Что проверить на телефоне» list** on the device, item by item; install a small GUI program with apt (e.g. `galculator`), see it in its section after reopening Start, then `apt remove` it. Anything not checked (e.g. Linux not installed, if it could not be forced cheaply) goes in the spec's «Как вышло» as unverified.
- [ ] **Step 3: Docs.** ROADMAP (ru): what the menu does and where the code is; CHANGELOG (en) under Unreleased; spec status «сделано», «Как вышло» with what was checked and what was not.
- [ ] **Step 4: Commit** — `git commit -m "Docs: Start menu in two columns"`; then the final whole-branch review and the finishing skill (merge or PR is the user's choice).
