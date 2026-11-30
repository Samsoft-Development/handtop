# Portrait Mode Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** On the phone's own screen HandTop can stand upright (a setting: Landscape / Portrait / Automatic), and standing upright it works "like a phone": every window full screen, a compact taskbar, no dragging of desktop icons — for quick one-handed music, terminal and files.

**Architecture:** A pure, JVM-tested `shell/PhoneOrientation` decides the requested orientation and whether the desktop is in portrait mode; `DesktopActivity` applies it (on create, on a setting change, on Android's rotation lock change, on a configuration change) and tells the desktop's parts. `wm/DesktopArea` gets a portrait mode that maximizes windows and remembers their modes; the taskbar, status area, desktop icons and Start menu get compact behaviour. Rotation stays a configuration change (no activity re-creation); Linux keeps getting the size through `WaylandServer.updateDisplay`.

**Tech Stack:** Kotlin, Android views, `ActivityInfo.SCREEN_ORIENTATION_*`, `Settings.System.ACCELEROMETER_ROTATION` + `ContentObserver`, JUnit 4. No new dependencies.

**Spec:** `docs/superpowers/specs/2026-11-30-portrait-mode-design.md`

## Global Constraints

- English code, comments, commits, CHANGELOG; Russian ROADMAP and spec. Every new string in `res/values/` and `res/values-ru/`. Commits look like `Portrait: …` and end with the `Co-Authored-By:` line.
- Work on branch `portrait` from `main`. Commit after each task; ask the user before any push or merge.
- Setting: prefs `settings` (`Themes.PREFS`), key `orientation`: `landscape` | `portrait` | `auto`; missing or unknown → `landscape`.
- Requested orientation on the phone screen: Landscape → `SCREEN_ORIENTATION_SENSOR_LANDSCAPE`; Portrait → `SCREEN_ORIENTATION_SENSOR_PORTRAIT`; Automatic → `SCREEN_ORIENTATION_USER` while Android's auto-rotate is on, `SCREEN_ORIENTATION_LOCKED` while it is off. Anywhere else (DeX, monitor, tablet) → `SCREEN_ORIENTATION_UNSPECIFIED`.
- "Phone screen": not the desktop display (`UiScale.isDesktop` false) and the display's short side under 600 dp by the system's own density (not HandTop's scale). Tablets and an unfolded Fold: unchanged, no orientation group in Settings.
- Portrait mode = phone screen and the window taller than wide. Never on DeX or a monitor.
- Portrait mode: windows (not dialogs) maximized, their earlier modes remembered and given back on leaving; no move, resize, maximize toggle or snapping; desktop icons and widgets not draggable; «Упорядочить значки» hidden; taskbar window buttons icon only; tray keeps the keyboard button, the bell with its count, the battery icon and the time (network icons, battery percent, notification icons, the date line and the classic "Start" word hidden); Start menu at most 2/3 of the screen's height; open menus closed on rotation.
- Rotation never re-creates the activity and never stops terminals, Linux programs or music.
- Device checks on the phone's own screen only with the user's OK that the phone is free; DeX checks as before. Never let a test open Files at the phone root in a screenshot.

## Review Focus

1. Rotating while a window is mid-drag or mid-resize, or a dialog is open — the gesture ends cleanly, the dialog stays centred over its (now maximized) parent, nothing is left half-moved. Pinned by `DesktopArea.setPortrait` ending a gesture in progress (Task 3) and a rotate-during-drag device check (Task 3).
2. Phone ↔ DeX with portrait on (activity re-created) — DeX gets normal floating windows, the phone gets portrait back; no orientation forced on DeX. Pinned by `elsewhereTheSystemDecides` (Task 1) and the DeX check (Task 5).
3. Automatic with the rotation lock toggled while HandTop is open — locking freezes the current orientation, unlocking follows the sensor again, without a restart. Pinned by `automaticFollowsTheLock` (Task 1) and the observer check (Task 2).
4. Many windows or a large interface scale in portrait — the tray never goes past the screen edge, window buttons scroll. Pinned by the 130 % scale device check (Task 4).
5. A window opened in portrait, then landscape — it becomes a normal window of the default size, not a zero-size or off-screen one. Pinned by `windowOpenedInPortraitBecomesNormal` (Task 3).

---

### Task 1: The orientation model

**Files:**
- Create: `app/src/main/java/org/handtop/desktop/shell/PhoneOrientation.kt`
- Test: `app/src/test/java/org/handtop/desktop/shell/PhoneOrientationTest.kt`

**Interfaces:**
- Produces:
  - `enum class OrientationChoice(val key: String) { LANDSCAPE("landscape"), PORTRAIT("portrait"), AUTO("auto"); companion object { fun fromKey(key: String?): OrientationChoice } }` (null or unknown → `LANDSCAPE`).
  - `object PhoneOrientation`: `fun choice(context: Context): OrientationChoice`; `fun setChoice(context: Context, choice: OrientationChoice)`; `fun isPhoneScreen(desktop: Boolean, shortSidePx: Int, systemDpi: Int): Boolean` (`!desktop && shortSidePx * 160 / systemDpi < 600`); `fun requested(choice: OrientationChoice, phone: Boolean, rotationLocked: Boolean): Int`; `fun portraitDesktop(phone: Boolean, widthPx: Int, heightPx: Int): Boolean` (`phone && heightPx > widthPx`).

- [ ] **Step 1: Write the failing tests:**

```kotlin
@Test fun unknownChoiceIsLandscape() {
    assertEquals(OrientationChoice.LANDSCAPE, OrientationChoice.fromKey(null))
    assertEquals(OrientationChoice.LANDSCAPE, OrientationChoice.fromKey("sideways"))
    assertEquals(OrientationChoice.AUTO, OrientationChoice.fromKey("auto"))
}
@Test fun phoneIsUnder600dpBySystemDensity() {
    assertTrue(PhoneOrientation.isPhoneScreen(false, 1440, 600))   // S24 Ultra: 384 dp
    assertFalse(PhoneOrientation.isPhoneScreen(false, 1600, 320))  // tablet: 800 dp
    assertFalse(PhoneOrientation.isPhoneScreen(true, 1440, 600))   // DeX / monitor
}
@Test fun requestedOrientationOnThePhone() {
    assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, PhoneOrientation.requested(OrientationChoice.LANDSCAPE, true, false))
    assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT, PhoneOrientation.requested(OrientationChoice.PORTRAIT, true, true))
}
@Test fun automaticFollowsTheLock() {
    assertEquals(ActivityInfo.SCREEN_ORIENTATION_USER, PhoneOrientation.requested(OrientationChoice.AUTO, true, rotationLocked = false))
    assertEquals(ActivityInfo.SCREEN_ORIENTATION_LOCKED, PhoneOrientation.requested(OrientationChoice.AUTO, true, rotationLocked = true))
}
@Test fun elsewhereTheSystemDecides() =
    assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, PhoneOrientation.requested(OrientationChoice.PORTRAIT, false, false))
@Test fun portraitDesktopOnlyOnAPhoneStanding() {
    assertTrue(PhoneOrientation.portraitDesktop(true, 1440, 3120))
    assertFalse(PhoneOrientation.portraitDesktop(true, 3120, 1440))
    assertFalse(PhoneOrientation.portraitDesktop(false, 1080, 1920))
}
```

- [ ] **Step 2: Run to verify failure.** Run: `./gradlew :app:testDebugUnitTest --tests 'org.handtop.desktop.shell.PhoneOrientationTest'`. Expected: compilation FAILS (`OrientationChoice` unresolved).
- [ ] **Step 3: Implement** `PhoneOrientation.kt` as specified (prefs through `Themes.PREFS`, key `orientation`).
- [ ] **Step 4: Run to verify pass.** Same command, then `./gradlew :app:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Commit** — `git commit -m "Portrait: the orientation setting and rules"`.

---

### Task 2: Applying the orientation; the Settings group

**Files:**
- Modify: `DesktopActivity.kt` (apply, observer, settings wiring), `shell/SettingsContent.kt` (Display page group), `res/values*/strings.xml`

**Interfaces:**
- Consumes: Task 1.
- Produces: `DesktopActivity.applyOrientation()` (private: computes `phone` from `onDesktopDisplay`, the display's real short side and `systemDpi`; reads `Settings.System.ACCELEROMETER_ROTATION` (0 = locked); sets `requestedOrientation`); `SettingsContent` constructor params `phoneScreen: Boolean` and `chooseOrientation: (OrientationChoice) -> Unit`; strings `settings_orientation_title` («Ориентация на экране телефона» / "Orientation on the phone screen"), `settings_orientation_text` («Только на экране телефона; в DeX и на мониторе HandTop всегда горизонтальный.»), `settings_orientation_landscape` («Горизонтально»), `settings_orientation_portrait` («Вертикально»), `settings_orientation_auto` («Автоматически»).

- [ ] **Step 1: Implement.**
  - `applyOrientation()` runs in `onCreate` (before `setContentView`), from `chooseOrientation`, from a `ContentObserver` on `Settings.System.getUriFor(ACCELEROMETER_ROTATION)` registered in `onStart` and unregistered in `onStop`, and in `onConfigurationChanged` before the existing checks. The real short side comes from `windowManager.maximumWindowMetrics.bounds` (API 30+) or `display.getRealSize` below. Keep `sensorLandscape` in the manifest (a normal start does not turn).
  - Settings → Display: the group after "Interface scale", only when `phoneScreen`; three `context.choices(...)` like `themeChoices()`, selected = `PhoneOrientation.choice(context)`; choosing saves with `PhoneOrientation.setChoice` and calls `chooseOrientation`.
- [ ] **Step 2: Build and run the suite.** `./gradlew :app:testDebugUnitTest` and `./gradlew :app:assembleDebug`. Expected: PASS, BUILD SUCCESSFUL.
- [ ] **Step 3: Device check** (phone screen, after the user's OK; then DeX): each choice turns HandTop as set, without a restart and with a terminal and music going; Automatic with the lock off follows the phone, with the lock on stays as it is, and turning the lock off makes it follow again; on DeX the group is absent and nothing turns.
- [ ] **Step 4: Commit** — `git commit -m "Portrait: the setting turns HandTop on the phone screen"`.

---

### Task 3: Windows in portrait

**Files:**
- Create: `app/src/main/java/org/handtop/desktop/wm/PortraitWindows.kt`
- Modify: `wm/DesktopArea.kt`, `wm/DesktopWindow.kt`, `wm/WindowActions.kt`, `shell/Taskbar.kt` (window menu call), `DesktopActivity.kt` (tells the area)
- Test: `app/src/test/java/org/handtop/desktop/wm/PortraitWindowsTest.kt`, `wm/WindowActionsTest.kt`

**Interfaces:**
- Consumes: Task 1 `PhoneOrientation.portraitDesktop`.
- Produces: `object PortraitWindows { fun modeAfter(remembered: DesktopWindow.Mode?): DesktopWindow.Mode }` (`remembered ?: NORMAL`); `DesktopWindow.modeBeforePortrait: Mode?`; `DesktopWindow.portrait: Boolean` (hides the maximize button and makes the title's double tap and drag do nothing); `DesktopArea.portrait: Boolean` (setter enters/leaves); `windowActions(minimized, maximized, resizable, portrait: Boolean = false)` (no `MAXIMIZE` / `NORMAL_SIZE` in portrait).

- [ ] **Step 1: Write the failing tests:**

```kotlin
// PortraitWindowsTest
@Test fun leavingPortraitGivesBackTheModeBefore() {
    assertEquals(DesktopWindow.Mode.SNAP_LEFT, PortraitWindows.modeAfter(DesktopWindow.Mode.SNAP_LEFT))
    assertEquals(DesktopWindow.Mode.MAXIMIZED, PortraitWindows.modeAfter(DesktopWindow.Mode.MAXIMIZED))
}
@Test fun windowOpenedInPortraitBecomesNormal() = assertEquals(DesktopWindow.Mode.NORMAL, PortraitWindows.modeAfter(null))
// WindowActionsTest
@Test fun portraitWindowMenuHasNoSizeActions() =
    assertEquals(listOf(WindowAction.MINIMIZE, WindowAction.CLOSE), windowActions(minimized = false, maximized = true, resizable = true, portrait = true))
```

- [ ] **Step 2: Run to verify failure.** Run: `./gradlew :app:testDebugUnitTest --tests 'org.handtop.desktop.wm.*'`. Expected: compilation FAILS (`PortraitWindows` unresolved, `portrait` parameter unknown).
- [ ] **Step 3: Implement.**
  - `DesktopArea.portrait` setter: entering — end any move/resize in progress (as `endMove(cancelled = true)` does), then every window that is not a dialog stores `modeBeforePortrait = mode` and becomes `MAXIMIZED`; leaving — every such window gets `PortraitWindows.modeAfter(modeBeforePortrait)` and `modeBeforePortrait = null`; both set `window.portrait`. A dialog (has a parent or `!resizable`) is untouched and stays centred over its parent.
  - `addWindow`: in portrait a non-dialog window opens `MAXIMIZED` with `modeBeforePortrait = null` (its `bounds` are still placed as now, so leaving portrait gives it the default size).
  - `beginMove`, `beginResize`, `toggleMaximize`: do nothing in portrait; `snapModeAt` returns null.
  - `Taskbar.showWindowMenu` passes `portrait = area.portrait`.
  - `DesktopActivity`: after the window has a size and in `onConfigurationChanged`, `area.portrait = PhoneOrientation.portraitDesktop(phone, width, height)` from the desktop's current size.
- [ ] **Step 4: Run tests and build.** `./gradlew :app:testDebugUnitTest` and `./gradlew :app:assembleDebug`. Expected: PASS, BUILD SUCCESSFUL.
- [ ] **Step 5: Device check** (phone screen with the user's OK): open a terminal (floating), Music (snapped left) and Files with a safe folder; turn to portrait — all full screen, the title cannot be dragged, no maximize button; open About — full screen; a dialog (e.g. rename in Files) stays centred; turn back — terminal floating where it was, Music snapped left, About normal with the default size; rotate while dragging a window's title — no half-moved window.
- [ ] **Step 6: Commit** — `git commit -m "Portrait: windows full screen like on a phone"`.

---

### Task 4: Taskbar, tray, desktop icons and Start in portrait

**Files:**
- Modify: `shell/Taskbar.kt`, `shell/StatusArea.kt`, `shell/DesktopIcons.kt`, `DesktopActivity.kt` (desktop menu, Start height, closing popups), `shell/start/StartRules.kt`
- Test: `app/src/test/java/org/handtop/desktop/shell/start/StartRulesTest.kt`

**Interfaces:**
- Consumes: Task 3 `DesktopArea.portrait` (the activity's single source of the mode).
- Produces: `Taskbar.compact: Boolean` (window buttons without their label; the classic start button without its word); `StatusArea.compact: Boolean` (hides `networkGroup`, `batteryText`, `notifyIcons` and the clock's date line); `DesktopIcons.dragEnabled: Boolean`; `fun StartRules.portraitHeight(availablePx: Int, screenHeightPx: Int): Int` (`min(availablePx, screenHeightPx * 2 / 3)`).

- [ ] **Step 1: Write the failing test:**

```kotlin
@Test fun portraitStartIsAtMostTwoThirdsOfTheScreen() {
    assertEquals(2000, StartRules.portraitHeight(2900, 3000))
    assertEquals(1500, StartRules.portraitHeight(1500, 3000))
}
```

- [ ] **Step 2: Run to verify failure.** Run: `./gradlew :app:testDebugUnitTest --tests 'org.handtop.desktop.shell.start.StartRulesTest'`. Expected: compilation FAILS.
- [ ] **Step 3: Implement.**
  - The activity sets `taskbar.compact`, the tray's `compact`, `icons.dragEnabled = !portrait` whenever `area.portrait` changes, and dismisses every popup (`Popups.showing()`) on a rotation.
  - `Taskbar.compact` rebuilds the window buttons (label `GONE`, the full title stays the tooltip and content description); the window buttons stay in their `HorizontalScrollView`, so they scroll instead of pushing the tray off.
  - `DesktopIcons`: with `dragEnabled` false a press-and-move does not start a drag (tap, long press menu, right click as now), for icons and widgets.
  - `desktopMenu()`: no «Упорядочить значки» in portrait.
  - `toggleStartMenu`: in portrait the available height is `StartRules.portraitHeight(available, screen height)`.
- [ ] **Step 4: Run tests and build.** `./gradlew :app:testDebugUnitTest` and `./gradlew :app:assembleDebug`. Expected: PASS, BUILD SUCCESSFUL.
- [ ] **Step 5: Device check** (phone screen with the user's OK): taskbar in all four themes — icons only, keyboard button, bell, battery, time; with 8 windows the buttons scroll and the tray stays on screen; at 130 % interface scale the tray still fits; Start at most 2/3 high; an icon and a widget cannot be dragged and are back in their landscape places after turning back; the desktop menu has no «Упорядочить значки»; an open menu closes on rotation; the keyboard button still toggles the touchpad on a long press.
- [ ] **Step 6: Commit** — `git commit -m "Portrait: compact taskbar, fixed desktop icons, shorter Start"`.

---

### Task 5: Docs and the full check

**Files:**
- Modify: `docs/ROADMAP.md` (new section, «Дальше»), `CHANGELOG.md` (Unreleased), the spec (status, «Как вышло»)

- [ ] **Step 1: Full run.** `./gradlew :app:testDebugUnitTest` and `./gradlew :app:assembleDebug`. Expected: all PASS (count in the report), BUILD SUCCESSFUL.
- [ ] **Step 2: The spec's «Что проверить на телефоне» list** item by item (phone screen with the user's OK, DeX), including a Linux program (Wayland and X11) maximized in portrait and back, and phone (portrait) → DeX → phone.
- [ ] **Step 3: Docs.** ROADMAP (ru), CHANGELOG (en), spec status and «Как вышло» with what was checked and what was not.
- [ ] **Step 4: Commit** — `git commit -m "Docs: portrait mode"`; then the final whole-branch review and the finishing skill.
