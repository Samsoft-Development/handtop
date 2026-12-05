# Windows Programs, Stage 1 ("Основа") Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** HandTop offers, downloads and sets up its own box64 + Wine package inside the user's Linux, so a person can run Windows `.exe`/`.msi` from Files, find installed programs in Start, type Russian, copy-paste and hear sound — with no terminal steps.

**Architecture:** A new package `org.handtop.desktop.windows` mirrors the Linux setup: `WindowsPackage` (version, URL, SHA-256), `WindowsSetup` (steps with progress, like `LinuxSetup`), `WindowsComponents` (optional downloads), `WindowsMenu`/`WindowsAssociations` (generated `.desktop` files that the existing `LinuxApps` reads), `WindowsFiles`/`WindowsRun` (Files integration). The package itself (patched box64 + Wine 11.0 WoW64 + wrapper scripts) is built by `native/windows/build-windows.sh` inside the phone's Linux and published as a GitHub release, like `handtop-mesa`.

**Tech Stack:** Kotlin, Android Views, JUnit 4 (tests read files relative to the `app` module dir), proot, POSIX sh, box64 (C, CMake), Wine 11.0 (Kron4ek `amd64-wow64` build), org.tukaani:xz.

**Spec:** `docs/superpowers/specs/2026-12-02-windows-programs-design.md` (stage 1 = section «Этапы», item 1; goals 1–8, 10, 12 utilities, 13, 14).

## Global Constraints

- No root; Android ≥ 8; arm64 only; GPLv3. Wine is LGPL (ship `COPYING.LIB` and the source URL), box64 is MIT (ship `LICENSE`).
- Supported distributions: Debian 13, Ubuntu 26.04, Fedora 45. Alpine (musl) gets no Windows support and is told so.
- Everything is offered by HandTop with its size before downloading; nothing requires the terminal. No downloads of paid programs. Free Microsoft redistributables only from Microsoft's official addresses, with consent.
- Package location inside Linux: `/opt/handtop-windows`; the one Wine prefix: `/root/.wine`.
- Windows windows go through Wine's Wayland driver (`HKCU\Software\Wine\Drivers` `Graphics=wayland`); Vulkan is not given to Windows programs (`BOX64_NOVULKAN=1`).
- No `LD_PRELOAD` shim in the product: the execmod retry lives in our box64 build.
- User-visible strings in `values/strings.xml` (English, apostrophes as `\'`) and `values-ru/strings.xml`.
- Device checks on DeX only, unless the user says the phone is free. Downloads during development (build tools, test programs) and publishing a release need the user's explicit OK first (name source and size). Never touch the user's files; never list `/sdcard`.
- Commit after each task; ask before every push.

## Review Focus

1. A download cut off midway, or a file whose SHA-256 does not match → the next try resumes or restarts cleanly; a bad file is never unpacked (Task 3 test `resumesOnlyAValidPart`, `mismatchDeletesThePart`).
2. Not enough free space → install refuses before downloading and says how much is needed and free (Task 4 test `refusesWhenSpaceIsShort`).
3. Paths with spaces, quotes or Cyrillic (`/sdcard/Download/Установка Office.exe`, `it's.msi`) → run with the exact file (Task 9 test `runCommandQuotesAnyPath`).
4. A program uninstalled through Wine → its Start entry and icon disappear at the next sync (Task 7 test `syncRemovesEntriesWhoseShortcutIsGone`).
5. No storage access → Windows folders stay inside C:, no `D:` drive, no crash; links appear once access is granted (Task 4 test `noPhoneAccessMeansNoLinks`).

---

### Task 1: The `handtop-windows` package (patched box64 + Wine + wrappers)

**Files:**
- Create: `native/windows/build-windows.sh`, `native/windows/box64-mprotect-retry.c`, `native/windows/box64-mprotect-retry.cmake.patch`, `native/windows/bin/wine`, `native/windows/bin/wineserver`, `native/windows/bin/handtop-windows`, `native/windows/README.md`

**Interfaces:**
- Produces (inside the Linux rootfs after unpacking the release asset):
  - `/opt/handtop-windows/VERSION` containing `11.0-0.4.4-1`
  - `/opt/handtop-windows/bin/box64`, `/opt/handtop-windows/wine/` (Kron4ek tree without `include/` and `lib/wine/*/*.a`), `/opt/handtop-windows/LICENSES/`
  - `/opt/handtop-windows/bin/wine` and `bin/wineserver`: set `WINEPREFIX=${WINEPREFIX:-/root/.wine}`, `BOX64_NOVULKAN=1`, `BOX64_LOG=0`, `WINEDEBUG=${WINEDEBUG:--all}`, `WINEDLLOVERRIDES="mshtml=d"` plus `;mscoree=d` unless `$WINEPREFIX/drive_c/windows/mono` exists; then `exec /opt/handtop-windows/bin/box64 /opt/handtop-windows/wine/bin/<wine|wineserver> "$@"`
  - `/opt/handtop-windows/bin/handtop-windows` subcommands: `run <unix path>` (`wine start /unix "$path"`), `open <windows exe> <unix file>...` (each file through `wine winepath -w`), `builtin <uninstaller|winecfg>`, `stop` (`wineserver -k`), `icon <windows exe> <png out> <size px>` (`wine winepath -u` → `wrestool -x -t 14` → `icotool -x` best size ≥ requested; exit 1 if none)
  - Release asset `handtop-windows-11.0-0.4.4-1-arm64.tar.xz` (entries start with `opt/handtop-windows/`, no hard links: `tar --hard-dereference`) under GitHub tag `windows-11.0-0.4.4-1`; the script prints its SHA-256 and byte size.

