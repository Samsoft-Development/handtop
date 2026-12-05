# Discord posts for HandTop 0.4.0

Posted to the SamSoft community server: the guides in #getting-started (by the HandTop bot, in this order),
then the announcement in #announcements (by the "HandTop" webhook). Each post is the text between its
`<!-- post … -->` line and the next one; `images` are attached in that order (paths relative to the repo).
`{getting-started}` becomes the new channel's mention when posting.

<!-- post: guide-1 | channel: getting-started | images: docs/discord/0.4.0/01-desktop.jpg -->
## 1 · What is HandTop
HandTop turns an Android phone into a PC-style desktop: windows, a taskbar, a Start menu, terminals and **real Linux** (Debian, Ubuntu, Alpine or Fedora) with its desktop programs — each in its own window. No root needed.

Use it on the phone itself, or on a monitor with Samsung DeX, a mouse and a keyboard.

**What you need**
• Android 8.0 or newer on a 64-bit ARM phone
• For fast 3D and smooth Linux programs: a Snapdragon (Adreno) GPU. Other phones work too, but Linux programs draw on the CPU, much slower
• Free storage for Linux and the programs you install in it

⚠️ HandTop is an **alpha**: so far it has been tested on one phone, a Galaxy S24 Ultra. Expect bugs, and please tell us about them in <#1575975955480973412>.

Source and docs: <https://github.com/nokiastore9/handtop>

<!-- post: guide-2 | channel: getting-started | images: docs/screenshots/06-linux.jpg -->
## 2 · Install and first run
**1. Install the app**
• Download the newest `handtop-…-alpha.apk` from <https://github.com/nokiastore9/handtop/releases> and open it on the phone.
• If Android asks, allow your browser or file manager to install apps.
• Updating? A new APK installs over the old one and keeps your Linux and settings. 0.5.0 is the exception: it has a new package name, so it installs next to 0.4.x. Set up Linux in it, then remove the old HandTop.

**2. First start**
• HandTop opens full screen with its own desktop and taskbar.
• Allow notifications if Android asks: they keep terminals and music running in the background.
• To see your phone's notifications on the taskbar, tap the bell → **Open notification access** and switch HandTop on.

**3. Install Linux**
• Tap **Linux Terminal** on the desktop, choose a distribution and tap **Install**.
• Not sure which one? Pick **Debian** or **Ubuntu**: most guides on the web are written for them.
• The download is 4–68 MB, and Linux unpacks in a few minutes.
• Then HandTop sets Linux up by itself: GPU drivers, X11, sound. The progress is on the taskbar; wait for **Linux is ready**.

You can change or remove the distribution later in Settings → Linux.

<!-- post: guide-3 | channel: getting-started | images: docs/discord/0.4.0/02-start-menu.jpg, docs/discord/0.4.0/05-theme-soft.jpg, docs/discord/0.4.0/06-theme-glossy.jpg -->
## 3 · The basics
**Start menu** — the **H** button on the taskbar:
• search on top: just start typing;
• Favorites, Recent, All programs and your Linux programs by section;
• long-press or right-click a program to add it to Favorites or to the desktop;
• Settings, About and Exit at the bottom.

**Windows**
• Drag a window by its title bar; resize it by its edges.
• Drag it to the left or right edge to fill half the screen, or to the top to maximize.
• Long-press its taskbar button for a menu: minimize, maximize, close.

**The desktop**
• Long-press or right-click the wallpaper: add a Linux program or a widget, change the wallpaper.
• Drag icons wherever you like.

**Make it yours** — in Settings:
• Desktop → Theme: Modern, Classic, Soft or Glossy (pictured).
• Display → the interface scale and, on the phone, Landscape, Portrait or Automatic.

**No mouse?** Long-press the keyboard button on the taskbar: the screen becomes a laptop touchpad with a pointer.

<!-- post: guide-4 | channel: getting-started | images: docs/discord/0.4.0/03-programs.jpg, docs/screenshots/programs/dev-modern.jpg -->
## 4 · Linux programs
Install programs in **Linux Terminal** with your distribution's package manager. You are already root inside Linux, so no `sudo`.

**A first try** (Debian / Ubuntu):
```
apt update
apt install -y mousepad ristretto galculator gnome-mines
```
Alpine: `apk add …` · Fedora: `dnf install …`

**Where to find them**
• Installed programs show up in Start, in their section (Office, Graphics, Games…), and in **Linux apps** with their own icons.
• You can also start one from the terminal by its name, for example `mousepad`.

**Bigger programs** that work: LibreOffice, GIMP, Inkscape, Blender, Visual Studio Code, Audacity.

**Good to know**
• Snap and Flatpak packages don't work in HandTop: use your distribution's normal packages.
• Linux sees the phone's files as `/sdcard` after Settings → Linux → Phone storage → **Allow access**.
• Programs can open files and links in Android apps: `handtop-open FILE`.
• x86 Linux programs are not supported yet. Windows programs are: see **Settings → Windows programs** (Debian, Ubuntu or Fedora).

