# proot

Sources of [termux/proot](https://github.com/termux/proot) (commit `0e4287546a7df1a7f4395c75f7eca8b62d5f2cc9`),
the Android-maintained fork of PRoot. Licensed under the GNU GPL v2 or later — see [COPYING](COPYING).

Built by Gradle (see `buildSrc/.../BuildProotTask.kt`) into two executables shipped as
`lib*.so` so Android extracts them to the app's nativeLibraryDir, the only place an app
targeting API 29+ may `execve()` from:

- `libproot.so` — proot itself, with talloc linked statically;
- `libproot-loader.so` — the loader (`src/loader`), found through `PROOT_LOADER`
  (built with `PROOT_UNBUNDLE_LOADER`, so it is never written to app data).

Changes made by HandTop are marked with a comment at the top of the file:

- `src/extension/ashmem_memfd/ashmem_memfd.c`: added the missing `<string.h>` include
  (implicit declarations are errors with NDK r30 clang).
- `src/extension/sysvipc/sysvipc_sem.c`, `sysvipc_internal.h`, `sysvipc.c`: SEM_UNDO. When a
  process ends, the semaphore operations it made with SEM_UNDO are reverted, as the kernel does
  (SETVAL drops them, IPC_RMID discards them). Without it, Audacity failed every second start: the
  semaphore it holds while it runs stayed taken after it closed. Test: `tests/sysvipc-sem-undo.py`,
  run inside HandTop's Linux.
- `src/extension/proc_maps/proc_maps.c` (new; registered in `extension.h`, `GNUmakefile` and
  `cli/cli.c`, always on unless `PROOT_NO_PROC_MAPS` is set): `/proc/<PID>/maps` shows guest
  paths. The kernel names mapped files by their host path inside the rootfs; VLC computes its
  plugin directory from it and started without plugins. Opening the file opens a copy written at
  that moment, as the mountinfo extension does. Test: `tests/proc-maps.py`.
