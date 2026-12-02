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

/**
 * Whether the page offers «Remove…»: for a set-up package, and for one whose setup stopped
 * halfway (it takes the space of a whole one).
 */
fun windowsRemovable(page: WindowsPageState, packageVersion: String?): Boolean = when (page) {
    WindowsPageState.INSTALLED, WindowsPageState.UPDATE -> true
    WindowsPageState.NOT_INSTALLED -> packageVersion != null
    else -> false
}

/** What an install started from elsewhere (Linux setup, opening an .exe) includes: fonts for documents. */
val DEFAULT_OPTIONS = WindowsSetup.Options(fonts = true, dotnet = false, vcRuntime = false)