- [ ] **Step 1: Write `box64-mprotect-retry.c`**: `int __wrap_mprotect(void *addr, size_t len, int prot)` calls `__real_mprotect`; if it returns -1 with `errno == EACCES` and `prot & PROT_EXEC`, it retries with `prot & ~PROT_EXEC` and returns that result. Header comment: Android denies execmod on written private file mappings; box64 never runs x86 pages natively.
- [ ] **Step 2: Write the CMake patch**: adds the file to box64's sources and `-Wl,--wrap=mprotect` to the box64 target's link options.
- [ ] **Step 3: Write `build-windows.sh`** (style of `native/mesa/build-mesa.sh`): pins `BOX64_VERSION=0.4.4` with the source tarball's SHA-256, `WINE_URL=https://github.com/Kron4ek/Wine-Builds/releases/download/11.0/wine-11.0-amd64-wow64.tar.xz` with `WINE_SHA256=39574efa1132c3ca0d5c77dd2eddbe4a49cca0d6cc2c290ff4924493a1c40314`, `PACKAGE_REVISION=1`; builds box64 with `-D ARM64=1 -D ARM_DYNAREC=ON -D CMAKE_BUILD_TYPE=RelWithDebInfo` plus the patch; **fails if the newest `GLIBC_x.y` symbol box64 needs is above 2.41** (Debian 13), checked with `objdump -T`; assembles the tree and packs it with `tar --hard-dereference -cJf`.
- [ ] **Step 4: Ask the user** for OK to download the build tools inside Linux (`apt-get install --print-uris` for `build-essential cmake git xz-utils icoutils` gives the size) and the box64 source (~5 MB, GitHub ptitSeb/box64). Then run the script in the phone's Ubuntu through the spike helper (scratchpad `wine/dx.sh` `lx`).
Expected: the script ends with `handtop-windows-11.0-0.4.4-1-arm64.tar.xz <bytes> <sha256>`; the glibc check prints a version ≤ 2.41.
- [ ] **Step 5: Check the package without the shim.** Unpack it to `/opt/handtop-windows`, `WINEPREFIX=/root/.wine-pkgtest /opt/handtop-windows/bin/wine wineboot -i`, then `handtop-windows run` 7-Zip x64 and x86 and Notepad++ from scratchpad `wine/dl`.
Expected: no `failed to set … protection` error in the output, the prefix has `drive_c/windows/syswow64`, and the windows show on DeX. Remove `/root/.wine-pkgtest` afterwards.
- [ ] **Step 6: Commit** `native/windows/` ("Windows package: patched box64 + Wine 11.0 WoW64 build script").
- [ ] **Step 7: Ask the user** for OK to publish the release `windows-11.0-0.4.4-1` with the asset. After the OK, publish it with `gh release create … --prerelease=false --latest=false`, and check that the asset is downloadable and its digest matches.

### Task 2: Share the distro command runner

**Files:**
- Create: `app/src/main/java/org/handtop/desktop/linux/DistroCommands.kt`
- Modify: `app/src/main/java/org/handtop/desktop/linux/LinuxSetup.kt` (move out `PackageManager`, `OutputProgress`, `runCommand`)
- Test: existing `LinuxSetup` tests must still pass

**Interfaces:**
- Produces: `internal object DistroCommands { fun refresh(distro: Distro): String?; fun install(distro: Distro, packages: List<String>): String; fun run(app: Context, log: File, command: String, onLine: (Float, String) -> Unit): Int }`. These are the same commands and output-progress guessing `LinuxSetup` uses today (apt with `DEBIAN_FRONTEND=noninteractive … --no-install-recommends`, dnf `--setopt=install_weak_deps=False`, apk).

