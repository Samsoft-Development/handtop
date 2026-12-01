package org.handtop.desktop.windows

import org.handtop.desktop.linux.Distro

/** What the settings page «Windows programs» shows. */
enum class WindowsPageState { NO_LINUX, UNSUPPORTED, NOT_INSTALLED, INSTALLING, INSTALLED, UPDATE }

/** The page's state: a run in progress shows over anything but a missing Linux. */
fun windowsPageState(distro: Distro?, installing: Boolean, installedVersion: String?): WindowsPageState = when {
    distro == null -> WindowsPageState.NO_LINUX
    installing -> WindowsPageState.INSTALLING
    !WindowsPackage.supports(distro) -> WindowsPageState.UNSUPPORTED
    installedVersion == null -> WindowsPageState.NOT_INSTALLED
    WindowsPackage.updateAvailable(installedVersion) -> WindowsPageState.UPDATE
    else -> WindowsPageState.INSTALLED
}

/** What an install started from elsewhere (Linux setup, opening an .exe) includes: fonts for documents. */
val DEFAULT_OPTIONS = WindowsSetup.Options(fonts = true, dotnet = false, vcRuntime = false)
