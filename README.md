<img src="docs/brand/handtop-icon.svg" width="96" alt="HandTop">

# HandTop — Desktop in your hand

**A PC-style desktop for Android: windows, a taskbar, terminals and real Linux with its desktop apps.**
No root required. For phones, tablets and external screens, with or without Samsung DeX.

> [!WARNING]
> **Early version — 0.7.1 alpha.** HandTop is young and changes fast, so expect rough edges,
> bugs and things that will be reworked. So far it has been tested on one phone, a Samsung Galaxy
> S24 Ultra (Snapdragon 8 Gen 3). Ideas and bug reports are welcome, see [Support](#support).

## Vibe-coded

HandTop is a vibe-coding project by **Samson**. It is built by talking to an AI coding
agent, [Claude Code](https://claude.com/claude-code). The agent writes the code, the tests and these
docs. Samson sets the direction, tries every build on a real phone and decides what ships. The
commits name the AI as their co-author.

## Screenshots

| | |
|---|---|
| ![The Linux terminal, GNOME Text Editor and KCalc on the desktop](docs/screenshots/01-desktop.jpg) | ![The full-screen launcher](docs/screenshots/02-launcher.jpg) |
| Linux programs in their own windows: the terminal, GNOME Text Editor (GTK 4) and KCalc (Qt / KDE) | The full-screen launcher, with the programs' own icons |
| ![The Classic theme with Linux programs](docs/screenshots/03-classic.jpg) | ![Dragging a file between two Files windows](docs/screenshots/04-files.jpg) |
| The Classic theme reaches Linux programs too: GNOME Calculator, KCalc and Mines | Files: drag a file from one window into another |
| ![glmark2 on the Adreno GPU](docs/screenshots/05-gpu.jpg) | ![Choosing a Linux distribution](docs/screenshots/06-linux.jpg) |
| 3D on the Adreno GPU: glmark2 through Mesa Turnip + Zink | Choose a distribution: Debian, Ubuntu, Alpine, Fedora |

### Well-known programs, on a monitor with Samsung DeX

Ubuntu 26.04 in HandTop on a Galaxy S24 Ultra, HandTop's window maximized in DeX. Left: the
Modern theme, right: the Classic theme.

| Modern | Classic |
|---|---|
| ![Visual Studio Code, Firefox and the terminal](docs/screenshots/programs/dev-modern.jpg) | ![Visual Studio Code, Firefox and the terminal, Classic theme](docs/screenshots/programs/dev-classic.jpg) |
| Development: Visual Studio Code with HandTop's own source, Firefox and the terminal | |
| ![LibreOffice Writer and Calc](docs/screenshots/programs/office-modern.jpg) | ![LibreOffice Writer and Calc, Classic theme](docs/screenshots/programs/office-classic.jpg) |
| Office: LibreOffice Writer and Calc side by side | |
| ![GIMP and Inkscape](docs/screenshots/programs/graphics-modern.jpg) | ![GIMP and Inkscape, Classic theme](docs/screenshots/programs/graphics-classic.jpg) |
| Graphics: GIMP 3 and Inkscape | |
| ![Celluloid and Audacity](docs/screenshots/programs/media-modern.jpg) | ![Celluloid and Audacity, Classic theme](docs/screenshots/programs/media-classic.jpg) |
| Multimedia: Celluloid (mpv) playing Big Buck Bunny, Audacity | |
| ![Blender on the Adreno GPU](docs/screenshots/programs/3d-modern.jpg) | ![Blender on the Adreno GPU, Classic theme](docs/screenshots/programs/3d-classic.jpg) |
| 3D: Blender 5 on the Adreno GPU, OpenGL 4.6 through Zink on Turnip | |

Big Buck Bunny © Blender Foundation, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/).

### Older Windows games, full screen in DeX

Windows games through box64 and Wine, full screen on a monitor with Samsung DeX, Galaxy S24 Ultra.
The frame rates are the games' own counters.

| | |
|---|---|
| ![AssaultCube](docs/screenshots/games/assaultcube.jpg) | ![Unreal Tournament](docs/screenshots/games/unreal-tournament.jpg) |
| AssaultCube 1.3, OpenGL: about 60 FPS with 8 bots | Unreal Tournament (OldUnreal 469f), Direct3D 9: 56–70 FPS |
| ![Quake III Arena demo](docs/screenshots/games/quake3-demo.jpg) | ![Trackmania Nations Forever](docs/screenshots/games/trackmania-nations-forever.jpg) |
| Quake III Arena demo, OpenGL: 81–93 FPS | Trackmania Nations Forever, Direct3D 9: about 26 FPS in races |

The games and their artwork belong to their owners.

## Install

1. Download `handtop-0.7.1-alpha.apk` from [Releases](https://github.com/Samsoft-Development/handtop/releases).
2. Open it on the phone. If Android asks, allow your browser or file manager to install apps.
3. Start HandTop and tap **Linux Terminal**, choose a distribution and tap **Install**. Linux is
   downloaded (4–68 MB) and sets itself up in a few minutes.

Coming from 0.5.0, 0.6.x or 0.7.0? 0.7.1 installs over it and keeps Linux, Windows programs and settings.
Coming from 0.4.1 or older? HandTop has had a new package name since 0.5.0, so it installs next
to the old HandTop instead of over it: set up Linux in the new one, then remove the old one (see
the [changelog](CHANGELOG.md)).

HandTop needs Android 8.0 or newer on a 64-bit ARM phone. GPU acceleration needs a Snapdragon
(Adreno) GPU. On Android 12 and newer, see Settings → Android about the background process limit.

## What works now

- Desktop with wallpapers (9 built-in or your own picture) and shortcuts you can add, remove and drag;
  taskbar with clock, start menu, notifications
- **Desktop widgets**: a clock, the weather (Open-Meteo, by location or a city), Linux's processor
  and memory, and a player for what plays in Android apps (cover, seek bar, controls), added from
  the desktop's menu and dragged anywhere, in the look of the theme
- **Music**: a music player for the phone's music — albums with covers, artists, all tracks,
  folders, search, playlists, a queue with shuffle and repeat; plays on in the background with
  Android's media notification, the lock screen and headset buttons; audio files from Files play
  in it, and the player widget shows and opens it
- **Themes** (Settings → Desktop → Theme): Modern (dark, translucent); Classic — gray 3D windows,
  menus and controls, its own colour icons, no shadows, blur or animations; Soft — light windows,
  centered titles, round title buttons, a dark taskbar; Glossy — blue gradient title bars and
  taskbar, a green Start button, beige 3D controls. Classic and Glossy reach Linux programs too:
  GTK 2, GTK 3, GTK 4 and libadwaita, Qt 5/6 and KDE programs get bevelled controls in the theme's
  colours, on every distribution, without installing anything
- **Interface scale** from 50 to 130 %, separately for the phone screen (70 % at first) and for
  DeX or a monitor
- **The screen as a touchpad**, with a pointer: tap to click, hold for a right click or to drag,
  two fingers to scroll (long-press the keyboard button on the taskbar)
- Windows: drag, resize (mouse cursors on the frame), minimize, maximize,
  snap to the left / right half or full screen by dragging to the edge; a long press (or right
  click) on a window's taskbar button opens its menu
- **Linux Terminal** through proot as fake root, no root needed. One-tap install of an official
  Docker Hub image (sha256-verified): **Debian 13**, **Ubuntu 26.04 LTS**, **Alpine**, **Fedora** —
  with their package managers (`apt`, `apk`, `dnf`). Switch or remove it in Settings
- **Linux apps in their own windows**: HandTop is the Wayland compositor, X11 apps run through
  Xwayland; the clipboard is shared
- **Full-screen launcher** for Linux programs, with search and the programs' own icons
- **Windows programs** (Settings → Windows programs, on Debian, Ubuntu or Fedora): HandTop
  downloads its own box64 + Wine 11 package and sets it up. `.exe`, `.msi` and disc images run
  from Files, and installed programs appear in Start under «Windows». Russian and other keyboard
  input, the clipboard, sound, and OpenGL / Direct3D 9 on the GPU work. Microsoft fonts,
  .NET (Wine Mono) and Visual C++ runtimes are optional downloads (see
  [native/windows](native/windows/README.md))
- **Older Windows games**: true full screen (4:3 games get side bars), mouse capture for mouse
  look (Ctrl+Alt+G gives the mouse back, a click takes it again), sound about 0.1 s behind.
  Tested on DeX: AssaultCube, the Quake III Arena demo, Unreal Tournament (OldUnreal) and
  Trackmania Nations Forever
- **Microsoft Office 2010** (your own disc and key): Word, Excel and PowerPoint install from the
  disc image and open maximized above the taskbar, with Office's own title bar and their icons in
  Start. Tested with Office 2010 Professional Plus SP2 on DeX
- **Sound** from Linux apps (PulseAudio inside Linux, played by Android)
- **GPU acceleration on Snapdragon** (Adreno): OpenGL 4.6, OpenGL ES 3.2 and Vulkan 1.4 through
  Mesa Turnip + Zink, shipped in the APK (see [native/mesa](native/mesa/README.md))
- **Linux sets itself up** after installing: GPU drivers, X11, sound and `gpg` on every
  distribution, with the progress on the taskbar
- **Files**: a file manager for the phone and Linux — drag files between windows, onto folders or
  onto the desktop, select several with a finger, search, KDE places; Linux file managers can open
  files in Android apps (`handtop-open`)
- **On-screen keyboard only when you touch a text field**, as on Android: not when a window opens
  with its field active or a program moves the focus
- **Keys the phone keyboard lacks** above it in Linux programs (Esc, Tab, Ctrl, Alt, Shift,
  arrows, Home/End, Page Up/Down, Delete; Ctrl then a letter makes a shortcut), and the keyboard
  sees the text around the caret in GTK and Qt programs for autocorrection and suggestions
- Phone storage in Linux as `/sdcard` (optional "All files access")
- Settings in categories: display, desktop, notifications, Linux, Windows programs, graphics and sound, Android
- Android Terminal (the system shell), several terminals at once
- Terminals keep running in the background (foreground service) and survive DeX switches
- Extra keys row (Esc, Tab, Ctrl, Alt, arrows…) — hidden when a hardware keyboard is attached
- Mouse: right-click menu, wheel scrolling, hover highlights
- Shortcuts: `Ctrl+Alt+T` new terminal, `Alt+F4` close, `Ctrl+Shift+C/V` copy/paste, `Ctrl +/-` font size

## Known limitations

- Tested on one phone so far (Galaxy S24 Ultra). Other phones, makers and Android versions have
  not been tried yet.
- GPU acceleration needs a Snapdragon (Adreno) GPU. On other phones Linux programs draw on the CPU,
  which is much slower.
- Wayland programs on the GPU draw straight into HandTop's buffers; X11 programs still copy
  their frames through shared memory, so very light X11 scenes stop at a few hundred FPS.
- Android 12 and newer may stop Linux processes in the background (the "phantom process killer").
  Settings → Android shows its status and how to turn it off.
- Windows programs: games on DirectX 10/11/12 (DXVK) and gamepads are not there yet. Office 2010
  takes 1.5–2 minutes to start and does not install its updates; Office 2016 is not tested yet.
  Games heavy on the CPU run slower under box64 (Trackmania Nations Forever: ~26 FPS); Alpine cannot run them (Wine for x86 needs glibc). x86 Linux programs (box64 on its
  own) are not offered yet.

## Support

Questions, bug reports and ideas:

- Email: [samsoft627@gmail.com](mailto:samsoft627@gmail.com)
- [GitHub issues](https://github.com/Samsoft-Development/handtop/issues)

## Version history

See [CHANGELOG.md](CHANGELOG.md).

## Roadmap

The detailed plan and notes are in [docs/ROADMAP.md](docs/ROADMAP.md) (in Russian).

1. Desktop shell + terminal ✔
2. Linux userland via proot: Debian / Ubuntu / Alpine / Fedora ✔ (optional chroot with root — to do)
3. Own Wayland compositor: every Linux app is a separate window on the desktop ✔
4. Xwayland ✔, clipboard ✔, sound ✔, file sharing
5. GPU acceleration (Turnip + Zink on Snapdragon) ✔, frames without copying ✔ (Wayland), DeX polish
6. Themes: Modern, Classic, Soft and Glossy ✔; a classic look for Linux programs (GTK / Qt / KDE) ✔
7. Windows programs (box64 + Wine): programs and utilities ✔, older games ✔, Microsoft Office 2010 ✔, Office 2016; gamepads

## Building

Requirements: JDK 17+, Android SDK (platform 37, NDK 30.0.16138531). Works on Windows, Linux and macOS:
proot and its loader are compiled from `native/` by a Gradle task with plain NDK clang.

```sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`./gradlew assembleRelease` builds the release APK. It is signed when `keystore.properties` names a
key (see `app/build.gradle.kts`) and left unsigned otherwise.

## License

HandTop © 2026 Samson, under the [GNU GPL v3](LICENSE). Third-party code keeps its license:

- `terminal-emulator`, `terminal-view` — from [Termux](https://github.com/termux/termux-app), Apache 2.0
- `native/proot` — [termux/proot](https://github.com/termux/proot), GPL v2+
- `native/talloc` — [talloc](https://talloc.samba.org/), LGPL v3+
- `app/src/main/assets/linux-theme` — the classic theme for GTK (in the Classic and the Glossy colours), built by `tools/linux-theme` from the
  stylesheets of [GTK](https://gitlab.gnome.org/GNOME/gtk)'s Adwaita and [libadwaita](https://gitlab.gnome.org/GNOME/libadwaita), LGPL v2.1+
- [AndroidSVG](https://github.com/BigBadaboom/androidsvg) (a dependency) draws the SVG icons of Linux programs, Apache 2.0
- [XZ for Java](https://tukaani.org/xz/java.html) (a dependency) unpacks the Windows programs package, public domain (0BSD)
- The Windows programs package (downloaded, not in the APK): [box64](https://github.com/ptitSeb/box64), MIT, built with
  HandTop's changes (`native/windows`); [Wine](https://www.winehq.org/), LGPL v2.1+, the build by
  [Kron4ek](https://github.com/Kron4ek/Wine-Builds); `libgcc_s` for x86_64 from Ubuntu's GCC 16, GPL v3+ with
  the GCC Runtime Library Exception