- [ ] **Step 1: Move the code**, with `LinuxSetup` now calling `DistroCommands`. Behavior does not change.
- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest`. Expected: all tests pass (352 before this plan).
- [ ] **Step 3: Commit** ("Linux setup: package commands shared for the Windows setup").

### Task 3: `WindowsPackage` and `HttpDownload`

**Files:**
- Create: `app/src/main/java/org/handtop/desktop/windows/WindowsPackage.kt`, `app/src/main/java/org/handtop/desktop/windows/HttpDownload.kt`
- Modify: `gradle/libs.versions.toml`, `app/build.gradle.kts` (add `org.tukaani:xz:1.10`)
- Test: `app/src/test/java/org/handtop/desktop/windows/WindowsPackageTest.kt`, `HttpDownloadTest.kt`

**Interfaces:**
- Produces:
  - `object WindowsPackage { const val VERSION = "11.0-0.4.4-1"; const val URL: String; const val SHA256: String; const val DOWNLOAD_BYTES: Long; const val INSTALLED_BYTES: Long; const val DIR = "opt/handtop-windows"; fun supports(distro: Distro?): Boolean; fun installedVersion(rootfs: File): String?; fun isInstalled(context: Context): Boolean; fun updateAvailable(installed: String?): Boolean }`. `URL` = `https://github.com/nokiastore9/handtop/releases/download/windows-$VERSION/handtop-windows-$VERSION-arm64.tar.xz`. `SHA256` and `DOWNLOAD_BYTES` come from Task 1. `INSTALLED_BYTES` = unpacked package + 600 MB for the prefix.
  - `class HttpDownload(url: String, target: File, sha256: String, size: Long) { fun run(onProgress: (done: Long, total: Long) -> Unit) }`. It downloads to `target.path + ".part"`, resumes with `Range: bytes=<offset>-` when the server answers 206, follows up to 5 redirects including http→https, checks the SHA-256, then renames the part. It throws `IOException` with a readable message. `companion object { fun sha256(file: File): String; fun resumeOffset(partBytes: Long, size: Long): Long }`.

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun alpineIsNotSupported() { assertFalse(WindowsPackage.supports(Distro.ALPINE)); assertFalse(WindowsPackage.supports(null)) }
@Test fun glibcDistributionsAreSupported() { listOf(Distro.DEBIAN, Distro.UBUNTU, Distro.FEDORA).forEach { assertTrue(WindowsPackage.supports(it)) } }
@Test fun updateOnlyWhenInstalledDiffers() {
    assertFalse(WindowsPackage.updateAvailable(null)); assertFalse(WindowsPackage.updateAvailable(WindowsPackage.VERSION))
    assertTrue(WindowsPackage.updateAvailable("11.0-0.4.4-0"))
}
@Test fun readsTheInstalledVersion() // temp rootfs with opt/handtop-windows/VERSION = "11.0-0.4.4-1\n" → "11.0-0.4.4-1"; without the file → null
@Test fun urlPointsAtTheVersionedRelease() { assertTrue(WindowsPackage.URL.endsWith("/windows-${WindowsPackage.VERSION}/handtop-windows-${WindowsPackage.VERSION}-arm64.tar.xz")) }
@Test fun resumesOnlyAValidPart() { assertEquals(0L, HttpDownload.resumeOffset(0, 100)); assertEquals(40L, HttpDownload.resumeOffset(40, 100)); assertEquals(0L, HttpDownload.resumeOffset(150, 100)) }
@Test fun mismatchDeletesThePart() // a local HttpServer (com.sun.net.httpserver) serves 10 bytes; wrong sha256 → IOException, no target, no .part
@Test fun completeDownloadMatchesTheHash() // same server, right sha256 → target exists with the bytes
```

- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "org.handtop.desktop.windows.*"`. Expected: FAIL, unresolved references.
- [ ] **Step 3: Implement** both files, then add the xz dependency.
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Commit** ("Windows: package version and resumable download").

### Task 4: `WindowsSetup` (install, update, uninstall) and `WindowsPrefix`

**Files:**
- Create: `app/src/main/java/org/handtop/desktop/windows/WindowsSetup.kt`, `WindowsPrefix.kt`
- Test: `app/src/test/java/org/handtop/desktop/windows/WindowsSetupTest.kt`, `WindowsPrefixTest.kt`

**Interfaces:**
- Consumes: `WindowsPackage`, `HttpDownload`, `DistroCommands`, `TarExtractor`, `org.tukaani.xz.XZInputStream`, `LinuxEnv.commandSpec`, `LinuxEnv.hasStorageAccess`, `FileTrees.delete`.
- Produces:
  - `object WindowsSetup { enum class Step { DOWNLOAD, UNPACK, LIBRARIES, PREFIX, COMMANDS, FONTS, DOTNET, VCRUNTIME, MENU }; data class Options(val fonts: Boolean, val dotnet: Boolean, val vcRuntime: Boolean); data class State(...) /* same fields and helpers as LinuxSetup.State */; val isRunning: Boolean; var state: State; fun addListener(l: (State) -> Unit); fun removeListener(l: (State) -> Unit); fun install(context: Context, options: Options); fun uninstall(context: Context, keepPrograms: Boolean); fun steps(options: Options): List<Step>; fun libraries(distro: Distro): List<String>; fun hasRoom(freeBytes: Long, neededBytes: Long): Boolean }`
  - `object WindowsPrefix { const val DIR = "root/.wine"; fun registry(phoneDrive: Boolean): String; fun folderLinks(phoneDirs: Set<String>): Map<String, String>; fun applyLinks(rootfs: File, links: Map<String, String>) }`
