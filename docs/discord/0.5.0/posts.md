# Discord posts for HandTop 0.5.0

Posted to the SamSoft community server: the announcement in #announcements (by the "HandTop" webhook).
The post is the text after its `<!-- post … -->` line.

<!-- post: announcement | channel: announcements | images: docs/discord/0.5.0/01-notepad-plus-plus.jpg -->
**HandTop 0.5.0 alpha: Windows programs**
HandTop now runs Windows programs, with box64 and Wine:
• **Settings → Windows programs** downloads and sets everything up (about 85 MB). Fonts, .NET and Visual C++ are optional extras;
• Files runs `.exe`, `.msi`, `.bat` and `.lnk` files, and installed programs appear in Start under «Windows»;
• keyboard input (Russian too), the clipboard, sound, and OpenGL and Direct3D 9 on the GPU work;
• tested with Notepad++ and 7-Zip. It needs Debian, Ubuntu or Fedora in HandTop.
⚠️ **A new package name:** 0.5.0 installs next to the old HandTop instead of over it. Set up Linux in the new one, then remove the old one. Removing it deletes its Linux, so copy out what you keep there first.
Download: <https://github.com/nokiastore9/handtop/releases/tag/v0.5.0>
Questions and bugs: <#1575975955480973412>
