# Windows Programs, Stage 3 (Microsoft Office 2010) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Office 2010 works right after installation with no manual tweaks:
- licensing is stable and PowerPoint opens;
- Office windows have a normal light title bar with their buttons;
- a screen-sized window no longer hides HandTop's taskbar;
- Office entries in Start have icons.

**Architecture:** Four small, independent changes.
- box64 settings per program go into the Windows package as `etc/box64rc`, and `bin/wine` points `BOX64_RCFILE` at it. This means package revision 7.
- Wine per-program settings (`AppDefaults`) join `WindowsPrefix.registry()`, which HandTop already re-imports when it changes.
- The compositor decides what a `set_fullscreen` means at the next commit, using the window geometry:
  - a window larger than the screen on both axes is a framed Windows window, so it is maximized;
  - anything else gets full screen, as before.
- The Start menu takes the first icon file that exists: the shortcut's own icon, else the program's.

**Tech Stack:** Kotlin and JUnit 4 (`unitTests.isReturnDefaultValues = true`: pure logic uses plain types). HandTop's Wayland server. The POSIX `sh` package scripts, built on the phone in HandTop's Debian 13 by `native/windows/build-windows.sh`. Wine 11.0 (Kron4ek, WoW64) and box64 0.4.4.

**Spec:** `docs/superpowers/specs/2026-12-12-windows-stage3-office-design.md`

## Global Constraints

- No root, proot. Wine 11.0 and box64 0.4.4 stay; only `PACKAGE_REVISION` goes from 6 to 7 (`VERSION=11.0-0.4.4-7`).
- Exact values from the spike, unchanged:
  - `[OSPPSVC.EXE]` `BOX64_NODYNAREC=0x60000000-0x80000000`;
  - `[setup.exe]` `BOX64_DYNAREC_SAFEFLAGS=2` and `BOX64_DYNAREC_CALLRET=0`;
  - PowerPoint `riched20` = `native,builtin`;
  - Office programs `Version` = `win7`.
- Office programs that get `win7`: `WINWORD.EXE`, `EXCEL.EXE`, `POWERPNT.EXE`, `OUTLOOK.EXE`, `MSACCESS.EXE`, `MSPUB.EXE`, `ONENOTE.EXE`, `INFOPATH.EXE`, `GROOVE.EXE`, `VISIO.EXE`, `WINPROJ.EXE`. No prefix-wide version change.
- `bin/wine` keeps a `BOX64_RCFILE` the user set. HandTop never writes `~/.box64rc` or `/etc/box64.box64rc`.
- The framed-window rule applies only to xdg toplevels (Wine and native Wayland). X11's explicit `_NET_WM_STATE_FULLSCREEN` is untouched. Units: window geometry × `pixelScale` against `WaylandServer.outputWidth` / `outputHeight`, all in pixels.
- Publishing the release `windows-11.0-0.4.4-7`, any push, PR, app release, Discord or site text: only with the user's OK (public texts shown first).
- Never `git add` the `office2010/` folder. Stage files by path.
- Phone rules:
  - DeX only; never screenshot display 0.
  - Check awake, no keyguard and HandTop focus before taps.
  - No personal content in screenshots; save dialogs are used blind.
  - Run the per-minute temperature monitor during long tests and report start → peak → end.
  - Stop heavy loads at thermal status ≥ 3.
  - Stop only programs I started.

## Review Focus

- **A Wine program in a window larger than the desktop.** For example, a game in windowed mode at 1920×1080 with borders on a 1920×986 desktop. It used to go full screen; now it is maximized into the work area. Expected: still usable, taskbar visible, no resize loop between Wine and HandTop.
- **Portrait mode.** Windows are always full there (`PortraitWindows.clientMaximized`). The rule must not leave a portrait window in a mode it cannot leave.
- **A request still pending while the desktop changes size** (DeX window resized, rotation). The decision uses the output size at commit time, not at request time.
- **`unset_fullscreen` arriving before the deciding commit.** The pending request is dropped and the window stays as it is.
- **A user's own `~/.box64rc` with an `[OSPPSVC.EXE]` section.** The user's values win (box64 gives `~/.box64rc` the higher priority); HandTop does not interfere.

Tests for the first, third and fourth items are in Task 4. The second and fifth are checked on the device in Task 5.

---

### Task 1: box64 settings in the Windows package (revision 7)

**Files:**
- Create: `native/windows/box64rc`
- Modify: `native/windows/bin/wine` (export `BOX64_RCFILE`), `native/windows/build-windows.sh` (copy it to `etc/box64rc`, `PACKAGE_REVISION=7`), `native/windows/README.md` (a table row and the `etc/` line under "Inside Linux")