- How the steps run:
  - DOWNLOAD: to `context.cacheDir/handtop-windows-$VERSION.tar.xz`, deleted after UNPACK.
  - UNPACK: removes the old `opt/handtop-windows`, then `TarExtractor(rootfs)` over `XZInputStream`.
  - LIBRARIES: `DistroCommands` with `libraries(distro)`.
  - PREFIX: when `root/.wine/system.reg` is missing, `wine wineboot -i`; otherwise `wine wineboot -u`. Then `wine regedit /S /tmp/handtop-windows.reg` with `registry(...)`, then `applyLinks`, then `wineserver -k`.
  - COMMANDS: symlinks `/usr/local/bin/{wine,wineserver,handtop-windows}` → `/opt/handtop-windows/bin/…`.
  - FONTS, DOTNET, VCRUNTIME: through `WindowsComponents` (Task 5).
  - MENU: `WindowsMenu.sync` (Task 7).
  - Uninstall: `handtop-windows stop`, then remove the package, the `/usr/local/bin` links, every `root/.local/share/applications/handtop-windows-*.desktop` and `root/.cache/handtop-windows`, plus `root/.wine` unless `keepPrograms` is set.
  - Progress: the same window and taskbar behavior as `LinuxSetup`.

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun stepsFollowTheOptions() {
    assertEquals(listOf(DOWNLOAD, UNPACK, LIBRARIES, PREFIX, COMMANDS, MENU), WindowsSetup.steps(Options(false, false, false)))
    assertEquals(listOf(DOWNLOAD, UNPACK, LIBRARIES, PREFIX, COMMANDS, FONTS, DOTNET, VCRUNTIME, MENU), WindowsSetup.steps(Options(true, true, true)))
}
@Test fun debianFamilyLibraries() { assertEquals(listOf("libxkbregistry0", "libfreetype6", "libfontconfig1", "libgnutls30t64", "libpulse0", "libgl1", "libegl1", "libwayland-client0", "libwayland-egl1", "libxkbcommon0", "libx11-6", "libxext6", "cabextract", "icoutils", "libarchive-tools"), WindowsSetup.libraries(Distro.UBUNTU)); assertEquals(WindowsSetup.libraries(Distro.UBUNTU), WindowsSetup.libraries(Distro.DEBIAN)) }
@Test fun fedoraLibraries() { assertEquals(listOf("libxkbcommon", "freetype", "fontconfig", "gnutls", "pulseaudio-libs", "libglvnd-glx", "libglvnd-egl", "libwayland-client", "libwayland-egl", "libX11", "libXext", "cabextract", "icoutils", "bsdtar"), WindowsSetup.libraries(Distro.FEDORA)) }
@Test fun refusesWhenSpaceIsShort() { assertFalse(WindowsSetup.hasRoom(freeBytes = 1_000_000_000, neededBytes = 1_400_000_000)); assertTrue(WindowsSetup.hasRoom(2_000_000_000, 1_400_000_000)) }
@Test fun registryUsesWaylandAndThePhoneDrive() { val reg = WindowsPrefix.registry(phoneDrive = true); assertTrue(reg.startsWith("REGEDIT4")); assertTrue("\"Graphics\"=\"wayland\"" in reg) }
@Test fun phoneFoldersMapToWindowsFolders() { assertEquals(mapOf("Documents" to "Documents", "Downloads" to "Download", "Music" to "Music", "Pictures" to "Pictures", "Videos" to "Movies"), WindowsPrefix.folderLinks(setOf("Documents", "Download", "Music", "Pictures", "Movies", "DCIM"))) }
@Test fun noPhoneAccessMeansNoLinks() { assertEquals(emptyMap<String, String>(), WindowsPrefix.folderLinks(emptySet())) }
@Test fun linksNeverReplaceAFolderWithFiles() // temp rootfs: drive_c/users/root/Documents holds a file → applyLinks leaves it; an empty Downloads becomes a symlink to /sdcard/Download
```

`registry(phoneDrive)` sets `HKCU\Software\Wine\Drivers` `Graphics=wayland`. How the phone drive appears is the executor's ruling (spec «Оставлено исполнителю»): a `dosdevices/d:` → `/sdcard` link when access is granted, and the Linux root (`z:`) hidden from open/save dialogs while `.exe` files on any Linux path still run. Record the choice in the ledger and pin it with a test in `WindowsPrefixTest`.
- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "org.handtop.desktop.windows.*"`. Expected: FAIL.
- [ ] **Step 3: Implement** both objects. The setup thread follows `LinuxSetup.run`: a report per step and one log at `rootfs/tmp/handtop-windows-setup.log`. `install` checks `hasRoom(context.filesDir.usableSpace, DOWNLOAD_BYTES + INSTALLED_BYTES)` first and fails with a message giving both sizes.
- [ ] **Step 4: Run** the same command, then the full suite. Expected: PASS.
- [ ] **Step 5: Commit** ("Windows: setup steps, prefix settings and uninstall").

### Task 5: Optional components (fonts, Wine Mono, VC++ runtime)

**Files:**
- Create: `app/src/main/java/org/handtop/desktop/windows/WindowsComponents.kt`
- Test: `app/src/test/java/org/handtop/desktop/windows/WindowsComponentsTest.kt`

