# Windows Programs, Stage 2 (games, frames without copies) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Programs that draw with Vulkan or OpenGL in Wayland windows (Linux, and Windows through Wine's Wayland driver) show their frames with no CPU copy; games get mouse capture (Ctrl+Alt+G gives the mouse back), true fullscreen with letterboxing and lower sound latency; four old games are installed and played on DeX.

**Architecture:** HandTop's Wayland server gets its own extension `handtop_buffers_v1`. HandTop allocates an `AHardwareBuffer`, gives the program its dma-buf, and draws that same buffer with `Bitmap.wrapHardwareBuffer`; a colour filter swaps red and blue for BGRA content. A buffer goes back to the program only after Android has stopped reading it. Mesa's Wayland WSI (new patch `0003`) builds swapchain images over these buffers, importing the dma-buf with an explicit linear layout, and waits for the GPU before each commit. Patch `0002` (shared memory) remains the fallback. Pointer constraints and relative pointer map to `View.requestPointerCapture()`. Fullscreen is a new window mode. The Wine prefix settings and the DirectX 9 component live in the existing Windows setup.

**Tech Stack:** Kotlin, Android Views (API 29 hardware bitmaps, pointer capture), C/JNI (NDK `AHardwareBuffer`), HandTop's own Wayland server, Mesa 26.3.1 (C, meson, wayland-scanner) built in GitHub Actions on arm64, Wine 11 + box64, PulseAudio pipe sink, JUnit 4 (`unitTests.isReturnDefaultValues = true`: Android classes are stubs in tests, so pure logic uses plain types such as `wayland.Box`).

**Spec:** `docs/superpowers/specs/2026-12-06-windows-stage2-games-design.md`

## Global Constraints

- No root, proot, HandTop Android ≥ 8. Frames without copies need Android 10+ (`Bitmap.wrapHardwareBuffer`, API 29), Adreno and HandTop's Mesa. Everywhere else the `wl_shm` path stays unchanged.
- `handtop_buffers_v1` is advertised only if a probe allocation and handle check succeed when the server starts. The check: the first fd is a dma-buf of ≥ stride × height × 4 bytes. On any failure the program falls back to `wl_shm`; nothing crashes.
- Buffer formats:
  - The `AHardwareBuffer` is always R8G8B8A8 or R8G8B8X8.
  - Client formats, as DRM fourcc: `AB24`/`XB24` (RGBA byte order, no swap) and `AR24`/`XR24` (BGRA, red/blue swapped on display).
  - Any other format → `buffer_failed`.
- Releasing buffers:
  - `wl_buffer.release` is sent only when Android no longer reads the buffer.
  - A chain has ≥ 3 buffers; Mesa asks for 4.
- Mesa:
  - The build is ours, 26.3.1, one new patch `native/mesa/patches/0003-…`; `0002` stays.
  - Package revision 3 (`26.3.1-3`), built by `.github/workflows/mesa.yml` via `workflow_dispatch` on this branch.
  - The release tag `mesa-26.3.1-3` only with the user's OK.
- Mouse capture:
  - Ctrl+Alt+G gives the mouse back and is not passed to the program while a lock exists.
  - The mouse also comes back when the window loses focus, is minimized, when HandTop pauses, or when the program unlocks.
  - A click on the window captures again while the lock holds.
- Fullscreen:
  - The window covers the whole HandTop desktop, with no frame.
  - The taskbar is hidden while the fullscreen window is active and shown over it when it is not.
  - Content is fitted proportionally with black bars, and input is mapped into the program's coordinates.
- GPU name: Adreno only if Wine accepts it and every game that runs with the placeholder also runs with it. Otherwise the placeholder stays and the reason goes into the ROADMAP. Video memory: 2048 MB.
- Downloads:
  - Official sources only. The four games are pre-approved; name their size to the user when each download starts.
  - DirectX June 2010 comes only from Microsoft's address, as a component the user sees with its size.
  - Anything else (build tools, test programs, Mesa source) needs the user's OK first, naming the source and size.
- Games: up to ~4 h each, if a game fails for reasons outside HandTop. After every hour of that, ask the user: change the game, skip it, or end the game checks. The reason goes into the ROADMAP.
- Sound: target ≤ ~0.1 s, measured before and after. Playing audible sound needs the user's OK; silent streams are fine for measuring.
- Device checks:
  - Run them on DeX. I drive games myself: mouse through `uinput -` (REL_X/REL_Y/BTN_LEFT), keys through adb.
  - Before any input, check the screen is awake, there is no keyguard, and HandTop has focus.
  - Never send Alt+F4 on DeX. Force-stop HandTop before `adb install -r`.
- User-visible strings go in `values/strings.xml` (English, apostrophes as `\'`) and `values-ru/strings.xml`.
- Commit after each task; ask before every push.

## Review Focus

1. A program exits or crashes with buffers still shown or waiting for release. Expected: no crash, its `AHardwareBuffer`s are freed, and no `wl_buffer.release` goes to a destroyed buffer. Tests: Task 3 `forgottenBufferIsNotReleased`, `clearReturnsWaitingAndCurrent`.
2. A game keeps rendering while its window is minimized or HandTop is in the background, so Android draws no frames. Expected: buffers still come back and the game does not freeze. Test: Task 3 `expiredReleasesWithoutFrames`.
3. Ctrl+Alt+G pressed when nothing holds the mouse. Expected: the key combination reaches the program unchanged. Test: Task 5 `hotkeyPassesThroughWithoutLock`.
4. A game locks the pointer while its window is not active, for example while it loads behind another window. Expected: no capture until the person clicks the game's window. Test: Task 5 `lockOnUnfocusedWindowWaitsForClick`.
5. A tap or click on the black bars of a letterboxed game. Expected: nothing reaches the game, rather than an out-of-range coordinate. Test: Task 6 `pointInBarsIsOutside`.