**Interfaces:**
- Produces:
  - the package file `/opt/handtop-windows/etc/box64rc`;
  - the asset `handtop-windows-11.0-0.4.4-7-arm64.tar.xz` with its size and SHA-256, which Task 5 pins.

- [ ] **Step 1: Write `native/windows/box64rc`.** Each section has an English comment with the reason. Content:

```
[OSPPSVC.EXE]
BOX64_NODYNAREC=0x60000000-0x80000000

[setup.exe]
BOX64_DYNAREC_SAFEFLAGS=2
BOX64_DYNAREC_CALLRET=0
```

  The comments say:
  - Office's license service runs code that its protection library `OSPPOBJS.DLL` decrypts. The library's preferred base is 0x6F000000; it was seen at 0x7AFC0000. The dynarec sometimes mistranslates that code, so the service crashed in about half of the runs. The interpreter for this range went 11/11 at the same speed. Nothing else of the service lives there.
  - Office's installer completes only with these two settings.
  - Wine shows box64 each Windows program's `.exe` name, and that is how the sections match.
  - The user's `~/.box64rc` still applies on top.

- [ ] **Step 2: `bin/wine`:** after the `BOX64_LOG` line, add `export BOX64_RCFILE="${BOX64_RCFILE:-$HT/etc/box64rc}"`. The comment explains:
  - box64 then reads this file instead of `/etc/box64.box64rc` or its built-in list, which only covers Linux games and Steam;
  - `~/.box64rc` is still read after it.

- [ ] **Step 3: `build-windows.sh`:**
  - `mkdir -p "$PKG/etc"`;
  - `cp "$HERE/box64rc" "$PKG/etc/box64rc"`;
  - `PACKAGE_REVISION=7`.

  Update the README table: add a row "Office's license service crashes under the dynarec → `etc/box64rc`".

- [ ] **Step 4: Build on the phone.** Copy `native/windows` to the phone, then in the Debian terminal run `sh build-windows.sh` with the cached sources (`BOX64_TARBALL`, `WINE_TARBALL`, `LIBGCC_DEB`, if still in `/root/windows-build`).
  Expected: the last line `handtop-windows-11.0-0.4.4-7-arm64.tar.xz <size> <sha256>`.

- [ ] **Step 5: Try it unpublished.**
  1. Move the spike's `/root/.box64rc` away to `/root/HandTop-Office/spike.box64rc`; it is mine.
  2. Unpack the asset over `/opt/handtop-windows`, keeping the `READY` mark.
  3. Run `ospptest32.exe` five times through plain `/opt/handtop-windows/bin/wine`, with no `BOX64_RCFILE` in the environment. Restart Wine before each run (`handtop-windows stop`) and set `BOX64_LOG=1` on the first run only. Do not use `osppbench.sh`: it sets its own `BOX64_RCFILE`.

  Expected:
  - the first log contains `Applied settings from rcfile` for `OSPPSVC.EXE`;
  - five times `RESULT ok`.

- [ ] **Step 6: Commit** `native/windows/box64rc`, `native/windows/bin/wine`, `native/windows/build-windows.sh`, `native/windows/README.md`: "Windows package 7: box64 settings for Office's license service and installer".

### Task 2: Wine settings for Office programs

**Files:**
- Modify: `app/src/main/java/am/samsoft/handtop/windows/WindowsPrefix.kt` (`registry()`, new `OFFICE_PROGRAMS`)
- Test: `app/src/test/java/am/samsoft/handtop/windows/WindowsPrefixTest.kt`

**Interfaces:**
- Produces: `WindowsPrefix.OFFICE_PROGRAMS: List<String>` (the 11 names from Global Constraints, upper case). `registry()` grows; `registryOutdated` then re-imports it into existing prefixes by itself.

- [ ] **Step 1: Write the failing tests** in `WindowsPrefixTest`:
  - `powerPointUsesOfficesRichEdit`: `registry()` contains the line `[HKEY_CURRENT_USER\Software\Wine\AppDefaults\POWERPNT.EXE\DllOverrides]` directly followed by `"riched20"="native,builtin"`.
  - `officeProgramsSeeWindows7`: for every name in `WindowsPrefix.OFFICE_PROGRAMS`, `registry()` has `[HKEY_CURRENT_USER\Software\Wine\AppDefaults\<name>]` directly followed by `"Version"="win7"`. `OFFICE_PROGRAMS` has 11 entries and includes `WINWORD.EXE`, `EXCEL.EXE`, `POWERPNT.EXE`.
  - `noPrefixWideVersion`: `registry()` has no `"Version"=` line outside an `AppDefaults\` key.

- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "am.samsoft.handtop.windows.WindowsPrefixTest"`. Expected: FAIL (unresolved `OFFICE_PROGRAMS`).