**Interfaces:**
- Produces: `object WindowsComponents { enum class Component(val step: WindowsSetup.Step) { FONTS(WindowsSetup.Step.FONTS), DOTNET(WindowsSetup.Step.DOTNET), VCRUNTIME(WindowsSetup.Step.VCRUNTIME) }; data class Download(val url: String, val sha256: String, val bytes: Long, val name: String); fun downloads(c: Component): List<Download>; fun bytes(c: Component): Long; fun installCommand(c: Component, dir: String): String }`
- Values to pin, looked up when this task runs:
  - FONTS: the 11 corefonts installers (`andale32 arial32 arialb32 comic32 courie32 georgi32 impact32 times32 trebuc32 verdan32 webdin32`) from `https://downloads.sourceforge.net/corefonts/<name>.exe`, with the SHA-256s winetricks uses. Install with `cabextract -q -L -F '*.ttf' -d "$WINEPREFIX/drive_c/windows/Fonts"`.
  - DOTNET: the Wine Mono MSI version that Wine 11.0 expects (`MONO_VERSION` in `dlls/appwiz.cpl/addons.c` of wine-11.0), from `https://dl.winehq.org/wine/wine-mono/<v>/wine-mono-<v>-x86.msi`. Install with `wine msiexec /i <msi> /qn`.
  - VCRUNTIME: VC++ 2015–2022 x64 and x86, from Microsoft's versioned `download.visualstudio.microsoft.com/download/pr/…` permalinks (not `aka.ms`). Install with `wine <exe> /install /quiet /norestart`.
  - `WindowsSetup` downloads each file with `HttpDownload` into `cacheDir/windows-components/`, runs `installCommand`, then deletes the files.

- [ ] **Step 1: Write failing tests**: `everyDownloadIsPinned()` (every `sha256` is 64 hex characters, every `bytes` > 0, every url starts with `https://`); `fontsAreTheElevenCorefonts()`; `monoInstallsQuietly()` (`installCommand(DOTNET, "/x")` contains `msiexec /i` and `/qn`); `vcRuntimeHasBothArchitectures()`; `sizesAddUp()` (`bytes(c) == downloads(c).sumOf { it.bytes }`).
- [ ] **Step 2: Run**: FAIL. **Step 3: Implement**, wiring the FONTS, DOTNET and VCRUNTIME steps in `WindowsSetup`. **Step 4: Run**: PASS (full suite).
- [ ] **Step 5: Commit** ("Windows: optional fonts, Wine Mono and VC++ runtime").

### Task 6: Settings page «Windows-программы» and the offers

**Files:**
- Create: `app/src/main/java/org/handtop/desktop/windows/WindowsPage.kt` (pure state), `app/src/main/java/org/handtop/desktop/shell/WindowsSettings.kt` (views), `app/src/main/res/drawable/ic_windows_programs.xml` (a generic app-window glyph, no Microsoft logo)
- Modify: `shell/SettingsContent.kt` (`SettingsCategory.WINDOWS` after `LINUX`), `linux/LinuxSetupContent.kt` (checkbox + distro-change warning), `res/values/strings.xml`, `res/values-ru/strings.xml`
- Test: `app/src/test/java/org/handtop/desktop/windows/WindowsPageTest.kt`

**Interfaces:**
- Consumes: `WindowsSetup`, `WindowsPackage`, `WindowsComponents.bytes`, `LinuxEnv.installedDistro`, `LinuxEnv.hasStorageAccess`, `SetupProgressView`.
- Produces:
  - `enum class WindowsPageState { NO_LINUX, UNSUPPORTED, NOT_INSTALLED, INSTALLING, INSTALLED, UPDATE }`.
  - `fun windowsPageState(distro: Distro?, installing: Boolean, installedVersion: String?): WindowsPageState`.
  - `val DEFAULT_OPTIONS = WindowsSetup.Options(fonts = true, dotnet = false, vcRuntime = false)` in `WindowsPage.kt`, used by the Linux-setup checkbox and by Task 9's offer.
  - `DesktopActivity.openSettings(category: SettingsCategory? = null)`: add the parameter if it is missing. The settings window opens on that category.

- [ ] **Step 1: Write failing tests**: `noLinux()` → NO_LINUX; `alpine()` → UNSUPPORTED; `notInstalled()`; `installingWins()` (installing=true beats everything else, apart from no Linux); `installedCurrent()` → INSTALLED; `installedOld()` → UPDATE.
- [ ] **Step 2: Run**: FAIL. **Step 3: Implement** the state function, then the page:
  - **Title.** `settings_cat_windows` «Windows-программы» / "Windows programs".
  - **Intro.** «Запуск программ и игр для Windows: Office, 7-Zip, старые игры.» / "Run programs and games made for Windows: Office, 7-Zip, older games."
  - **Sizes.** «Нужно скачать ≈ %1$s, займёт ≈ %2$s.» / "Downloads about %1$s and takes about %2$s."
  - **Install button.**
  - **Checkboxes.** Each component checkbox shows its size: «Шрифты Microsoft (Arial, Times New Roman…)», «Поддержка .NET-программ (Wine Mono)», «Среды выполнения Visual C++».
  - **Progress** while installing.
  - **When installed:**
    - version and space used;
    - «Установка и удаление программ» runs `handtop-windows builtin uninstaller` through `LinuxApps.launch`;
    - «Удалить…» opens a dialog with «Оставить программы» / «Удалить всё» / «Отмена».
  - **Update.** «Доступно обновление (≈ %s)».
  - **Unsupported distribution.** «Нужен Debian, Ubuntu или Fedora» and «Сменить дистрибутив…» (opens `LinuxSetupContent`).
  - **No storage access.** The same hint and button as Files.
  - **In `LinuxSetupContent`:**
    - a checkbox «Также Windows-программы (≈ %s)» that starts `WindowsSetup.install` with the default options (fonts on) once `LinuxSetup` finishes without failing;
    - `install()` first confirms «Windows-программы будут удалены» when `WindowsPackage.isInstalled`.
