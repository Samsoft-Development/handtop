# Taskbar temperatures (CPU, BATT) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The taskbar's status area shows `CPU 37°` and `BATT 24°`, coloured when the phone gets hot, with an on/off switch in Settings → Desktop.

**Architecture:** Pure Kotlin logic in `shell/Temperatures.kt` (which thermal zones are the CPU, parsing, the heat levels, the battery reading) plus a file reader over `/sys/class/thermal` that takes its root as a parameter, so all of it runs in JVM tests. `StatusArea` gets one more group fed by a background `HandlerThread` (CPU every 2 s), the battery broadcast it already receives, and `PowerManager`'s thermal status listener (Android 10+). Two new theme colours give the warning and danger tints.

**Tech Stack:** Kotlin, Android Views (no Compose), JUnit 4 JVM tests (`./gradlew testDebugUnitTest`).

**Spec:** `docs/superpowers/specs/2026-12-14-taskbar-temperatures-design.md`

## Global Constraints

- No root, no new permissions; minSdk 26 (thermal status only on API 29+, else the CPU colour stays normal).
- Labels exactly `CPU %1$d°` and `BATT %1$d°` (same in Russian), whole degrees Celsius, rounded half up.
- CPU value: the hottest zone whose `type` contains `cpu` (any case) or equals `BIG`, `MID` or `LITTLE` (any case); `temp` in millidegrees; values ≤ 0 °C or ≥ 150 °C dropped.
- CPU colour: warning at `PowerManager.THERMAL_STATUS_MODERATE`, danger at `THERMAL_STATUS_SEVERE` and above.
- BATT colour: warning from 40 °C, danger from 45 °C. `EXTRA_TEMPERATURE` is in tenths of a degree.
- CPU read every 2000 ms while the taskbar's window is visible; never on the main thread.
- Setting: Settings → Desktop, default on, the taskbar changes at once. Portrait (compact) hides the group.
- Tooltips: "Processor temperature (the hottest core)" / «Температура процессора (самое горячее ядро)», "Battery temperature" / «Температура батареи». A tap opens Android's battery settings (`ACTION_POWER_USAGE_SUMMARY`), like the battery icon.

## Review Focus

1. A phone where `/sys/class/thermal` is closed, missing, or has no CPU zone: no CPU label, BATT still shown, no crash, no error logged every 2 s. (Task 1: `missingRootGivesNoZones`, `noCpuZoneGivesNull`.)
2. A CPU zone that later returns garbage (`-273000`, empty, text, read error): skipped, the others still give a value. (Task 1: `brokenZoneIsSkipped`, `unreadableTempIsSkipped`.)
3. A battery that reports no temperature, or a cold one below 0 °C: no BATT label for the first, `BATT -3°` for the second. (Task 1: `missingBatteryTemperatureGivesNull`, `freezingBatteryIsShown`.)
4. Theme switch / scale change re-creates the desktop: the old status area's thread and listeners are gone (HandTop had an activity leak of this kind). (Task 3 step 6: thread count after 4 theme switches.)
5. Glossy's gradient tray and Classic's grey bar: both new colours readable and different from each other and from the normal text. (Task 2: readability at every `TASKBAR_STOPS` and `TRAY_STOPS`, `hotColoursDiffer`.)

---

### Task 1: Temperature logic and the thermal zone reader

**Files:**
- Create: `app/src/main/java/am/samsoft/handtop/shell/Temperatures.kt`
- Test: `app/src/test/java/am/samsoft/handtop/shell/TemperaturesTest.kt`

**Interfaces:**
- Produces:
  - `enum class Heat { NORMAL, WARNING, DANGER }`
  - `object Temperatures`:
    - `fun isCpuZone(type: String): Boolean`
    - `fun zoneCelsius(raw: String): Double?` (millidegrees text → °C, null if not a number or out of (0, 150))
    - `fun cpuHeat(thermalStatus: Int): Heat`
    - `fun batteryCelsius(tenths: Int): Double?` (`Int.MIN_VALUE` = extra missing → null; outside −40..100 °C → null)
    - `fun batteryHeat(celsius: Double): Heat`
    - `fun degrees(celsius: Double): Int` (rounded half up: 24.5 → 25, −2.5 → −2)
  - `class ThermalZones(root: File = File("/sys/class/thermal"))`:
    - `fun cpuTempFiles(): List<File>` — scans `thermal_zone*` once per call: the `temp` files of zones whose `type` is a CPU zone and whose `temp` reads valid now; any IO error → that zone left out; missing root → empty.
    - `fun hottestCpu(files: List<File>): Int?` — reads each file, drops failures and invalid values, returns `degrees(max)` or null.