---

### Task 1: Shared buffers in native code: allocate, export, check

**Files:**
- Modify: `app/src/main/cpp/handtop.c`, `app/src/main/java/am/samsoft/handtop/wayland/Native.kt`
- Create: `app/src/main/java/am/samsoft/handtop/wayland/SharedBuffers.kt`
- Test: `app/src/test/java/am/samsoft/handtop/wayland/SharedBuffersTest.kt`

**Interfaces:**
- Produces:
  - `Native.hbCreateShared(width: Int, height: Int, ahbFormat: Int): Long`: usage `GPU_SAMPLED_IMAGE | GPU_COLOR_OUTPUT`; returns 0 on failure; freed with the existing `Native.hbRelease(handle)`.
  - `Native.hbExport(handle: Long): LongArray?`: returns `[dmabufFd, dmabufBytes, stridePixels]`, or null when the handle message carries no fd. The caller owns the fd.
  - `object SharedBuffers`:
    - constants `AB24 = 0x34324241`, `XB24 = 0x34324258`, `AR24 = 0x34325241`, `XR24 = 0x34325258`, `AHB_RGBA = 1`, `AHB_RGBX = 2`;
    - `data class Format(val ahbFormat: Int, val swapRedBlue: Boolean)`;
    - `fun format(drm: Int): Format?`;
    - `fun validSize(width: Int, height: Int): Boolean` (1..8192);
    - `fun strideBytes(dmabufBytes: Long, stridePixels: Int, width: Int, height: Int): Int?`;
    - `fun allocate(width: Int, height: Int, format: Format): SharedAllocation?`;
    - `val available: Boolean`.
  - `class SharedAllocation(val handle: Long, val fd: Int, val strideBytes: Int)`.

- [ ] **Step 1: Write the failing tests** in `SharedBuffersTest`:

```kotlin
@Test fun rgbaOrderNeedsNoSwap() {
    assertEquals(Format(AHB_RGBA, false), SharedBuffers.format(AB24))
    assertEquals(Format(AHB_RGBX, false), SharedBuffers.format(XB24))
}
@Test fun bgraOrderSwapsRedAndBlue() {
    assertEquals(Format(AHB_RGBA, true), SharedBuffers.format(AR24))
    assertEquals(Format(AHB_RGBX, true), SharedBuffers.format(XR24))
}
@Test fun otherFormatsAreRefused() { assertNull(SharedBuffers.format(0x30335241)); assertNull(SharedBuffers.format(0)) }
@Test fun strideFromTheSpike() { assertEquals(5120, SharedBuffers.strideBytes(3_584_000, 1280, 1024, 700)) }
@Test fun dmabufSmallerThanTheImageIsRefused() { assertNull(SharedBuffers.strideBytes(3_583_999, 1280, 1024, 700)) }
@Test fun strideNarrowerThanTheWidthIsRefused() { assertNull(SharedBuffers.strideBytes(10_000_000, 1000, 1024, 700)) }
@Test fun sizesOutsideOneTo8192AreRefused() {
    assertFalse(SharedBuffers.validSize(0, 600)); assertFalse(SharedBuffers.validSize(800, -1))
    assertFalse(SharedBuffers.validSize(8193, 600)); assertTrue(SharedBuffers.validSize(8192, 8192))
}
```

- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "am.samsoft.handtop.wayland.SharedBuffersTest"`. Expected: FAIL, unresolved references.
- [ ] **Step 3: Implement** `format`, `validSize` and `strideBytes` in `SharedBuffers.kt`.
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Implement the native side and `allocate`/`available`.**
  - `hbExport`, as in the spike:
    - `socketpair(AF_UNIX, SOCK_STREAM)`, `AHardwareBuffer_sendHandleToUnixSocket`, then `recvmsg` with room for 4 fds;
    - keep fd 0 and close the rest;
    - `lseek(fd, 0, SEEK_END)` gives `dmabufBytes`; `AHardwareBuffer_describe` gives `stridePixels`.
  - `allocate` = `validSize` + `hbCreateShared` + `hbExport` + `strideBytes`. It frees the buffer and closes the fd on any failure.
  - `available` is computed once (lazy). It is true only if all of these hold:
    - `SDK_INT ≥ 29`;
    - `allocate(64, 64, …)` succeeds for both `AHB_RGBA` and `AHB_RGBX`;
    - `Bitmap.wrapHardwareBuffer` is non-null for both.
  - `available` logs `HandTopWayland: shared buffers on`, or `… off (<reason>)`.
  - If R8G8B8X8 does not wrap on the phone, X formats answer `buffer_failed`. Ledger that ruling.
- [ ] **Step 6: Run** `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest`. Expected: BUILD SUCCESSFUL, all tests pass.
- [ ] **Step 7: Commit** `Wayland: allocate and export GPU buffers for programs`.

### Task 2: The `handtop_buffers_v1` protocol in HandTop's server

**Files:**
- Create: `native/protocols/handtop-buffers-v1.xml`, `app/src/main/java/am/samsoft/handtop/wayland/HandTopBuffers.kt`
- Modify: `wayland/Core.kt` (split `WlBuffer`), `wayland/Frames.kt` and `wayland/Surface.kt` (types only), `wayland/WaylandServer.kt` (global 14)
- Test: `app/src/test/java/am/samsoft/handtop/wayland/HandTopBuffersTest.kt`

**The protocol (v1), exactly:**
- `handtop_buffers_v1`:
  - request 0 `destroy` (destructor);
  - request 1 `create_buffer(new_id<wl_buffer> buffer, int width, int height, uint format)`;
  - event 0 `buffer_ready(object<wl_buffer> buffer, fd dmabuf, uint stride, uint offset)`;
  - event 1 `buffer_failed(object<wl_buffer> buffer)`.
- The XML description states the contract:
  - The `wl_buffer` is usable only after `buffer_ready`.
  - After `buffer_failed` the client destroys it and uses `wl_shm`.
  - Formats are `AB24`, `XB24`, `AR24`, `XR24`.
  - The memory is linear and uncompressed, at least stride × height bytes.
  - `wl_buffer.release` comes only when the compositor no longer reads the buffer.

**Interfaces:**
- Consumes: Task 1 `SharedBuffers`, `SharedAllocation`.
- Produces:
  - `abstract class WlBuffer(client: Client, id: Int) : Resource(client, id, 1)`: `abstract val width: Int`, `abstract val height: Int`, `fun release()`.
  - `class ShmBuffer(client, id, val pool: WlShmPool, val offset: Int, override val width: Int, override val height: Int, val stride: Int, val format: Int) : WlBuffer`: the old `WlBuffer` body. `GpuFrames.update` takes `ShmBuffer`.
  - `class SharedBuffer(client, id, val allocation: SharedAllocation, override val width: Int, override val height: Int, val swapRedBlue: Boolean) : WlBuffer`:
    - `val bitmap: Bitmap`, wrapped once;
    - `destroyed()` calls `hbRelease`. The `Bitmap` keeps its own reference while Android still draws it.
    - Task 3 adds `var holder: WlSurface?`, and `destroyed()` then also calls `holder?.bufferGone(this)`.
  - `WlSurface.commit` handles only `ShmBuffer` here (`copyFrom`). It ignores `SharedBuffer` and `DeadBuffer` until Task 3.
  - `class DeadBuffer(client, id) : WlBuffer`: size 0×0, for a failed request. A surface ignores it.
  - `class HandTopBuffers(client, id) : Resource`: global name 14 `"handtop_buffers_v1"`, version 1, listed only when `SharedBuffers.available`.
  - `object HandTopBuffersEvents`: `fun ready(w: EventWriter, bufferId: Int, fd: Int, strideBytes: Int, offset: Int)` and `fun failed(w: EventWriter, bufferId: Int)`.

- [ ] **Step 1: Write the failing tests** (`ints(w)` reads `w.bytes[0 until w.size]` as little-endian ints):

```kotlin
@Test fun readyEventCarriesBufferStrideOffsetAndFd() {
    val w = EventWriter()
    HandTopBuffersEvents.ready(w, bufferId = 7, fd = 42, strideBytes = 5120, offset = 0)
    w.finish(3, 0)
    assertEquals(listOf(3, (20 shl 16) or 0, 7, 5120, 0), ints(w))
    assertEquals(listOf(42), w.fds)
}
@Test fun failedEventNamesTheBuffer() {
    val w = EventWriter(); HandTopBuffersEvents.failed(w, bufferId = 7); w.finish(3, 1)
    assertEquals(listOf(3, (12 shl 16) or 1, 7), ints(w)); assertTrue(w.fds.isEmpty())
}
```

- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "am.samsoft.handtop.wayland.HandTopBuffersTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** the XML, the `WlBuffer` split and `HandTopBuffers`.
  - `create_buffer` with a bad size or format, or a failed `allocate`, registers a `DeadBuffer` and sends `buffer_failed`.
  - Otherwise it registers a `SharedBuffer` and sends `buffer_ready` with `offset` 0.
  - The fd is sent once and then closed by `Client.event`, as keymap fds already are.
  - Add the global as `globals = listOf(...) + listOfNotNull(sharedGlobal)`.
- [ ] **Step 4: Run** the same command, then the full suite. Expected: PASS.
- [ ] **Step 5: Device check.** Build and force-stop HandTop, `adb install -r`, open HandTop on DeX, start a terminal. Run `adb logcat -d -s HandTopWayland | findstr shared`. Expected: `shared buffers on`. Programs still draw as before (nothing asks for the extension yet).
- [ ] **Step 6: Commit** `Wayland: handtop_buffers_v1 hands programs GPU buffers`.

### Task 3: Show shared buffers without copying; give them back safely

**Files:**
- Create: `app/src/main/java/am/samsoft/handtop/wayland/ReleaseQueue.kt`
- Modify: `wayland/Surface.kt`, `wayland/WaylandWindowContent.kt` (red/blue paint), `wayland/WaylandServer.kt` (frame hook), `DesktopActivity.kt` (frame commit callback)
- Test: `app/src/test/java/am/samsoft/handtop/wayland/ReleaseQueueTest.kt`

**Interfaces:**
- Consumes: Task 2 `SharedBuffer`, `ShmBuffer`, `DeadBuffer`.
- Produces:
  - `class ReleaseQueue<B : Any>(framesToWait: Int = 2, timeoutMs: Long = 100)`:
    - `fun shown(buffer: B, nowMs: Long)`: the buffer becomes current; the previous current buffer, if different, starts waiting.
    - `fun frameDrawn(): List<B>`: buffers that have waited `framesToWait` frames.
    - `fun expired(nowMs: Long): List<B>`: buffers that have waited ≥ `timeoutMs`.
    - `fun forget(buffer: B)`.
    - `fun clear(): List<B>`: everything waiting, plus the current buffer.
    - `val waiting: Boolean`.
  - `WlSurface.swapRedBlue: Boolean`. `WlSurface.bitmap` returns the current `SharedBuffer.bitmap` when one is attached.
  - `SharedBuffer.holder: WlSurface?`, set when the buffer is shown. `WlSurface.bufferGone(buffer: SharedBuffer)` is called from `SharedBuffer.destroyed()`.
  - `WaylandServer.frameCommitted()` and `WaylandServer.frameHook: ((() -> Unit) -> Unit)?`. The activity sets `frameHook` to register a one-shot `ViewTreeObserver.registerFrameCommitCallback` on the decor view.

- [ ] **Step 1: Write the failing tests** (`A`, `B`, `C` are distinct objects):

```kotlin
@Test fun replacedBufferWaitsTwoFrames() {
    q.shown(A, 0); q.shown(B, 1)
    assertEquals(emptyList<Any>(), q.frameDrawn()); assertEquals(listOf(A), q.frameDrawn())
}
@Test fun currentBufferIsNeverReleased() { q.shown(A, 0); repeat(5) { assertTrue(q.frameDrawn().isEmpty()) } }
@Test fun twoCommitsInOneFrameBothWait() { q.shown(A, 0); q.shown(B, 0); q.shown(C, 0); q.frameDrawn(); assertEquals(listOf(A, B), q.frameDrawn()) }
@Test fun reattachedBufferStopsWaiting() { q.shown(A, 0); q.shown(B, 0); q.shown(A, 0); q.frameDrawn(); assertEquals(listOf(B), q.frameDrawn()) }
@Test fun expiredReleasesWithoutFrames() { q.shown(A, 0); q.shown(B, 10); assertTrue(q.expired(109).isEmpty()); assertEquals(listOf(A), q.expired(110)) }
@Test fun forgottenBufferIsNotReleased() { q.shown(A, 0); q.shown(B, 0); q.forget(A); q.frameDrawn(); assertTrue(q.frameDrawn().isEmpty()) }
@Test fun clearReturnsWaitingAndCurrent() { q.shown(A, 0); q.shown(B, 0); assertEquals(setOf(A, B), q.clear().toSet()) }
```

- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "am.samsoft.handtop.wayland.ReleaseQueueTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** `ReleaseQueue`.
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Wire it into `WlSurface.commit`.**
  - A `SharedBuffer`:
    - drops `GpuFrames` and software content, but not the queue;
    - goes into `queue.shown(buffer, now)` with `holder = this`;
    - gets no immediate `release()`.
  - While `queue.waiting`, the surface asks `server.frameHook` for the next frame, and posts a 100 ms check on the main handler that releases whatever `expired` returns.
  - A `ShmBuffer`, a null attach, or surface destruction release everything `clear()` returns.
  - `bufferGone` calls `forget`, and also drops the current content if that buffer was current.
  - `drawTree` uses a second `Paint` with a `ColorMatrixColorFilter` that swaps rows 0 and 2 when `surface.swapRedBlue`.
- [ ] **Step 6: Run** `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest`. Expected: BUILD SUCCESSFUL, all pass. The device check is in Task 4, which brings the first client.
- [ ] **Step 7: Commit** `Wayland: show programs' GPU buffers directly and return them after Android is done`.