- [ ] **Step 4: Run**: PASS. **Check on DeX** (after Task 1 is published): Settings → Windows-программы → Install on the phone's Ubuntu. Progress shows; at the end the page reads «Установлено»; `wine --version` in a Linux terminal prints `wine-11.0`.
- [ ] **Step 5: Commit** ("Windows: settings page and install offers").

### Task 7: Windows programs in Start

The spec says "fix `winemenubuilder`", but Kron4ek's Wine build ships without `winemenubuilder.exe` (checked 2026-12-02: it is absent from `lib/wine/x86_64-windows`, and the registry Run key fails with error 2). So HandTop writes the Start entries itself from the Windows Start Menu shortcuts that installers create (7-Zip and Notepad++ created them in the spike). Ledger this as a ruling.

**Files:**
- Create: `app/src/main/java/org/handtop/desktop/windows/LnkFile.kt`, `WindowsMenu.kt`; fixtures `app/src/test/resources/windows/7-Zip File Manager.lnk`, `app/src/test/resources/windows/Notepad++.lnk` (copy them from the spike prefix `/root/.wine-spike/drive_c/ProgramData/Microsoft/Windows/Start Menu/Programs/`)
- Modify: `shell/start/StartCatalog.kt` (`LinuxSection.WINDOWS(setOf("X-HandTop-Windows"), R.string.start_section_windows)` first in the enum), `linux/LinuxApps.kt` (`LinuxApp.hidden: Boolean = false`: `NoDisplay=true` entries are kept, hidden, only when the file name starts with `handtop-windows-`; hidden apps stay out of Start and search but take part in `appsFor`; `launch(context, app, paths, onExit: (() -> Unit)? = null)`), strings
- Test: `LnkFileTest.kt`, `WindowsMenuTest.kt`, `StartCatalogTest.kt` (add a case), `LinuxAppsTest` if one exists for parsing (else add `windowsHiddenEntryIsKept`)

**Interfaces:**
- Produces:
  - `object LnkFile { data class Link(val target: String?, val arguments: String?, val iconLocation: String?); fun parse(bytes: ByteArray): Link? }` (MS-SHLLINK: header, LinkTargetIDList skipped, LinkInfo LocalBasePath + CommonPathSuffix, StringData; Unicode flag honored).
  - `object WindowsMenu { const val FILE_PREFIX = "handtop-windows-"; const val CATEGORY = "X-HandTop-Windows"; data class Shortcut(val name: String, val lnk: String /* path inside Linux */, val target: String); fun shortcuts(rootfs: File): List<Shortcut>; fun desktopEntry(s: Shortcut, icon: String?): String; fun fileName(s: Shortcut): String; fun sync(context: Context): Boolean }`
- `shortcuts` scans `root/.wine/drive_c/ProgramData/Microsoft/Windows/Start Menu/Programs` and `root/.wine/drive_c/users/root/AppData/Roaming/Microsoft/Windows/Start Menu/Programs` recursively. It keeps links whose target ends in `.exe` and whose name does not match `uninstall|удал`.
- `sync` writes flat files `root/.local/share/applications/handtop-windows-<slug>.desktop` with `Exec=handtop-windows run '<lnk>'`, `Categories=X-HandTop-Windows;` and an icon from `handtop-windows icon` cached in `root/.cache/handtop-windows/icons/<slug>.png`. It removes our files whose shortcut is gone and refreshes `LinuxApps`.
- `sync` runs after `WindowsSetup` MENU, when any launch with `onExit` started by Windows code exits, and when the Windows settings page opens.

- [ ] **Step 1: Write failing tests**:
  - `parsesSevenZipLink()`: target equals `C:\Program Files\7-Zip\7zFM.exe`.
  - `parsesNotepadPlusPlusLink()`.
  - `garbageIsNull()`.
  - `desktopEntryRunsTheShortcut()`: the entry contains `Exec=handtop-windows run '/root/.wine/…/7-Zip File Manager.lnk'` and `Categories=X-HandTop-Windows;`.
  - `uninstallLinksAreSkipped()`.
  - `syncRemovesEntriesWhoseShortcutIsGone()`: a temp rootfs with one old `handtop-windows-old.desktop` and no `.lnk` → the file is deleted, and a non-HandTop `.desktop` is untouched.
  - `windowsAppsGoToTheWindowsSection()`: `StartCatalog.sectionsOf(listOf("X-HandTop-Windows")) == listOf(LinuxSection.WINDOWS)`.
- [ ] **Step 2: Run**: FAIL. **Step 3: Implement.** **Step 4: Run**: PASS (full suite).
- [ ] **Step 5: Check on DeX.** Install 7-Zip and Notepad++ silently, `wine <installer> /S`, through the spike helper. Start → «Windows» lists 7-Zip File Manager and Notepad++ with their own icons, and both start from there.
- [ ] **Step 6: Commit** ("Windows: installed programs in Start").

