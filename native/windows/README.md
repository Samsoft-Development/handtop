# Windows programs: HandTop's box64 + Wine package

HandTop runs Windows programs inside its Linux with:

- **box64**: it runs x86_64 Linux programs on arm64, translating their code with its dynarec.
- **Wine**: Kron4ek's x86_64 build in **WoW64** mode, which also runs 32-bit Windows programs
  without 32-bit Linux libraries. Snapdragon 8 Gen 3 and newer have no 32-bit ARM, so box86
  and multiarch are not an option.

The distributions' box64 differs from one distribution to the next, and two Android limits
need changes in the package itself. So HandTop builds its own package, like `handtop-mesa`.

| Problem on Android | What the package does |
|---|---|
| SELinux refuses `execmod`: a written private file mapping cannot become executable. Wine relocates DLLs in place and then asks for read+execute. | box64 is linked with `--wrap=mprotect`. `box64-mprotect-retry.c` retries without `PROT_EXEC` when Android says `EACCES`. box64 never runs x86 pages natively. |
| box64's Vulkan wrapper faults in `vkCreateInstance` during Wine's display setup. Wine then keeps `display_lock`, and every window hangs. | `bin/wine` sets `BOX64_NOVULKAN=1`. OpenGL and Direct3D ≤ 9 still use the GPU through Zink. |
| Wine offers to download Mono and Gecko by itself. | `mscoree` is off until HandTop installs Wine Mono; `mshtml` is always off. |
| box64 built on a newer glibc (Ubuntu 26.04: 2.43) must still run on Debian 13 (2.41). glibc 2.43 gave eight float math functions new symbol versions. | `box64-glibc-compat.h` is force-included and binds them to `GLIBC_2.17`. The script refuses any other symbol newer than 2.41. |
| box64 0.4.4 wraps no `wl_data_source` listener. When the compositor asks Wine for the copied text (`send`), libwayland calls Wine's x86 handler as arm64 code, and the program dies of `SIGILL`. | `box64-wl-data-source.patch` adds the wrapper, like box64's own for `wl_data_offer`. Copied text then goes both ways between Windows and Linux programs (Wayland's `wl_data_device`). |
| Wine's `ntdll.so` needs `libgcc_s.so.1` for x86_64, which box64 runs as x86 code rather than replacing it with the native one. Debian and Ubuntu have it in a cross-compiler package, Fedora has none. | The package brings Ubuntu's (`libgcc-s1-amd64-cross`, GCC 16, pinned) in `lib/x86_64`; `bin/wine` and `bin/wineserver` point `BOX64_LD_LIBRARY_PATH` there. |
| Office's license service (`OSPPSVC.EXE`) crashes in about half of the runs: box64's dynarec sometimes mistranslates the code that its protection library decrypts into memory. Office's installer (`setup.exe`) completes only with safer dynarec settings. | `etc/box64rc` has per-program sections: the interpreter for the library's address range in `[OSPPSVC.EXE]`, safer flags and no call/ret optimisation in `[setup.exe]`. `bin/wine` points `BOX64_RCFILE` there unless the user set one; `~/.box64rc` still applies on top. |

Windows windows use Wine's Wayland driver (`winewayland.drv`), because only there does text
from the Android keyboard (any language) arrive. HandTop sets it in the prefix.

## Building

```sh
sh native/windows/build-windows.sh            # inside HandTop's Linux (Debian 13, Ubuntu 26.04 or Fedora)
```

The script:
1. downloads and checks the pinned sources (box64, Wine, the x86_64 `libgcc_s.so.1`);
2. builds box64 with `box64-handtop.cmake` appended and `box64-wl-data-source.patch` applied;
3. refuses a box64 that needs a glibc newer than Debian 13's;
4. strips Wine's headers and import libraries;
5. packs `opt/handtop-windows` into `handtop-windows-<wine>-<box64>-<revision>-arm64.tar.xz`;
6. prints the file's size and SHA-256.

Publish the file as the project release `windows-<version>`, then put the size and hash into
`WindowsPackage.kt`.

## Inside Linux

`/opt/handtop-windows`:
- `bin/box64`;
- `etc/box64rc`: box64 settings for single Windows programs (Office);
- `lib/x86_64/libgcc_s.so.1`;
- `wine/` (Wine);
- `bin/wine` and `bin/wineserver`: environment + box64;
- `bin/handtop-windows`: `run`, `open`, `builtin`, `stop`, `icon`, used by HandTop's Files, Start and Settings;
- `LICENSES/`;
- `VERSION`.

HandTop links the three commands into `/usr/local/bin`. The one Wine prefix is `/root/.wine`.