### Task 4: Mesa patch 0003 (swapchains over HandTop's buffers), package revision 3

**Files:**
- Create: `native/mesa/patches/0003-wsi-wayland-handtop-buffers.patch`
- Modify:
  - `native/mesa/build-mesa.sh`: `PACKAGE_REVISION=3`; before patching, copy `native/protocols/handtop-buffers-v1.xml` into `src/vulkan/wsi/`.
  - `native/mesa/README.md`;
  - `app/build.gradle.kts`: `26.3.1-3` and both SHA-256 values;
  - `linux/GpuDrivers.kt`: drop `MESA_VK_WSI_DEBUG=sw` and its comment; patch `0002` already does this on KGSL.
  - `GraphicsEnvTest.kt`, if it pins that variable.

**Decisions for the patch** (in `src/vulkan/wsi/wsi_common_wayland.c`, plus `wsi_common.c` only if the present wait needs it):
- The protocol code is generated with wayland-scanner (client header + private code), like Mesa's other Wayland protocols.
- The registry binds `handtop_buffers_v1` when it is advertised.
- At swapchain creation, a new buffer type applies when all of these hold:
  - the global is bound;
  - the format maps to `AB24`/`XB24`/`AR24`/`XR24`, with alpha versus opaque chosen as for `wl_shm` today;
  - the device has `VK_EXT_external_memory_dma_buf` and `VK_EXT_image_drm_format_modifier`.