### Task 8: «Открыть с помощью» for Windows programs

**Files:**
- Create: `app/src/main/java/org/handtop/desktop/windows/WindowsAssociations.kt`
- Modify: `WindowsMenu.sync` (also writes association entries)
- Test: `app/src/test/java/org/handtop/desktop/windows/WindowsAssociationsTest.kt`

**Interfaces:**
- Produces: `object WindowsAssociations { data class Association(val extension: String, val exe: String, val name: String); fun parse(systemReg: String, userReg: String): List<Association>; fun desktopEntry(exe: String, name: String, mimeTypes: List<String>): String }`.
- `parse` reads Wine's registry text:
  - `[Software\\Classes\\.ext]` `@="ProgId"`, then `[Software\\Classes\\ProgId\\shell\\open\\command]` `@="\"C:\\…\\app.exe\" \"%1\""`;
  - `user.reg` overrides `system.reg`;
  - it keeps only commands whose exe lives under `C:\Program Files` or `C:\Program Files (x86)`, case-insensitive. Wine's own `C:\windows` handlers stay out.
- `sync` groups associations by exe and writes one hidden entry `handtop-windows-open-<slug>.desktop` per program: `NoDisplay=true`, `Exec=handtop-windows open '<exe>' %F`, `MimeType=` from `FileKinds.mimeOf` of each extension. Unknown and generic types are skipped.

- [ ] **Step 1: Write failing tests**:
  - `readsAnAssociationFromSystemReg()`: a 10-line registry fixture inline in the test, where `.txt` maps to Notepad++.
  - `userRegOverridesSystemReg()`.
  - `wineBuiltinsAreIgnored()`: `.txt` → `C:\windows\notepad.exe` → empty.
  - `entryIsHiddenAndOpensFiles()`: contains `NoDisplay=true` and `Exec=handtop-windows open 'C:\Program Files\Notepad++\notepad++.exe' %F`.
- [ ] **Step 2: Run**: FAIL. **Step 3: Implement.** **Step 4: Run**: PASS.
- [ ] **Step 5: Commit** ("Windows: programs in Open with").

### Task 9: Files runs `.exe`/`.msi` and unpacks `.iso`; Exit stops Windows programs

**Files:**
- Create: `app/src/main/java/org/handtop/desktop/windows/WindowsFiles.kt`, `WindowsRun.kt`
- Modify: `files/FilesContent.kt` (`open(entry)` and the context menu), `files/FilesContent.Actions` (+`runWindows(linuxPath: String)`, +`unpackDisc(file: File)`), `DesktopActivity.kt` (implements them; `exitAll()` calls `WindowsRun.stop`), strings
- Test: `app/src/test/java/org/handtop/desktop/windows/WindowsFilesTest.kt`, `WindowsRunTest.kt`

**Interfaces:**
- Consumes: `LinuxApps.launch(…, onExit)`, `LinuxApps.commandFor`, `WindowsMenu.sync`, `DEFAULT_OPTIONS`, `DesktopActivity.openSettings(SettingsCategory.WINDOWS)`, `WindowsSetup.install`, `FilePlaces.linuxPath`. The offer's «Установить» opens the Windows page and starts `WindowsSetup.install(context, DEFAULT_OPTIONS)`.
- Produces:
  - `object WindowsFiles { enum class Kind { PROGRAM, DISC_IMAGE }; fun kind(fileName: String): Kind?; fun extractTarget(iso: File, exists: (File) -> Boolean): File; fun setupIn(dir: File): File? }`
  - `object WindowsRun { fun app(): LinuxApp; fun run(context: Context, linuxPath: String); fun stop(context: Context) }`
- `kind`:
  - PROGRAM: `.exe .msi .bat .cmd .lnk`, case-insensitive;
  - DISC_IMAGE: `.iso`.
- `extractTarget`: a sibling folder named after the image, with ` (2)`, ` (3)`… when it already exists.
- `setupIn`:
  - `autorun.inf` `open=` when present;
  - else `setup.exe`;
  - else the only `.exe` at the top level;
  - else null.
- `WindowsRun.app()`: a `LinuxApp` with `id = "handtop-windows-run"`, `execTemplate = "handtop-windows run %f"`.
- `run`: `LinuxApps.launch(context, app(), listOf(linuxPath), onExit = { WindowsMenu.sync(context) })`.
- `stop`: runs `handtop-windows stop` and waits up to 10 s.
- Files:
  - A PROGRAM double-tapped anywhere (phone or Linux) goes to `actions.runWindows`. When the package is missing, the activity shows «Чтобы запустить программу для Windows, установите поддержку Windows-программ (≈ %s).» with «Установить» / «Отмена».
  - A DISC_IMAGE asks «Распаковать образ диска в папку «%s»?». It unpacks with `bsdtar -xf <iso> -C <dir>` through `LinuxEnv.commandSpec`, showing progress. Then «Запустить установку?» runs `setupIn`.
  - The context menu gets «Запустить» for PROGRAM and «Распаковать» for DISC_IMAGE.

