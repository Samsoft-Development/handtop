# Android 8–10 storage access Implementation Plan

> **For agentic workers:** short fix plan, executed inline (superpowers:executing-plans). Steps use checkbox (`- [ ]`) syntax.

**Goal:** HandTop no longer crashes on Android 8–10, and there Files and Linux get the phone's storage through Android's storage permission.

**Architecture:** A pure `StorageAccess.permissionsFor(sdk)` decides which runtime permissions stand in for "All files access" below Android 11; `LinuxEnv` branches on `SDK_INT >= R` explicitly (so lint sees the guard). The manifest gains `WRITE_EXTERNAL_STORAGE` (max 29) and `requestLegacyExternalStorage`. Wayland's GPU frames hide behind an interface so the API 29 class is only touched after an explicit version check.

**Tech Stack:** Kotlin, Android Views, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-01-old-android-storage-design.md`

## Global Constraints

- minSdk 26, targetSdk 37; Android 11+ behaviour unchanged ("All files access" screen).
- No Android 8–10 device or emulator: lint `NewApi` = 0 is the check for API levels.
- English code and docs, Russian strings in `values-ru`; never list the user's phone folders in a check (no `ls /sdcard`, no Files at the phone root).

## Review Focus

1. Android 10 (API 29): the runtime permission alone does not give file access under scoped storage — pinned by the manifest test (`requestLegacyExternalStorage="true"`).
2. A context that is not an Activity (or wrapped) reaching `requestStorageAccess` below Android 11: nothing happens instead of a crash — the Activity is looked up through `ContextWrapper`; reviewer checks every caller passes a window context.
3. The permission dialog answered "Deny" or "Don't ask again": no crash, the button stays; Android shows nothing on later taps (accepted: same as other permission prompts in HandTop).
4. Files showing "no access" after the grant — refreshed from `onResume`.
5. A remaining unguarded API 29/30 call elsewhere — pinned by lint `NewApi` = 0.

---

### Task 1: Storage permission below Android 11

**Files:**
- Create: `app/src/main/java/org/handtop/desktop/linux/StorageAccess.kt`, `app/src/test/java/org/handtop/desktop/linux/StorageAccessTest.kt`
- Modify: `LinuxEnv.kt` (`hasStorageAccess(context)`, `requestStorageAccess`), callers (`FilesContent`, `FileSystem`, `LinuxBookmarks`, `OpenBus`, `SettingsContent`, `LinuxEnv.startServices`/proot args), `AndroidManifest.xml`, `DesktopActivity` (`REQUEST_STORAGE = 5`, `onResume` refreshes Files), `FilesContent` (`fun accessChanged()`), `values/strings.xml` + `values-ru/strings.xml` (`settings_storage_text`, `files_no_access`)

**Interfaces:**
- Produces: `StorageAccess.permissionsFor(sdk: Int): List<String>`; `LinuxEnv.hasStorageAccess(context: Context): Boolean`; `FilesContent.accessChanged()`.

- [ ] **Step 1: failing tests** — `StorageAccessTest`: `permissionsFor(26)` and `permissionsFor(29)` == `[READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE]`; `permissionsFor(30)` and `permissionsFor(37)` empty. `manifestGrantsLegacyStorage`: reading `src/main/AndroidManifest.xml`, `WRITE_EXTERNAL_STORAGE` has `maxSdkVersion="29"`, `READ_EXTERNAL_STORAGE`'s `maxSdkVersion` ≥ 29, `<application>` has `requestLegacyExternalStorage="true"`.
- [ ] **Step 2: run** `./gradlew :app:testDebugUnitTest --tests "*StorageAccessTest*"` → FAIL (unresolved `StorageAccess`, manifest assertions).
- [ ] **Step 3: implement** as in the spec; the Activity comes from unwrapping `ContextWrapper.baseContext`.
- [ ] **Step 4: run** the test class → PASS; full `:app:testDebugUnitTest` → PASS.
- [ ] **Step 5: commit** `Android 8-10: storage permission instead of All files access`.

### Task 2: GPU frames behind an explicit version check

**Files:** Modify `wayland/Frames.kt` (interface `GpuFrames { val current: Bitmap?; fun update(buffer: WlBuffer, damage: List<Rect>): Boolean; fun release() }`, `HardwareFrames : GpuFrames`, `create` without `supported`), `wayland/Surface.kt` (`frames: GpuFrames?`, creation behind `Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q`).

- [ ] **Step 1: RED** — `./gradlew :app:lintDebug`; `NewApi` issues listed (7 before Task 1, the `Surface.kt` ones remain).
- [ ] **Step 2: implement.**
- [ ] **Step 3: GREEN** — `./gradlew :app:lintDebug` → 0 `NewApi`, 0 `InlinedApi` in `LinuxEnv.kt`; unit tests PASS.
- [ ] **Step 4: commit** `Wayland: GPU frames only after an explicit Android 10 check`.

### Task 3: Check on the phone, changelog, review, merge

- [ ] CHANGELOG `## Unreleased` → Fixes: the crash at start on Android 8–10 with Linux installed; storage there through Android's permission; Files shows the folder after access is granted.
- [ ] S24 (when the user says the phone is free): debug build over 0.4.0 keeps data; Settings → Linux shows "Access granted"; in Linux `test -d /sdcard/Download && echo ok`; a Linux program window draws (GPU frames path).
- [ ] Final review (opus subagent) of the branch; fix Critical/Important with a failing test first; merge to main after the user's OK.