- [ ] **Step 3: Implement.** Add the keys to `registry()` after the Direct3D block, each with a short comment:
  - Wine bug 14980: PowerPoint needs Office's own RichEdit;
  - Office 2010 on "Windows 8.1+" assumes Aero glass, so it paints a black title bar and leaves the buttons to Windows.

  Keep REGEDIT4 and CRLF as now.

- [ ] **Step 4: Run** `.\gradlew.bat :app:testDebugUnitTest`. Expected: all pass.

- [ ] **Step 5: Commit** both files: "Wine settings for Office: RichEdit for PowerPoint, Windows 7 for Office programs".

### Task 3: Start menu icons when the shortcut's icon file is missing

**Files:**
- Modify: `app/src/main/java/am/samsoft/handtop/windows/WindowsMenu.kt` (`iconSource` → `iconSources`, new `iconOnDisk`, used by `icon()`)
- Test: `app/src/test/java/am/samsoft/handtop/windows/WindowsMenuTest.kt`

**Interfaces:**
- Produces:
  - `fun iconSources(s: Shortcut): List<String>`: the shortcut's icon if `.ico` or `.exe`, then the target if `.exe`, without duplicates and in that order;
  - `fun iconOnDisk(rootfs: File, s: Shortcut): String?`: the Windows path of the first source whose `WindowsPrefix.linuxPath` exists.

- [ ] **Step 1: Write the failing tests:**
  - Update the five existing `iconSource` assertions to `iconSources`. For example, `bat` → `listOf("C:\\AC\\favicon.ico")`, `exe` → `listOf("C:\\7-Zip\\7zFM.exe")`, `plain` → `emptyList()`.
  - New `officeIconFallsBackToProgram`: a temp rootfs with `root/.wine/drive_c/Program Files (x86)/Microsoft Office/Office14/EXCEL.EXE` (any bytes) and an empty folder `root/.wine/drive_c/windows/Installer/{90140000-0011-0000-0000-0000000FF1CE}`. The shortcut has icon `C:\windows\Installer\{90140000-0011-0000-0000-0000000FF1CE}\xlicons.exe` and target `C:\Program Files (x86)\Microsoft Office\Office14\EXCEL.EXE`. Then `iconOnDisk` returns the target.
  - New `shortcutIconWinsWhenPresent`: with `xlicons.exe` also on disk, `iconOnDisk` returns the icon path.
  - New `noIconOnDisk`: with neither file, it returns null.

- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "am.samsoft.handtop.windows.WindowsMenuTest"`. Expected: FAIL.

- [ ] **Step 3: Implement.** `icon()` uses `iconOnDisk(rootfs, s)` in place of `iconSource` + `linuxPath`. The `.ico` and `.exe` branches stay as they are. Update the KDoc: Office's shortcuts point into `C:\windows\Installer\{product}`, which Wine's installer leaves empty.

- [ ] **Step 4: Run** `.\gradlew.bat :app:testDebugUnitTest`. Expected: all pass.

- [ ] **Step 5: Commit** both files: "Start menu: take the program's icon when the shortcut's icon file is missing (Office)".

### Task 4: A screen-sized framed window is maximized, not full screen

**Files:**
- Create: `app/src/main/java/am/samsoft/handtop/wayland/FullscreenRequest.kt`
- Modify:
  - `app/src/main/java/am/samsoft/handtop/wayland/XdgShell.kt` (`XdgToplevel`: requests 11 and 12, `committed()`);
  - `app/src/main/java/am/samsoft/handtop/wayland/Toplevel.kt` (`wantsMaximized`, default false);
  - `app/src/main/java/am/samsoft/handtop/DesktopActivity.kt` (at map: maximize when `wantsMaximized`).
- Test: `app/src/test/java/am/samsoft/handtop/wayland/FullscreenRequestTest.kt`

**Interfaces:**
- Produces:
  - `object FullscreenRequest { enum class Outcome { FULLSCREEN, MAXIMIZE, WAIT }; fun resolve(width: Int, height: Int, screenWidth: Int, screenHeight: Int): Outcome }`. All values are in pixels.
  - `Toplevel.wantsMaximized: Boolean`.

- [ ] **Step 1: Write the failing test** `FullscreenRequestTest`:
  - `resolve(1928, 994, 1920, 986) == MAXIMIZE` (PowerPoint, from the trace);
  - `resolve(1920, 986, 1920, 986) == FULLSCREEN` (game at screen size);
  - `resolve(640, 480, 1920, 986) == FULLSCREEN` (low-resolution game, scaled by viewport);
  - `resolve(1928, 900, 1920, 986) == FULLSCREEN` (larger on one axis only);
  - `resolve(0, 0, 1920, 986) == WAIT` (no geometry yet);
  - `resolve(1928, 994, 0, 0) == FULLSCREEN` (screen unknown: the old behaviour).

- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "am.samsoft.handtop.wayland.FullscreenRequestTest"`. Expected: FAIL.