- [ ] **Step 1: Write failing tests**:
  - `kindsAreCaseInsensitive()`: `"SETUP.EXE"` → PROGRAM, `"office.ISO"` → DISC_IMAGE, `"a.txt"` → null.
  - `extractTargetAvoidsExistingFolders()`.
  - `setupPrefersAutorun()`: a temp dir with `autorun.inf` containing `open=setup\install.exe`.
  - `setupFallsBackToSetupExe()`.
  - `runCommandQuotesAnyPath()`: `LinuxApps.commandFor(WindowsRun.app(), listOf("/sdcard/Download/Установка it's.exe"))` equals `handtop-windows run '/sdcard/Download/Установка it'\''s.exe'`.
- [ ] **Step 2: Run**: FAIL. **Step 3: Implement.** **Step 4: Run**: PASS (full suite).
- [ ] **Step 5: Check on DeX**: put the 7-Zip x86 installer into `Download` (with the user's OK, from scratchpad `wine/dl`; the file and its name are ours). Double-tap it in Files → the installer window appears. After it finishes, Start → Windows has 7-Zip. Start → Exit leaves no `wineserver` process (filtered `ps`).
- [ ] **Step 6: Commit** ("Windows: run programs and unpack disc images from Files").

### Task 10: Clipboard with Windows programs

**Files:**
- Modify (only if Step 1 fails): `wayland/WaylandServer.kt` (global `zwlr_data_control_manager_v1` v2), new `wayland/DataControl.kt`, `wayland/Clipboard.kt` (notify data-control devices on every selection change; accept their `set_selection`)
- Test: `app/src/test/java/org/handtop/desktop/wayland/DataControlTest.kt` (only with the implementation)

- [ ] **Step 1: Check on DeX with what exists (`wl_data_device`).** Copy text in Wine Notepad (select through XTest is not possible on Wayland; use the menu Edit → Select All, then Edit → Copy). Paste in Android (HandTop's Android terminal) and in Mousepad. Then copy in Mousepad and paste into Wine Notepad.
Expected for "works": both directions give the same text. If both work, record `Task 10: Ruling: wl_data_device is enough for Wine 11 clipboard — data control not implemented — cost if wrong: background clipboard sync gaps` and skip Steps 2–5.
- [ ] **Step 2: Write failing tests** for `DataControl`:
  - `managerCreatesDeviceForSeat()`;
  - `selectionChangeIsSentToEveryDevice()`;
  - `deviceSetSelectionBecomesTheLinuxSelection()`.
  Use the message-level test helpers the wayland tests already use.
- [ ] **Step 3: Run**: FAIL. **Step 4: Implement** `zwlr_data_control_manager_v1` (`get_data_device`, `create_data_source`), `zwlr_data_control_device_v1` (`set_selection`; events `data_offer`, `selection`, `finished`), `zwlr_data_control_source_v1` (`offer`; events `send`, `cancelled`) and `zwlr_data_control_offer_v1` (`receive`; event `offer`), on top of `Clipboard`. **Step 5: Run**: PASS, then repeat the Step 1 check. Expected: both directions work.
- [ ] **Step 6: Commit** ("Wayland: clipboard for Windows programs") if code changed.

### Task 11: End-to-end check, phone-screen size, cleanup, docs

**Files:**
- Modify: `README.md`, `CHANGELOG.md` (`## Unreleased`), `docs/ROADMAP.md` (the box64/Wine line → stage 1 done; findings from the spike in «Риски и находки»)

- [ ] **Step 1: Remove the spike leftovers.** Ask the user first:
  - `/opt/wine-11.0-amd64-wow64`, `/root/.wine-spike`, `/root/t`;
  - the «Spike watcher» entry;
  - the apt packages from the spike, taken from `/var/log/apt/history.log`: `box64`, `gcc-16-cross-base`, `libgcc-s1-amd64-cross`, `libc6-amd64-cross`, `libstdc++6-amd64-cross`.

  Keep `libxkbregistry0`, because the product needs it.
- [ ] **Step 2: Fresh install on DeX.** Uninstall (the «Удалить всё» choice), then install from the settings page with all three options.
Expected:
  - Notepad++ installs from Files;
  - Russian typed by the user arrives;
  - copy-paste works both ways;
  - a sound test plays muted: the PulseAudio stream shows up (as in the spike);
  - the OpenGL and D3D9 test programs from scratchpad `wine/wtest` draw;
  - `D:` shows phone storage in Notepad++'s Open dialog, without listing folders in screenshots, and `Z:` is hidden;
  - files saved into «Документы» show in Files.
- [ ] **Step 3: Phone-screen size.** Ask the user when the phone is free. Open Notepad++ on the phone screen (scale ×2): its text and menus are as large as HandTop's.
If they are tiny, set the Wine DPI from the output scale in `WindowsPrefix.registry` (`LogPixels`), add a test `dpiFollowsTheScale()`, and re-check.
- [ ] **Step 4: Update** the README (a «Windows programs» paragraph under features, the supported distributions), the CHANGELOG and the ROADMAP.
- [ ] **Step 5: Run** the full suite and lint: `.\gradlew.bat :app:testDebugUnitTest :app:lintDebug`.
Expected: all tests pass, and there are no new lint errors.
- [ ] **Step 6: Commit** ("Windows programs: stage 1 docs and checks"), then the final branch review, then ask the user about merging and the release.