- [ ] **Step 1: Write the failing tests** (`TemperaturesTest`, JUnit 4, `@get:Rule val tmp = TemporaryFolder()`, a helper `zone(n, type, temp?)` that writes `thermal_zone$n/type` and, unless null, `thermal_zone$n/temp`)

```kotlin
@Test fun qualcommAndOtherCpuNamesAreCpuZones() {
    for (t in listOf("cpu-1-0-0", "cpuss-2", "CPU_BIG", "mtktscpu", "BIG", "mid", "Little")) assertTrue(t, Temperatures.isCpuZone(t))
    for (t in listOf("gpuss-0", "battery", "xo-therm", "ddr", "skin")) assertFalse(t, Temperatures.isCpuZone(t))
}
@Test fun millidegreesBecomeCelsius() {
    assertEquals(37.4, Temperatures.zoneCelsius("37400\n")!!, 1e-9)
    assertNull(Temperatures.zoneCelsius("-273000"))
    assertNull(Temperatures.zoneCelsius("0"))
    assertNull(Temperatures.zoneCelsius("150000"))
    assertNull(Temperatures.zoneCelsius(""))
    assertNull(Temperatures.zoneCelsius("n/a"))
}
@Test fun cpuHeatFollowsAndroid() {
    assertEquals(Heat.NORMAL, Temperatures.cpuHeat(PowerManager.THERMAL_STATUS_NONE))
    assertEquals(Heat.NORMAL, Temperatures.cpuHeat(PowerManager.THERMAL_STATUS_LIGHT))
    assertEquals(Heat.WARNING, Temperatures.cpuHeat(PowerManager.THERMAL_STATUS_MODERATE))
    assertEquals(Heat.DANGER, Temperatures.cpuHeat(PowerManager.THERMAL_STATUS_SEVERE))
    assertEquals(Heat.DANGER, Temperatures.cpuHeat(PowerManager.THERMAL_STATUS_SHUTDOWN))
}
@Test fun batteryThresholds() {
    assertEquals(Heat.NORMAL, Temperatures.batteryHeat(39.9))
    assertEquals(Heat.WARNING, Temperatures.batteryHeat(40.0))
    assertEquals(Heat.DANGER, Temperatures.batteryHeat(45.0))
}
@Test fun missingBatteryTemperatureGivesNull() {
    assertNull(Temperatures.batteryCelsius(Int.MIN_VALUE))
    assertNull(Temperatures.batteryCelsius(1500)) // 150 °C: not a real reading
    assertEquals(24.6, Temperatures.batteryCelsius(246)!!, 1e-9)
}
@Test fun freezingBatteryIsShown() {
    assertEquals(-3, Temperatures.degrees(Temperatures.batteryCelsius(-30)!!))
}
@Test fun degreesRoundHalfUp() {
    assertEquals(25, Temperatures.degrees(24.5)); assertEquals(24, Temperatures.degrees(24.4)); assertEquals(-2, Temperatures.degrees(-2.5))
}
@Test fun hottestCpuZoneWins() {
    zone(0, "aoss-0", "24100"); zone(1, "cpuss-0", "27200"); zone(2, "cpu-2-1-1", "37400"); zone(3, "battery", "60000")
    val z = ThermalZones(tmp.root)
    assertEquals(37, z.hottestCpu(z.cpuTempFiles()))
}
@Test fun missingRootGivesNoZones() {
    val z = ThermalZones(File(tmp.root, "nothing-here"))
    assertTrue(z.cpuTempFiles().isEmpty()); assertNull(z.hottestCpu(emptyList()))
}
@Test fun noCpuZoneGivesNull() {
    zone(0, "battery", "30000"); zone(1, "gpuss-0", "50000")
    val z = ThermalZones(tmp.root)
    assertTrue(z.cpuTempFiles().isEmpty())
}
@Test fun brokenZoneIsSkipped() {
    zone(0, "cpu-0-0-0", "-273000"); zone(1, "cpu-0-1-0", "31000"); zone(2, "cpu-0-2-0", null)
    val z = ThermalZones(tmp.root)
    val files = z.cpuTempFiles()
    assertEquals(1, files.size)                       // only the zone that reads valid now
    File(tmp.root, "thermal_zone1/temp").writeText("garbage")
    assertNull(z.hottestCpu(files))                    // later garbage: no value, no throw
}
@Test fun unreadableTempIsSkipped() {
    zone(0, "cpu-0-0-0", "33000"); zone(1, "cpu-0-1-0", "35000")
    val z = ThermalZones(tmp.root)
    val files = z.cpuTempFiles()
    File(tmp.root, "thermal_zone1/temp").delete()     // a read error after the scan
    assertEquals(33, z.hottestCpu(files))
}
```