- [ ] **Step 3: Implement `FullscreenRequest`.** KDoc: Wine treats any non-maximized window that covers its screen as full screen, and has no taskbar work area on Wayland. A framed Windows window as big as the screen hangs over every edge; a game's full-screen surface does not.

- [ ] **Step 4: Wire `XdgToplevel`.**
  - Request 11 (`set_fullscreen`) only records a pending request.
  - Request 12 (`unset_fullscreen`) drops any pending request, clears `wantsFullscreen` and `wantsMaximized`, and calls `view?.setFullscreen(false)` as now.
  - In `committed()`, before the map/unmap logic and after the initial-configure branch, resolve a pending request:
    - geometry = `xdg.visibleGeometry()` × `pixelScale`; screen = `client.server.outputWidth` / `outputHeight`;
    - `WAIT` keeps it pending;
    - `FULLSCREEN` sets `wantsFullscreen` and calls `view?.setFullscreen(true)`;
    - `MAXIMIZE` sets `wantsMaximized` and calls `view?.setMaximized(true)`.
  - `DesktopActivity`, at map: after the existing `if (toplevel.wantsFullscreen) area.setFullscreen(window, true)`, add `else if (toplevel.wantsMaximized) control.setMaximized(true)`. Use the existing control callback, so portrait and resizable rules still apply.

- [ ] **Step 5: Run** `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest`. Expected: BUILD SUCCESSFUL, all pass.

- [ ] **Step 6: Commit** the four files: "Wayland: a framed window as big as the screen is maximized, not full screen (Office)".

### Task 5: Pin package 7 and check everything on the phone

**Files:**
- Modify: `app/src/main/java/am/samsoft/handtop/windows/WindowsPackage.kt` (`VERSION`, `SHA256`, `DOWNLOAD_BYTES`). `WindowsPackageTest` reads `VERSION` itself and needs no change.

**Interfaces:**
- Consumes: the asset, size and SHA-256 from Task 1; Tasks 2–4 in the debug APK.

- [ ] **Step 1: Ask the user's OK**, then publish the release `windows-11.0-0.4.4-7` (pre-release, asset from Task 1). Pin `VERSION = "11.0-0.4.4-7"`, `SHA256`, `DOWNLOAD_BYTES`. Commit: "Windows package 11.0-0.4.4-7: pin the published release".

- [ ] **Step 2: Return the phone to a clean state, then update the way a user does.**
  1. Delete the spike's registry keys (`HKCU\Software\Wine\AppDefaults\POWERPNT.EXE`). The spike rc was already moved away in Task 1.
  2. Write `11.0-0.4.4-6` into `/opt/handtop-windows/VERSION`, so HandTop sees the old package.
  3. Force-stop HandTop and install the debug APK with the pinned `VERSION`.
  4. Run the package update that Settings offers.

  Expected:
  - the update downloads and installs the published asset;
  - after the next Windows start, `/root/.wine/.handtop.reg` matches the new `registry()`.

- [ ] **Step 3: Device check** with the temperature monitor running:
  1. Word, Excel, PowerPoint: 3 launches each. Every time: no license error, light title bar with its buttons, HandTop's taskbar visible.
  2. PowerPoint: type a title, save blind to Documents as "HandTop Office test.pptx", read it on the PC.
  3. Quake III demo or AssaultCube: full screen, taskbar hidden.
  4. Start: Word, Excel and PowerPoint have icons.
  5. Notepad++: starts as before.
  6. Portrait mode: Word opens and fills the screen.

  Expected: all six as described.

### Task 6: ROADMAP, docs, review, PR

**Files:**
- Modify: `docs/ROADMAP.md` (stage 3 results, plus the open list from the spec's non-goals), spec status line.

- [ ] **Step 1:** Write the ROADMAP stage 3 section and mark the spec done. Commit.
- [ ] **Step 2:** Final whole-branch review, as the execution skill says. Fix Critical and Important findings with a test each.
- [ ] **Step 3:** With the user's OK: push the branch and open the PR. Then the release on all platforms by the project's rules (GitHub, Discord, site; texts shown first).
- [ ] **Step 4:** After the stage, with the user's OK, clean up the phone:
  - `/root/HandTop-Office` (~4 GB): ISO, unpacked media, logs and test tools;
  - `/root/t` spike scripts;
  - the three "HandTop Office test" files in Documents.
