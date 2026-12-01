package org.handtop.desktop.windows

import android.content.Context
import org.handtop.desktop.linux.LinuxApp
import org.handtop.desktop.linux.LinuxApps

/** Starting Windows programs and Wine's own windows through `handtop-windows`. */
object WindowsRun {

    /** A program for [LinuxApps.launch] (its log, its windows, HandTop's service). */
    private fun app(id: String, name: String, execTemplate: String) = LinuxApp(
        id = id,
        name = name,
        comment = null,
        exec = execTemplate.replace(Regex("\\s*%[fF]"), ""),
        terminal = false,
        wmClass = null,
        searchText = "",
        iconFile = null,
        execTemplate = execTemplate,
    )

    /** Wine's own windows: the programs list with their uninstallers, or Wine's settings. */
    fun builtin(context: Context, name: String) {
        require(name == "uninstaller" || name == "winecfg")
        // Programs removed there leave the Start menu right after.
        LinuxApps.launch(context, app("handtop-windows-$name", "Windows", "handtop-windows builtin $name")) { WindowsMenu.sync(context.applicationContext) }
    }
}