- [ ] **Step 2: Run the tests to see them fail**

Run: `./gradlew testDebugUnitTest --tests "am.samsoft.handtop.shell.TemperaturesTest"`
Expected: FAIL — compilation errors, `Temperatures`, `Heat`, `ThermalZones` unresolved.

- [ ] **Step 3: Implement `Temperatures.kt`** with the Interfaces above. `cpuHeat` compares with `PowerManager.THERMAL_STATUS_MODERATE` / `THERMAL_STATUS_SEVERE` (compile-time constants). `degrees` = `floor(c + 0.5).toInt()`. Reads use `File.readText()` inside `try { } catch (_: IOException) { }` (also `SecurityException`); zones listed with `listFiles { f -> f.name.startsWith("thermal_zone") }` (null → empty). KDoc: why sysfs (no public CPU temperature API), measured on S24 Ultra (81 zones, 23 CPU).

- [ ] **Step 4: Run the tests to see them pass**

Run: `./gradlew testDebugUnitTest --tests "am.samsoft.handtop.shell.TemperaturesTest"`
Expected: PASS, 12 tests.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/am/samsoft/handtop/shell/Temperatures.kt app/src/test/java/am/samsoft/handtop/shell/TemperaturesTest.kt
git commit -m "Taskbar temperatures: which sensors are the processor, heat levels, battery reading"
```

### Task 2: Warning and danger colours for the taskbar in every theme

**Files:**
- Modify: `app/src/main/java/am/samsoft/handtop/ui/Theme.kt` (colours class), `ModernTheme.kt`, `SoftTheme.kt`, `ClassicTheme.kt`, `GlossyTheme.kt`, `Ui.kt` (Palette)
- Test: `app/src/test/java/am/samsoft/handtop/ui/ThemeTest.kt`

**Interfaces:**
- Produces: colours `taskbarHot: Int`, `taskbarDanger: Int` (next to `taskbarWarning`, KDoc "a temperature on the taskbar: getting hot / too hot"); `Palette.TASKBAR_HOT`, `Palette.TASKBAR_DANGER`; `fun Palette.heatColor(heat: Heat): Int` in `Ui.kt` (NORMAL → `TASKBAR_TEXT`).
- Starting values (tune only if a readability test fails; keep the hue): Modern and Soft hot `0xFFFFB454`, danger `0xFFFF6B6B`; Classic hot `0xFF704000`, danger `0xFFA00000`; Glossy hot `0xFFFFF2B3`, danger `0xFFFFC8C8`.

- [ ] **Step 1: Write the failing tests** in `ThemeTest`: in `modernIsReadable`/`classicIsReadable`/`softIsReadable` (or their equivalents) add `assertReadable("taskbarHot", taskbarHot, taskbar)` and `assertReadable("taskbarDanger", taskbarDanger, taskbar)`; in `glossyIsReadableAtEveryStop` add both for every `s in TASKBAR_STOPS + TRAY_STOPS`; and

```kotlin
@Test fun hotColoursDiffer() {
    for (t in listOf(ModernTheme, SoftTheme, ClassicTheme, GlossyTheme)) with(t.colors) {
        assertEquals(3, setOf(taskbarText, taskbarHot, taskbarDanger).size)
    }
}
```

- [ ] **Step 2: Run to see them fail**

Run: `./gradlew testDebugUnitTest --tests "am.samsoft.handtop.ui.ThemeTest"`
Expected: FAIL — `taskbarHot` / `taskbarDanger` unresolved.

- [ ] **Step 3: Add the two colours** to the colours class, the four themes (values above) and Palette.

- [ ] **Step 4: Run to see them pass**

Run: `./gradlew testDebugUnitTest --tests "am.samsoft.handtop.ui.ThemeTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/am/samsoft/handtop/ui app/src/test/java/am/samsoft/handtop/ui/ThemeTest.kt
git commit -m "Themes: warning and danger colours for temperatures on the taskbar"
```

### Task 3: The taskbar group and its switch in Settings

**Files:**
- Modify: `app/src/main/java/am/samsoft/handtop/shell/StatusArea.kt`, `app/src/main/java/am/samsoft/handtop/shell/SettingsContent.kt`, `app/src/main/res/values/strings.xml`, `app/src/main/res/values-ru/strings.xml`
- Create: `app/src/main/java/am/samsoft/handtop/shell/TaskbarTemperatures.kt`

**Interfaces:**
- Consumes: Task 1 (`Temperatures`, `ThermalZones`, `Heat`), Task 2 (`Palette.heatColor`).
- Produces: `object TaskbarTemperatures { const val KEY = "taskbar_temperatures"; fun enabled(context: Context): Boolean /* default true */; fun setEnabled(context: Context, on: Boolean) }` in `SettingsContent.PREFS` (as `LinuxKeysBar.enabled`).
- Strings (EN / RU): `status_cpu_temp` = `CPU %1$d°` and `status_batt_temp` = `BATT %1$d°` (`translatable="false"`); `status_cpu_temp_tip` = "Processor temperature (the hottest core)" / «Температура процессора (самое горячее ядро)»; `status_batt_temp_tip` = "Battery temperature" / «Температура батареи»; `settings_temps_title` = "Temperatures on the taskbar" / «Температуры на панели задач»; `settings_temps_text` = "The processor's hottest core and the battery, in °C, next to the battery icon. They turn orange when the phone starts to slow itself down and red when it slows down a lot (the battery: from 40 °C and 45 °C)." / «Самое горячее ядро процессора и батарея, в °C, рядом со значком батареи. Становятся оранжевыми, когда телефон начинает себя замедлять, и красными, когда замедляет сильно (батарея — от 40 °C и от 45 °C).»; `settings_temps_check` = "Show temperatures" / «Показывать температуры»; `settings_temps_on` / `_off` = On/Off, «Включены» / «Выключены».

- [ ] **Step 1: `TaskbarTemperatures.kt`** with the Interfaces above.

- [ ] **Step 2: StatusArea group.** `tempGroup = group(R.string.status_battery_settings) { openSettings(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }` added between `networkGroup` and `batteryGroup`, holding `cpuText` and `battText` (`label("", 13f)`, own tooltips). Visibility: group shown only if enabled, not `compact`, and at least one label has a value; each label `GONE` without a value. Battery: in `onBattery`, `Temperatures.batteryCelsius(intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE))` → text + `Palette.heatColor(Temperatures.batteryHeat(c))`. Thermal status: on API 29+ keep `cpuHeat` from `getCurrentThermalStatus()` and an `OnThermalStatusChangedListener` (added on attach, removed on detach). CPU: a `HandlerThread("taskbar-temperatures")` started on attach and quit on detach; the zone list is scanned once on that thread, then `hottestCpu` every 2000 ms; each result posted to `main`. Polling runs only while `windowVisibility == VISIBLE` (start/stop in `onWindowVisibilityChanged`) and the setting is on. A `SharedPreferences.OnSharedPreferenceChangeListener` (held in a field) for `TaskbarTemperatures.KEY` registered on attach, unregistered on detach.

- [ ] **Step 3: Settings → Desktop.** A group after the theme: `settings_temps_title`, `settings_temps_text`, an `OnOff` like `touchpad` that calls `TaskbarTemperatures.setEnabled(context, !enabled)` and refreshes its own status.

- [ ] **Step 4: Build and run all tests**

Run: `./gradlew assembleDebug testDebugUnitTest`
Expected: BUILD SUCCESSFUL; all tests pass (558 + Task 1 + Task 2 new ones), 3 skipped.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/am/samsoft/handtop/shell app/src/main/res/values/strings.xml app/src/main/res/values-ru/strings.xml
git commit -m "Taskbar: processor and battery temperatures, with a switch in Settings"
```