- Image count is `max(requested, 4)`. For each image: `create_buffer`, then a roundtrip on the swapchain's queue.
- If any buffer fails, destroy what was made and take the old path (patch `0002`'s shared memory).
- Images:
  - `VkImageDrmFormatModifierExplicitCreateInfoEXT` with `DRM_FORMAT_MOD_LINEAR`, `rowPitch` = stride and `offset` = the event's offset;
  - `VkExternalMemoryImageCreateInfo` with dma-buf;
  - memory imported with `VkImportMemoryFdInfoKHR` + `VkMemoryDedicatedAllocateInfo`.
  - The program renders straight into them, with no blit.
- Before `wl_surface.attach/commit`, wait on the CPU for the image's present fence (the wait the sw path already does). An image is acquirable again only after its `wl_buffer.release`.
- With `HANDTOP_WSI_DEBUG=1`, print one line per swapchain to stderr: `handtop-wsi: shared WxH FORMAT xN` or `handtop-wsi: wl_shm (<reason>)`.

**Interfaces:**
- Consumes: Task 2 protocol, Task 3 display and release.
- Produces: packages `handtop-mesa-26.3.1-3-{glibc,musl}-arm64.tar.gz` in `native/mesa/prebuilt/`; `HANDTOP_WSI_DEBUG`.

- [ ] **Step 1: Get the Mesa 26.3.1 source** onto the PC, into a new directory in the scratchpad, with the user's OK (asked at plan handoff). Run `sha256sum` and compare with `MESA_SHA256` in `build-mesa.sh`. Expected: equal.
- [ ] **Step 2: Baseline on DeX with the current APK** (revision 2):
  - Run `vkcube` and `glmark2-es2-wayland -b clear -b build -b refract -b terrain` in an 800×600 window.
  - Take two screenshots of `vkcube` 100 ms apart.
  - Expected: scores close to the README table; write them down.
- [ ] **Step 3: Write patch `0003`** and the `build-mesa.sh` change. Apply all three patches to a clean copy with `git apply --check`. Expected: no errors.
- [ ] **Step 4: Commit** `Mesa: Wayland swapchains over HandTop's buffers (patch 0003, revision 3)`. Then push the branch (with the user's OK from the handoff) and run `gh workflow run mesa.yml --ref windows-stage2` and `gh run watch`. Expected: both jobs green. On a compile error, fix it and push again; every push uses the same OK.
- [ ] **Step 5: Install the new packages.**
  - `gh run download` both artifacts into `native/mesa/prebuilt/`, then `certutil -hashfile … SHA256`.
  - Pin the version and both SHA-256 values in `app/build.gradle.kts` and drop the variable from `GpuDrivers`.
  - Run `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest`, force-stop HandTop, install, and open a Linux terminal.
  - Expected: HandTop reinstalls Mesa by itself, and `/opt/handtop-mesa` reports `26.3.1-3`.
- [ ] **Step 6: Device checks on DeX.** Expected results:
  - `HANDTOP_WSI_DEBUG=1 vkcube` prints `handtop-wsi: shared`, with the same colours as the baseline screenshots, and no tears or flicker across 10 screenshots.
  - `glmark2-es2-wayland` (Zink) prints `shared`, and clear and build score above the baseline.
  - The spike's Wine D3D9 and OpenGL test programs show correct colours.
  - Resizing a running `vkcube`, then minimizing and restoring it: it keeps drawing after the restore and does not hang.
  - `glxgears` (X11) still runs, on the copy path.
  - With acceleration off in Settings, llvmpipe draws as before.
  - Only if the user says the phone is free: on the phone's own screen, Linux and Wine GPU windows still show. Otherwise ledger that this check is left for later.
- [ ] **Step 7: Commit** `Mesa 26.3.1-3: frames without copies on Adreno`, together with the README update (patch `0003`, new measurements).

### Task 5: Mouse capture for games

**Files:**
- Create: `app/src/main/java/am/samsoft/handtop/wm/MouseCapture.kt`, `app/src/main/java/am/samsoft/handtop/wayland/PointerConstraints.kt`
- Modify:
  - `wayland/Seat.kt`: relative motion; no absolute motion while captured;
  - `wayland/WaylandServer.kt`: globals 15 and 16;
  - `wayland/WaylandWindowContent.kt`: `requestPointerCapture`, `onCapturedPointerEvent`, `onPointerCaptureChange`, click to capture again;
  - `DesktopActivity.kt`: Ctrl+Alt+G, focus loss, minimize, `onPause`;
  - `res/values/strings.xml`, `res/values-ru/strings.xml`: the hint.
- Test: `app/src/test/java/am/samsoft/handtop/wm/MouseCaptureTest.kt`

**Interfaces:**
- Produces:
  - `class MouseCapture`:
    - `enum class Action { NONE, CAPTURE, RELEASE }`, `val captured: Boolean`;
    - `fun lockRequested(windowFocused: Boolean): Action`;
    - `fun lockEnded(): Action`;
    - `fun hotkey(): Action?`: null means "not ours, pass the key on";
    - `fun focusLost(): Action`;
    - `fun clicked(): Action`;
    - `fun systemReleased()`.
  - Wayland side:
    - `zwp_pointer_constraints_v1` (global 15, v1): `lock_pointer`, `confine_pointer`; objects `zwp_locked_pointer_v1` and `zwp_confined_pointer_v1` (events `locked`/`unlocked`, `confined`/`unconfined`).
    - `zwp_relative_pointer_manager_v1` (global 16, v1): `get_relative_pointer`; `zwp_relative_pointer_v1.relative_motion`.
    - `Seat.relativeMotion(dx: Double, dy: Double)` sends `relative_motion(utime_hi, utime_lo, dx, dy, dx, dy)` plus `wl_pointer.frame` to the focused client.
  - Confine without a hidden cursor is accepted, but nothing is captured. If a game turns out to mouse-look through confine only, treat confine with a hidden cursor as a lock, and ledger the ruling.

- [ ] **Step 1: Write the failing tests** (`c = MouseCapture()`):

```kotlin
@Test fun lockOnFocusedWindowCaptures() { assertEquals(CAPTURE, c.lockRequested(true)); assertTrue(c.captured) }
@Test fun hotkeyReleasesAndIsSwallowed() { c.lockRequested(true); assertEquals(RELEASE, c.hotkey()); assertFalse(c.captured) }
@Test fun hotkeyWhileReleasedIsSwallowedAndDoesNothing() { c.lockRequested(true); c.hotkey(); assertEquals(NONE, c.hotkey()) }
@Test fun hotkeyPassesThroughWithoutLock() { assertNull(c.hotkey()) }
@Test fun clickRecapturesWhileLockHolds() { c.lockRequested(true); c.hotkey(); assertEquals(CAPTURE, c.clicked()) }
@Test fun focusLossReleasesThenClickRecaptures() { c.lockRequested(true); assertEquals(RELEASE, c.focusLost()); assertEquals(CAPTURE, c.clicked()) }
@Test fun unlockByProgramReleasesForGood() { c.lockRequested(true); assertEquals(RELEASE, c.lockEnded()); assertEquals(NONE, c.clicked()) }
@Test fun lockOnUnfocusedWindowWaitsForClick() { assertEquals(NONE, c.lockRequested(false)); assertFalse(c.captured); assertEquals(CAPTURE, c.clicked()) }
@Test fun systemReleaseKeepsLockForClick() { c.lockRequested(true); c.systemReleased(); assertFalse(c.captured); assertEquals(CAPTURE, c.clicked()) }
```

- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "am.samsoft.handtop.wm.MouseCaptureTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** `MouseCapture`.
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Implement the protocols and the Android side.**
  - One `MouseCapture` per window content.
  - Capture only with a mouse: the window passes `windowFocused && hasMouse` to `lockRequested`, where `hasMouse` means some `InputDevice` has `SOURCE_MOUSE`. With touches only, nothing is captured, as today.
  - CAPTURE: `requestFocus()`, then `requestPointerCapture()`, then show the hint: `mouse_capture_hint` = "Ctrl+Alt+G releases the mouse" / «Ctrl+Alt+G — вернуть мышь». It is a label at the top centre of the window, for 3 s.
  - Captured events:
    - `ACTION_MOVE` → `relativeMotion(x / scale, y / scale)`;
    - `ACTION_BUTTON_PRESS`/`ACTION_BUTTON_RELEASE` → `pointerButton`;
    - `ACTION_SCROLL` → `pointerAxis`.
  - `DesktopActivity.dispatchKeyEvent`: on G with Ctrl and Alt, a non-null `hotkey()` swallows both the key down and the key up.
  - Deactivation, minimize and `onPause` call `focusLost()`.
  - The click that recaptures is not passed to the game.
- [ ] **Step 6: Run** `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest`. Expected: BUILD SUCCESSFUL, all pass. The device check comes with the first game, in Task 9.
- [ ] **Step 7: Commit** `Games: mouse capture with pointer lock and relative motion (Ctrl+Alt+G)`.

### Task 6: True fullscreen

**Files:**
- Create: `app/src/main/java/am/samsoft/handtop/wayland/Letterbox.kt`
- Modify:
  - `wm/DesktopWindow.kt`: `Mode.FULLSCREEN`: no title bar, padding or elevation; it remembers the mode to return to.
  - `wm/DesktopArea.kt`: a FULLSCREEN window gets `Box(0, 0, width, max(height, screenHeight))`, where `var screenHeight` is set by the activity to the height of the area plus the taskbar.
  - `DesktopActivity.kt`:
    - the taskbar is `GONE` while the active window is FULLSCREEN, and `VISIBLE` (drawn over it) otherwise, keeping the IME rule;
    - `clipChildren = false` on the root and the area;
    - `WindowControl.setFullscreen` and `isFullscreen`.
  - `wayland/Toplevel.kt`: `requestState(width, height, activated, maximized, fullscreen)`.
  - `wayland/XdgShell.kt`: opcode 11 `set_fullscreen`, opcode 12 `unset_fullscreen`; configure state 2.
  - `wayland/Xwm.kt`: `_NET_WM_STATE_FULLSCREEN` maps to fullscreen (maximize stays for the MAXIMIZED atoms); `requestState` writes the FULLSCREEN atom into `_NET_WM_STATE`.
  - `wayland/WaylandWindowContent.kt`: in fullscreen it draws through the letterbox transform; `hit()` maps through `toContent`; `ToplevelView.setFullscreen(Boolean)`.
- Test: `app/src/test/java/am/samsoft/handtop/wayland/LetterboxTest.kt`

**Interfaces:**
- Produces:
  - `object Letterbox`:
    - `fun fit(viewW: Int, viewH: Int, contentW: Int, contentH: Int): Box`: centred and proportional; content ≤ 0 fills the whole view.
    - `fun toContent(fit: Box, surfaceW: Int, surfaceH: Int, x: Float, y: Float): Pair<Double, Double>?`: null in the bars.
  - The aspect comes from the viewport source if one is set, otherwise from the buffer size ÷ buffer scale. Wine stretches 800×600 to the output with `wp_viewporter`, so the source gives the real aspect.
  - Drawing: `translate(fit.left, fit.top)`, then `scale(fit.width / (surface.width × s), fit.height / (surface.height × s))`, over the whole surface tree. Bars are black.

- [ ] **Step 1: Write the failing tests:**

```kotlin
@Test fun fourByThreeOnWideScreenGetsSideBars() { assertEquals(Box(240, 0, 1680, 1080), Letterbox.fit(1920, 1080, 800, 600)) }
@Test fun wideContentOnFourByThreeGetsTopAndBottomBars() { assertEquals(Box(0, 150, 1600, 1050), Letterbox.fit(1600, 1200, 1920, 1080)) }
@Test fun sameAspectFillsTheView() { assertEquals(Box(0, 0, 1920, 1080), Letterbox.fit(1920, 1080, 1280, 720)) }
@Test fun emptyContentFillsTheView() { assertEquals(Box(0, 0, 1920, 1080), Letterbox.fit(1920, 1080, 0, 0)) }
@Test fun pointMapsIntoSurfaceSpace() {
    val fit = Box(240, 0, 1680, 1080)
    assertEquals(960.0 to 540.0, Letterbox.toContent(fit, 1920, 1080, 960f, 540f))
    assertEquals(0.0 to 0.0, Letterbox.toContent(fit, 1920, 1080, 240f, 0f))
}
@Test fun pointInBarsIsOutside() { assertNull(Letterbox.toContent(Box(240, 0, 1680, 1080), 1920, 1080, 100f, 500f)) }
```

- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "am.samsoft.handtop.wayland.LetterboxTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** `Letterbox`.
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Implement** the mode, the taskbar rule, xdg and X11 fullscreen, and drawing plus input through the letterbox.
- [ ] **Step 6: Device check on DeX:**
  - `glmark2-es2-wayland --fullscreen`: no frame, taskbar hidden, the picture fills the desktop.
  - Click another window from the Start menu, or minimize the game: the taskbar shows over the game and the game keeps its size. Click its taskbar button: the taskbar hides again.
  - Quit glmark2: the taskbar comes back.
  - X11: if `wmctrl` or `xdotool` is already in the distribution, use it to request fullscreen for `glxgears`. If neither is, ledger that the X11 path is covered by review only; installing them needs the user's OK.
  - Letterboxing is checked with the first 4:3 game in Task 9.
- [ ] **Step 7: Run** `.\gradlew.bat :app:testDebugUnitTest`, then commit `Windows: true fullscreen with letterboxing`.

### Task 7: GPU name and video memory in the Wine prefix

**Files:**
- Modify: `windows/WindowsPrefix.kt` (`registry()`)
- Test: `app/src/test/java/am/samsoft/handtop/windows/WindowsPrefixTest.kt`

**What is known:** the shipped `wined3d.dll` (Wine 11, both architectures) contains no "Qualcomm" or "Adreno" string. Its GPU table has no Qualcomm entry, so a registry override with vendor 0x5143 is expected to be ignored ("Invalid GPU override").

- [ ] **Step 1: Experiment on the phone.**
  - In the prefix: `wine reg add "HKCU\Software\Wine\Direct3D" /v VideoPciVendorID /t REG_DWORD /d 0x5143 /f`, the same with `VideoPciDeviceID` set to the KGSL chip id, then run the spike's D3D9 program with `WINEDEBUG=+d3d`.
  - Expected: an "Invalid GPU override" warning and the description stays the placeholder.
  - If Wine instead shows an Adreno description, keep the IDs and add them to the test in Step 2.
  - Remove the experiment keys afterwards.
- [ ] **Step 2: Write the failing test** `registrySetsTwoGigabytesOfVideoMemory`:

```kotlin
val reg = WindowsPrefix.registry()
assertTrue(reg.contains("[HKEY_CURRENT_USER\\Software\\Wine\\Direct3D]\r\n\"VideoMemorySize\"=\"2048\""))
```

- [ ] **Step 3: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "am.samsoft.handtop.windows.WindowsPrefixTest"`. Expected: FAIL.
- [ ] **Step 4: Implement** the lines in `registry()`. Run again. Expected: PASS.
- [ ] **Step 5: Commit** `Windows: 2 GB video memory for games`. Ledger the GPU-name ruling: what Wine did and that the placeholder stays. It goes into the ROADMAP in Task 11.

### Task 8: Lower sound latency

**Files:**
- Create: `app/src/main/java/am/samsoft/handtop/audio/SoundLatency.kt`
- Modify: `audio/SoundBridge.kt`
- Test: `app/src/test/java/am/samsoft/handtop/audio/SoundLatencyTest.kt`

**Decisions:**
- The reader sets the FIFO's capacity to 8192 bytes (`fcntl F_SETPIPE_SZ = 1031`, about 43 ms) instead of 64 KB (about 341 ms).
- `AudioTrack` uses `PERFORMANCE_MODE_LOW_LATENCY`, with a buffer of `max(minBufferSize, 40 ms)`.
- While playing, every 5 s, log `HandTopSound: latency <total> ms (pipe <p> ms, track <t> ms)`:
  - pipe: bytes waiting (`FIONREAD`) ÷ 192;
  - track: frames written minus the frame position from `AudioTrack.getTimestamp`, in ms.
- If underruns are heard or logged, raise the pipe to 16384 and ledger it.

**Interfaces:**
- Produces:
  - `object SoundLatency`:
    - `fun pipeMs(queuedBytes: Int): Int` (48 kHz, 4 bytes per frame);
    - `fun trackMs(framesWritten: Long, framePosition: Long, sinceTimestampNanos: Long): Int`;
    - `const val PIPE_BYTES = 8192`.

- [ ] **Step 1: Write the failing tests:**
  - `pipeMs(65536) == 341`, `pipeMs(8192) == 42`, `pipeMs(0) == 0`;
  - `trackMs(4800, 2400, 0) == 50`;
  - `trackMs(4800, 2400, 10_000_000) == 40` (the frames played since the timestamp count as gone);
  - `trackMs(100, 200, 0) == 0` (never negative).
- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "am.samsoft.handtop.audio.SoundLatencyTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** `SoundLatency`. Run again. Expected: PASS.
- [ ] **Step 4: Measure "before"** with the logging only (the old 64 KB and 100 ms settings). In the Linux terminal: `pacat --raw --format=s16le --rate=48000 --channels=2 < /dev/zero`, which plays silence, for 30 s. Read `adb logcat -d -s HandTopSound`. Expected: total about 300–400 ms.
- [ ] **Step 5: Apply** the pipe size and the low-latency track. Measure again. Expected: total ≤ 100 ms, and no `underrun` warnings in the log.
- [ ] **Step 6: Commit** `Sound: Linux sound latency from ~0.35 s to under 0.1 s`. Note both measurements for the ROADMAP.

### Task 9: Four games on DeX, played by me

**Files:** fixes found while playing (each one TDD, with its own commit); notes for the ROADMAP in the ledger.

**Order:** AssaultCube (OpenGL, small; the first check of mouse capture), Quake III Arena demo (OpenGL, 4:3, the letterbox check), Unreal Tournament 99 via OldUnreal (Direct3D 9), Trackmania Nations Forever (Direct3D 9, keyboard).

- [ ] **Step 1: Ask the user once** whether games may play audible sound. If not: game volume at 0 in the games' own settings; sound is checked by the log only.
- [ ] **Step 2: For each game, in order:**
  1. Tell the user its download size and start it.
     - AssaultCube: the Windows installer from the project's GitHub releases.
     - Q3 demo: the original Q3ADemo installer from archive.org.
     - UT99: the OldUnreal Windows installer, which fetches the game image from archive.org itself.
     - TMNF: the official Nadeo/Ubisoft installer.
  2. Install through HandTop's Files (run the `.exe`), as a person would. Start the game from Start.
  3. Play for about 10 minutes with mouse look, firing or driving, and menus.
     - Mouse via `uinput -`: REL_X/REL_Y sweeps, BTN_LEFT.
     - Keys via `adb shell input keyevent` after the focus check.
  4. Record:
     - whether it starts;
     - fps on DeX: the game's own counter (`stat fps`, `cg_drawFPS 1`, AssaultCube's `showfps 1`), or `WINEDEBUG=+fps` when started from the terminal;
     - mouse capture, Ctrl+Alt+G and recapture by click;
     - fullscreen and letterbox;
     - sound (log or ear) and any problem found.
  5. If the game needs d3dx9, xact or xaudio (a missing DLL in the Wine log), do Task 10, then come back.
- [ ] **Step 3: Time rule.** After every hour spent on a game that fails for reasons outside HandTop (box64, Wine, the installer, sign-in), ask the user with AskUserQuestion: change the game, skip it, or end the game checks. Stop at about 4 h. Ledger the reason.
- [ ] **Step 4: Run** `.\gradlew.bat :app:testDebugUnitTest` after the fixes. Expected: all pass. Ledger one line per game.

### Task 10 (only if a game needs it): «DirectX 9 для старых игр» component

**Files:**
- Modify: `windows/WindowsComponents.kt` (`Component.DIRECTX9`), `windows/WindowsSetup.kt` (`Step.DIRECTX9`, title), `windows/WindowsPage.kt` (the checkbox under the other components), `res/values*/strings.xml`
- Test: `WindowsComponentsTest.kt`, `WindowsSetupTest.kt`, `WindowsPageTest.kt`

**Decisions:**
- Download: Microsoft `directx_Jun2010_redist.exe` from `download.microsoft.com`. Its size and SHA-256 are taken from the downloaded file and compared with winetricks' pin for the same file.
- Install:
  - Unpack with `wine directx_Jun2010_redist.exe /Q /T:<temp>`.
  - Then, with Wine's `extrac32`, extract only the x86 and x64 `d3dx9_24…43`, `d3dcompiler_33…43`, `xactengine2_0…3_7`, `xaudio2_0…7` and `x3daudio1_0…7` into `syswow64` and `system32`.
  - Set DLL overrides `native,builtin` for these DLLs. Delete the temp folder.
- Installed means `drive_c/windows/syswow64/d3dx9_43.dll` exists.

- [ ] **Step 1: Write the failing tests.**
  - `directX9IsOneMicrosoftDownload`: one download, host `download.microsoft.com`, bytes > 0.
  - `directX9StepComesAfterVcRuntime`: in `steps(...)` with all options.
  - `directX9InstalledWhenD3dx943Exists`: a temp rootfs.
  - The page shows the checkbox with its size, through the existing page test helper.
- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "am.samsoft.handtop.windows.*"`. Expected: FAIL.
- [ ] **Step 3: Implement.** Run again, then the full suite. Expected: PASS.
- [ ] **Step 4: Device check:** add the component from Settings → Windows-программы and confirm the game that needed it now starts.
- [ ] **Step 5: Commit** `Windows: DirectX 9 component for old games`.

### Task 11: ROADMAP, docs, final review, PR

**Files:** `docs/ROADMAP.md` (section «Windows, этап 2»), `native/mesa/README.md`, `docs/superpowers/specs/2026-12-06-windows-stage2-games-design.md` (status line only)

- [ ] **Step 1: Write the ROADMAP section.** It records:
  - fps before and after the copy-free frames, and the sound latency before and after;
  - per game: starts or not, fps, mouse, fullscreen, sound, problems;
  - the GPU-name ruling, and whether DirectX 9 was needed;
  - new findings, numbered after 25.
- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest :app:lintDebug`. Expected: all pass, no new lint errors.
- [ ] **Step 3: Final review** per superpowers:executing-plans: a fresh reviewer on the whole branch, then one fix pass.
- [ ] **Step 4: Commit.** Ask the user:
  - (a) may I push the branch and open a PR;
  - (b) may I tag and release `mesa-26.3.1-3`. Builds without `native/mesa/prebuilt/` fetch it from there, so the release must exist before merging.
