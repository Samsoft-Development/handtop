package org.handtop.desktop.windows

import android.content.Context
import android.util.Log
import org.handtop.desktop.linux.DistroCommands
import org.handtop.desktop.linux.LinuxApp
import org.handtop.desktop.linux.LinuxApps
import org.handtop.desktop.linux.LinuxEnv
import java.io.File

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

    /** What Files starts a Windows file with (a program, an installer, a shortcut). */
    fun app(): LinuxApp = app("handtop-windows-run", "Windows", "handtop-windows run %f")

    /** Runs [linuxPath] (an .exe, .msi, .bat or .lnk); an installer's programs reach Start when it ends. */
    fun run(context: Context, linuxPath: String) {
        val appContext = context.applicationContext
        LinuxApps.launch(context, app(), listOf(linuxPath)) { WindowsMenu.sync(appContext) }
    }

    /** Wine's own windows: the programs list with their uninstallers, or Wine's settings. */
    fun builtin(context: Context, name: String) {
        require(name == "uninstaller" || name == "winecfg")
        val appContext = context.applicationContext
        // Programs removed there leave the Start menu right after.
        LinuxApps.launch(context, app("handtop-windows-$name", "Windows", "handtop-windows builtin $name")) { WindowsMenu.sync(appContext) }
    }

    /** Ends every Windows program (HandTop's Exit), on its own thread. */
    fun stop(context: Context) {
        val app = context.applicationContext
        if (!WindowsPackage.isInstalled(app)) return
        Thread({
            try {
                val log = File(LinuxEnv.rootfs(app), "tmp/handtop-windows-run.log")
                DistroCommands.run(app, log, "timeout 10 handtop-windows stop") { _, _ -> }
            } catch (e: Exception) {
                Log.w("WindowsRun", "stop failed", e)
            }
        }, "windows-stop").start()
    }
}