- [ ] **Step 6: Phone check (DeX, debug APK; temperature monitor running)**
  1. Taskbar shows `CPU NN°  BATT NN°` between the network icons and the battery; CPU matches `adb shell` max of the CPU zones within a few degrees and changes within ~2 s.
  2. `adb shell cmd thermalservice override-status 2` → CPU label orange; `3` → red; `adb shell cmd thermalservice reset` → normal (always reset).
  3. Settings → Desktop → switch off → group gone at once; on → back.
  4. Switch the theme 4 times (end on the user's Soft): `adb shell ps -T -p <HandTop pid> | grep -c taskbar-temp` = 1; the colours readable in each theme (screenshot per theme).
  5. HandTop in the background for 10 s, back: labels update again.
  Expected: all five hold; portrait (phone screen) is not checked (DeX only).

### Task 4: Roadmap

**Files:**
- Modify: `docs/ROADMAP.md` (new section before "### 4. Интеграция": what was added, where the numbers come from, the thermal status colours, the phone check, what is not checked), spec status line → «выполнено».

- [ ] **Step 1: Write the section and commit**

```bash
git add docs/ROADMAP.md docs/superpowers/specs/2026-12-14-taskbar-temperatures-design.md
git commit -m "ROADMAP: temperatures on the taskbar"
```