<!-- post: guide-5 | channel: getting-started | images: docs/screenshots/programs/office-modern.jpg -->
## 5 · DeX, mouse and keyboard
**On a monitor with Samsung DeX**
• Start DeX, open HandTop from DeX's apps and maximize its window.
• The interface scale for DeX or a monitor is set apart from the phone's: Settings → Display.

**Other phones:** if your phone has video out over USB-C, a USB-C to HDMI adapter mirrors its screen. Keep HandTop in landscape, then add a Bluetooth or USB mouse and keyboard.

**Mouse**
• Right-click opens menus: on the wallpaper, on icons, on taskbar buttons.
• The wheel scrolls; cursors change on window edges for resizing.

**Keyboard shortcuts**
• `Ctrl+Alt+T` — a new terminal
• `Alt+F4` — close the window
• `Ctrl+Shift+C` / `Ctrl+Shift+V` — copy / paste in a terminal
• `Ctrl +` / `Ctrl -` — terminal font size
• In Start, just type to search; Enter, the arrows and Esc work.

**On the phone screen**, a row above the on-screen keyboard has the keys a phone lacks: Esc, Tab, Ctrl, Alt, Shift, the arrows, Home, End, Page Up, Page Down and Delete. Tap Ctrl, then S: save. Settings → Display turns the row off. With a hardware keyboard, it hides by itself.

<!-- post: guide-6 | channel: getting-started | images: docs/discord/0.4.0/04-music.jpg, docs/discord/0.4.0/01-desktop.jpg -->
## 6 · Music and widgets
**Music** — open it from Start (allow access to music when Android asks):
• albums with covers, artists, all tracks and folders, with search;
• playlists and a queue with shuffle and repeat;
• it keeps playing with the window closed or the screen off, with Android's media notification and headset buttons;
• audio files from Files open in it;
• only some folders? The gear in Music → choose them;
• it stops with **Exit** in Start, or after 10 minutes on pause with no Music window.

**Desktop widgets** — long-press or right-click the wallpaper → **Add widget…**, then drag them anywhere:
• **Clock**: 24- or 12-hour, seconds; tap it for the calendar.
• **Weather**: by your approximate location or a city you pick, °C or °F; tap it for the 7-day forecast. No account; only rounded coordinates leave the phone.
• **Linux**: the processor and memory Linux uses; tap it for Linux System.
• **Player**: what plays in Music or in Android apps (YouTube, music apps), with its cover and controls. For Android apps it needs notification access (see guide 2).

<!-- post: guide-7 | channel: getting-started | images: -->
## 7 · Common problems and where to ask
**No notifications on the taskbar**
Tap the bell → **Open notification access** and switch HandTop on. If Android says "Restricted setting": Settings → Apps → HandTop → ⋮ → **Allow restricted settings**, then try again.

**Linux programs close by themselves** (Android 12+)
Android may stop background processes (the "phantom process killer"). Settings → Android → Background processes shows how to turn it off.

**Linux doesn't see my files**
Settings → Linux → Phone storage → **Allow access**, then open a new terminal.

**A program has no sound or is slow right after installing Linux**
Wait until the taskbar says **Linux is ready**, then start the program again.

**Linux programs are slow**
Fast graphics need a Snapdragon (Adreno) GPU. On other phones Linux programs draw on the CPU.

**Still stuck? Ask in <#1575975955480973412>.** Please write:
• your phone and Android version;
• the HandTop version (Start → About);
• the Linux distribution;
• what you did and what happened, with a screenshot if you can.

You can also open an issue: <https://github.com/nokiastore9/handtop/issues> or write to samsoft627@gmail.com.

<!-- post: announcement | channel: announcements | images: docs/discord/0.4.0/01-desktop.jpg, docs/discord/0.4.0/02-start-menu.jpg, docs/discord/0.4.0/04-music.jpg, docs/discord/0.4.0/06-theme-glossy.jpg -->
**HandTop 0.4.0 alpha is out**
• **Portrait mode** on the phone: every window full screen, a compact taskbar; turn the phone and everything keeps running
• **A new Start menu** in two columns: search, Favorites and your Linux programs by section
• **Music**: a player for the phone's music that keeps playing in the background
• **Desktop widgets**: clock, weather, Linux processor and memory, and a player for Android apps
• **Two new themes**: Soft and Glossy
• The keys a phone keyboard lacks (Esc, Tab, Ctrl, Alt, arrows…) above it in Linux programs
• Drag and drop with X11 programs
Download: <https://github.com/nokiastore9/handtop/releases/tag/v0.4.0>
New here? Start with {getting-started}
Questions and bugs: <#1575975955480973412>
