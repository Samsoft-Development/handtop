package am.samsoft.handtop.windows

import android.content.Context
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.format.Formatter
import android.util.Log
import am.samsoft.handtop.R
import am.samsoft.handtop.linux.Distro
import am.samsoft.handtop.linux.DistroCommands
import am.samsoft.handtop.linux.FileTrees
import am.samsoft.handtop.linux.LinuxEnv
import am.samsoft.handtop.linux.LinuxInstaller
import am.samsoft.handtop.linux.LinuxSetup
import am.samsoft.handtop.linux.LinuxSetup.Status
import am.samsoft.handtop.linux.TarExtractor
import am.samsoft.handtop.service.SessionService
import org.tukaani.xz.XZInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Paths
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Installing, updating and removing Windows programs support: HandTop's package
 * ([WindowsPackage]) unpacked into the distribution, the distribution's libraries it needs,
 * the Wine prefix with HandTop's settings ([WindowsPrefix]), the `wine` commands, optional
 * components and the Start menu entries. Each [Step] shows in the settings page and the
 * notification, like the Linux setup; the commands' output goes to [LOG].
 */
object WindowsSetup {

    enum class Step { DOWNLOAD, UNPACK, LIBRARIES, PREFIX, COMMANDS, FONTS, DOTNET, VCRUNTIME, MENU }

    data class Options(val fonts: Boolean, val dotnet: Boolean, val vcRuntime: Boolean)

    data class State(
        val steps: List<Pair<Step, Status>> = emptyList(),
        val running: Boolean = false,
        /** Removing, not installing. */
        val removing: Boolean = false,
        /** 0..1 over all steps. */
        val progress: Float = 0f,
        val detail: String = "",
        val error: String? = null,
    ) {
        val failed get() = !running && (error != null || steps.any { it.second == Status.FAILED })
        val finished get() = !running && steps.isNotEmpty() && !failed

        /** 1-based number of the step being worked on, for "2/6". */
        val position get() = steps.indexOfFirst { it.second == Status.RUNNING }.let { if (it < 0) steps.size else it + 1 }
    }

    /** Output of the setup's commands, in the distribution. */
    const val LOG = "/tmp/handtop-windows-setup.log"
    private const val REG = "tmp/handtop-windows.reg"
    /** [refreshRegistry]'s own copy: a menu sync may run while a setup imports [REG]. */
    private const val REFRESH_REG = "tmp/handtop-windows-refresh.reg"
    private const val COMPONENTS = "/tmp/handtop-windows-components"
    private const val BIN = "/opt/handtop-windows/bin"
    private val COMMAND_NAMES = listOf("wine", "wineserver", "handtop-windows")
    /** How long the first `wineboot` takes on a fast phone (~1 min): the step's progress guess. */
    private const val PREFIX_MS = 90_000L

    @Volatile
    var state = State()
        private set

    private val busy = AtomicBoolean(false)
    /** The user cancelled the installation going on. */
    private val cancelled = AtomicBoolean(false)

    /** A run (install or removal) is going on. */
    val isRunning get() = busy.get()

    private val listeners = CopyOnWriteArraySet<(State) -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun addListener(listener: (State) -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: (State) -> Unit) {
        listeners -= listener
    }

    /** The steps of an installation with [options], in order. */
    fun steps(options: Options): List<Step> = buildList {
        addAll(listOf(Step.DOWNLOAD, Step.UNPACK, Step.LIBRARIES, Step.PREFIX, Step.COMMANDS))
        if (options.fonts) add(Step.FONTS)
        if (options.dotnet) add(Step.DOTNET)
        if (options.vcRuntime) add(Step.VCRUNTIME)
        add(Step.MENU)
    }

    /**
     * The distribution's libraries the package needs (box64 runs Wine's Unix side with the
     * distribution's own Wayland, X11, sound, fonts and TLS libraries), plus cabextract (fonts),
     * icoutils (program icons) and bsdtar (disc images).
     */
    fun libraries(distro: Distro): List<String> = when (distro) {
        Distro.DEBIAN, Distro.UBUNTU -> listOf(
            "libxkbregistry0", "libfreetype6", "libfontconfig1", "libgnutls30t64", "libpulse0", "libgl1", "libegl1",
            "libwayland-client0", "libwayland-egl1", "libxkbcommon0", "libx11-6", "libxext6",
            "cabextract", "icoutils", "libarchive-tools",
        )
        Distro.FEDORA -> listOf(
            "libxkbcommon", "freetype", "fontconfig", "gnutls", "pulseaudio-libs", "libglvnd-glx", "libglvnd-egl",
            "libwayland-client", "libwayland-egl", "libX11", "libXext", "cabextract", "icoutils", "bsdtar",
        )
        Distro.ALPINE -> emptyList()
    }

    fun hasRoom(freeBytes: Long, neededBytes: Long): Boolean = freeBytes >= neededBytes

    /** What an installation with [options] downloads: the package and the chosen parts. */
    fun downloadBytes(options: Options): Long =
        WindowsPackage.DOWNLOAD_BYTES + components(options).sumOf { WindowsComponents.bytes(it) }

    /**
     * What it takes on disk: the package, a new prefix unless [prefixExists] (an update, or
     * programs kept at removal), and the chosen parts at about four times their download (Wine
     * Mono most).
     */
    fun diskBytes(options: Options, prefixExists: Boolean): Long =
        WindowsPackage.PACKAGE_BYTES + (if (prefixExists) 0 else WindowsPackage.PREFIX_BYTES) +
            components(options).sumOf { 4 * WindowsComponents.bytes(it) }

    private fun components(options: Options) = steps(options).mapNotNull { WindowsComponents.of(it) }

    /** Adding parts to an installed package: only theirs, then the Start menu. */
    fun addSteps(options: Options): List<Step> = steps(options).filter { WindowsComponents.of(it) != null } + Step.MENU

    /** What adding the parts downloads and takes on disk (about four times their download). */
    fun addBytes(options: Options): Long = components(options).sumOf { 5 * WindowsComponents.bytes(it) }

    fun title(context: Context, step: Step): String = when (step) {
        Step.DOWNLOAD -> context.getString(R.string.windows_step_download, Formatter.formatShortFileSize(context, WindowsPackage.DOWNLOAD_BYTES))
        Step.UNPACK -> context.getString(R.string.windows_step_unpack)
        Step.LIBRARIES -> context.getString(R.string.windows_step_libraries)
        Step.PREFIX -> context.getString(R.string.windows_step_prefix)
        Step.COMMANDS -> context.getString(R.string.windows_step_commands)
        Step.FONTS -> context.getString(R.string.windows_step_fonts)
        Step.DOTNET -> context.getString(R.string.windows_step_dotnet)
        Step.VCRUNTIME -> context.getString(R.string.windows_step_vcruntime)
        Step.MENU -> context.getString(R.string.windows_step_menu)
    }

    /** Installs (with [DEFAULT_OPTIONS]) once the Linux setup has finished: chosen in the Linux install window. */
    fun installAfterLinux(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_AFTER_LINUX, on).apply()
    }

    fun installsAfterLinux(context: Context) = prefs(context).getBoolean(KEY_AFTER_LINUX, false)

    /** Called by the Linux setup when a run ends (or finds nothing to do). Main thread. */
    fun onLinuxSetupFinished(context: Context, ok: Boolean) {
        if (!ok || !installsAfterLinux(context)) return
        installAfterLinux(context, false)
        if (!WindowsPackage.isInstalled(context)) install(context, DEFAULT_OPTIONS)
    }

    private fun prefs(context: Context) = context.getSharedPreferences("windows", Context.MODE_PRIVATE)

    /** Forgets the last run's outcome. Main thread. */
    fun reset() {
        if (isRunning || state == State()) return
        state = State()
        listeners.forEach { it(state) }
    }

    /** What the last installation included: a retry installs the same. */
    @Volatile
    var lastOptions = DEFAULT_OPTIONS
        private set

    /** The last run added parts to an installed package (a retry does the same). */
    @Volatile
    private var lastAdd = false

    /** Installs or updates; no-op while a run is going on or without a fitting distribution. */
    fun install(context: Context, options: Options) {
        val app = context.applicationContext
        val prefixExists = File(LinuxEnv.rootfs(app), "${WindowsPrefix.DIR}/system.reg").isFile
        start(app, options, add = false, steps(options), downloadBytes(options) + diskBytes(options, prefixExists))
    }

    /** Adds the parts chosen in [options] to the installed package: only their steps. */
    fun addParts(context: Context, options: Options) {
        val app = context.applicationContext
        if (WindowsPackage.installedVersion(LinuxEnv.rootfs(app)) == null) return
        start(app, options, add = true, addSteps(options), addBytes(options))
    }

    /** The last run again (the «Try again» button). */
    fun retry(context: Context) = if (lastAdd) addParts(context, lastOptions) else install(context, lastOptions)

    private fun start(app: Context, options: Options, add: Boolean, steps: List<Step>, needed: Long) {
        lastOptions = options
        lastAdd = add
        val distro = LinuxEnv.installedDistro(app)
        if (!WindowsPackage.supports(distro) || distro == null) return
        // Linux being installed, replaced or set up: its system is not ready for this.
        if (LinuxInstaller.isRunning || LinuxSetup.isRunning) return
        if (!busy.compareAndSet(false, true)) return
        val free = app.filesDir.usableSpace
        if (!hasRoom(free, needed)) {
            busy.set(false)
            publish(State(error = app.getString(R.string.windows_error_space,
                Formatter.formatShortFileSize(app, needed), Formatter.formatShortFileSize(app, free))), app)
            return
        }
        cancelled.set(false)
        publish(State(steps.map { it to Status.PENDING }, running = true), app)
        Thread({ run(app, distro, steps) }, "WindowsSetup").start()
    }

    /** An installation (not a removal) is going on and can be cancelled. */
    val canCancel get() = isRunning && !state.removing && !cancelled.get()

    /**
     * Stops the installation going on: a download at once (its part stays for the next try), a
     * Wine step by ending Wine, the distribution's packages when they are in. Main thread.
     */
    fun cancel(context: Context) {
        if (!canCancel || !cancelled.compareAndSet(false, true)) return
        val app = context.applicationContext
        publish(state.copy(detail = app.getString(R.string.windows_cancelling)), app)
        Thread({
            val rootfs = LinuxEnv.rootfs(app)
            if (WindowsPackage.packageVersion(rootfs) == null) return@Thread
            try {
                DistroCommands.run(app, File(rootfs, LOG.removePrefix("/")), "$BIN/wineserver -k") { _, _ -> }
            } catch (e: Exception) {
                Log.w(TAG, "ending Wine for the cancel failed", e)
            }
        }, "WindowsSetup-cancel").start()
    }

    /** Removes the package; the prefix (programs, their settings) too unless [keepPrograms]. */
    fun uninstall(context: Context, keepPrograms: Boolean) {
        val app = context.applicationContext
        if (LinuxInstaller.isRunning || LinuxSetup.isRunning) return
        if (!busy.compareAndSet(false, true)) return
        publish(State(running = true, removing = true), app)
        Thread({
            var error: String? = null
            try {
                remove(app, keepPrograms)
            } catch (e: Exception) {
                Log.e(TAG, "removal failed", e)
                error = e.message ?: e.javaClass.simpleName
            }
            finish(State(error = error), app)
        }, "WindowsSetup").start()
    }

    // ---- the run, on its own thread ----

    private fun run(app: Context, distro: Distro, steps: List<Step>) {
        val rootfs = LinuxEnv.rootfs(app)
        val statuses = steps.map { it to Status.PENDING }.toMutableList()
        val log = File(rootfs, LOG.removePrefix("/"))
        log.delete()
        var error: String? = null

        val throttle = ProgressThrottle(150)
        fun report(index: Int, fraction: Float, detail: String, force: Boolean = false) {
            if (!throttle.ready(SystemClock.uptimeMillis(), force)) return
            val progress = (index + fraction.coerceIn(0f, 1f)) / steps.size
            publish(State(statuses.toList(), running = true, progress = progress, detail = detail), app)
        }

        for ((index, step) in steps.withIndex()) {
            if (error != null) break
            if (cancelled.get()) {
                error = app.getString(R.string.windows_cancelled)
                break
            }
            statuses[index] = step to Status.RUNNING
            report(index, 0f, "", force = true)
            val result = try {
                runStep(app, rootfs, distro, step, log) { fraction, detail -> report(index, fraction, detail) }
                Status.DONE
            } catch (e: Exception) {
                Log.e(TAG, "step $step failed", e)
                error = if (cancelled.get()) app.getString(R.string.windows_cancelled) else e.message ?: e.javaClass.simpleName
                Status.FAILED
            }
            statuses[index] = step to result
        }
        if (error == null) {
            try {
                WindowsPackage.markReady(rootfs)
            } catch (e: IOException) {
                Log.e(TAG, "could not mark the package as set up", e)
                error = e.message ?: e.javaClass.simpleName
            }
        }
        finish(State(statuses.toList(), error = error), app)
    }

    private fun runStep(app: Context, rootfs: File, distro: Distro, step: Step, log: File, report: (Float, String) -> Unit) {
        when (step) {
            Step.DOWNLOAD -> HttpDownload(WindowsPackage.URL, packageFile(app), WindowsPackage.SHA256, WindowsPackage.DOWNLOAD_BYTES) { cancelled.get() }
                .run { done, total -> report(done.toFloat() / total, sizes(app, done, total)) }
            Step.UNPACK -> unpack(app, rootfs, report)
            Step.LIBRARIES -> installLibraries(app, distro, log, report)
            Step.PREFIX -> setUpPrefix(app, rootfs, log, report)
            Step.COMMANDS -> linkCommands(rootfs)
            Step.FONTS, Step.DOTNET, Step.VCRUNTIME -> installComponent(app, rootfs, WindowsComponents.of(step)!!, log, report)
            Step.MENU -> WindowsMenu.sync(app)
        }
    }

    private fun packageFile(app: Context) = File(app.cacheDir, "handtop-windows-${WindowsPackage.VERSION}.tar.xz")

    private fun sizes(app: Context, done: Long, total: Long) =
        Formatter.formatShortFileSize(app, done) + " / " + Formatter.formatShortFileSize(app, total)

    private fun unpack(app: Context, rootfs: File, report: (Float, String) -> Unit) {
        val file = packageFile(app)
        val dir = File(rootfs, WindowsPackage.DIR)
        if (dir.exists()) FileTrees.delete(dir)
        val total = file.length().coerceAtLeast(1)
        val counted = CountingInputStream(BufferedInputStream(FileInputStream(file), 256 * 1024))
        var last = 0L
        counted.use { input ->
            TarExtractor(rootfs) { _ ->
                val now = SystemClock.uptimeMillis()
                if (now - last >= 150) {
                    last = now
                    report(counted.count.toFloat() / total, "")
                }
            }.extract(XZInputStream(input))
        }
        if (WindowsPackage.packageVersion(rootfs) == null) throw IOException("The package has no VERSION file")
        file.delete()
    }

    /** The distribution's libraries; the package lists are refreshed only if installing fails. */
    private fun installLibraries(app: Context, distro: Distro, log: File, report: (Float, String) -> Unit) {
        val command = DistroCommands.install(distro, libraries(distro))
        var code = DistroCommands.run(app, log, command) { fraction, line -> report(fraction, line) }
        if (code != 0) {
            DistroCommands.refresh(distro)?.let { refresh -> DistroCommands.run(app, log, refresh) { _, line -> report(0f, line) } }
            code = DistroCommands.run(app, log, command) { fraction, line -> report(fraction, line) }
        }
        if (code != 0) throw IOException(app.getString(R.string.setup_error_code, code))
    }

    private fun setUpPrefix(app: Context, rootfs: File, log: File, report: (Float, String) -> Unit) {
        LinuxEnv.startServices(app)
        val started = SystemClock.uptimeMillis()
        fun guess(line: String) = report(((SystemClock.uptimeMillis() - started).toFloat() / PREFIX_MS).coerceAtMost(0.95f), line)
        val boot = if (File(rootfs, "${WindowsPrefix.DIR}/system.reg").isFile) "-u" else "-i"
        File(rootfs, REG).writeText(WindowsPrefix.registry())
        val code = DistroCommands.run(app, log, wineCommand("$BIN/wine wineboot $boot && $BIN/wine regedit /S /$REG")) { _, line -> guess(line) }
        if (code != 0) throw IOException(app.getString(R.string.windows_error_code, code))
        WindowsPrefix.registryImported(rootfs)
        WindowsPrefix.applyPhone(rootfs, phoneFoldersIfAllowed(app))
        File(rootfs, REG).delete()
    }

    /**
     * Imports HandTop's registry settings into the prefix again when an update of HandTop changed
     * them ([WindowsPrefix.registryOutdated]); the setup imports them with wineboot. A Wine already
     * running (a program) takes the import itself, so waiting for Wine to end is bounded: only a
     * wineserver started by regedit here must save before this command's proot ends it.
     * Runs Linux commands: off the main thread. A failed import is tried again at the next sync.
     */
    fun refreshRegistry(app: Context, rootfs: File, log: File) {
        if (!WindowsPrefix.registryOutdated(rootfs)) return
        LinuxEnv.startServices(app)
        val reg = File(rootfs, REFRESH_REG)
        reg.writeText(WindowsPrefix.registry())
        val code = DistroCommands.run(
            app, log,
            "timeout 120 $BIN/wine regedit /S /$REFRESH_REG; r=\$?; timeout 30 $BIN/wineserver -w; exit \$r",
        ) { _, _ -> }
        reg.delete()
        if (code == 0) WindowsPrefix.registryImported(rootfs)
    }

    /** How long one Wine step (wineboot, an installer) may take before it is ended. */
    const val WINE_STEP_LIMIT_S = 1200

    /**
     * [command] (Wine commands), then waiting until Wine has ended, in the same shell. Each
     * command runs in its own proot, which kills whatever is left when it ends: wineserver
     * killed that way loses the registry it has not written yet (imports, installers' keys).
     * After [WINE_STEP_LIMIT_S] seconds every Wine process is ended (an installer that never
     * finishes), and the command fails instead of holding the setup forever.
     */
    fun wineCommand(command: String): String =
        "( sleep $WINE_STEP_LIMIT_S; $BIN/wineserver -k ) & w=\$!; " +
            "( $command ); r=\$?; kill \$w 2>/dev/null; timeout 300 $BIN/wineserver -w; exit \$r"

    /**
     * Downloads [component]'s files into the distribution's /tmp (Linux commands read them
     * there), installs it and removes the files.
     */
    private fun installComponent(app: Context, rootfs: File, component: WindowsComponents.Component, log: File, report: (Float, String) -> Unit) {
        val dir = File(rootfs, COMPONENTS.removePrefix("/"))
        dir.mkdirs()
        try {
            val total = WindowsComponents.bytes(component).coerceAtLeast(1)
            var before = 0L
            for (download in WindowsComponents.downloads(component)) {
                HttpDownload(download.url, File(dir, download.name), download.sha256, download.bytes) { cancelled.get() }.run { done, _ ->
                    // Downloading is most of the time, installing the rest.
                    report(0.8f * (before + done) / total, sizes(app, before + done, total))
                }
                before += download.bytes
            }
            LinuxEnv.startServices(app)
            val code = DistroCommands.run(app, log, wineCommand(WindowsComponents.installCommand(component, COMPONENTS))) { _, line -> report(0.9f, line) }
            if (code != 0) throw IOException(app.getString(R.string.windows_error_code, code))
        } finally {
            FileTrees.delete(dir)
        }
    }

    /** The phone's standard folders that exist, or null while HandTop may not read the phone. */
    fun phoneFoldersIfAllowed(context: Context): Set<String>? =
        if (LinuxEnv.hasStorageAccess(context)) phoneFolders() else null

    /** Which of the phone's standard folders exist (by name, nothing else is read). */
    private fun phoneFolders(): Set<String> {
        val root = Environment.getExternalStorageDirectory()
        return setOf("Documents", "Download", "Music", "Pictures", "Movies").filter { File(root, it).isDirectory }.toSet()
    }

    /** `wine`, `wineserver` and `handtop-windows` on the PATH (/usr/local/bin comes first). */
    private fun linkCommands(rootfs: File) {
        val dir = File(rootfs, "usr/local/bin")
        dir.mkdirs()
        for (name in COMMAND_NAMES) {
            val link = File(dir, name).toPath()
            if (Files.exists(link, LinkOption.NOFOLLOW_LINKS)) Files.delete(link)
            Files.createSymbolicLink(link, Paths.get("$BIN/$name"))
        }
    }

    private fun remove(app: Context, keepPrograms: Boolean) {
        val rootfs = LinuxEnv.rootfs(app)
        val log = File(rootfs, LOG.removePrefix("/"))
        if (WindowsPackage.packageVersion(rootfs) != null) DistroCommands.run(app, log, "$BIN/handtop-windows stop") { _, _ -> }
        val bin = File(rootfs, "usr/local/bin")
        for (name in COMMAND_NAMES) {
            val link = File(bin, name).toPath()
            if (Files.isSymbolicLink(link) && Files.readSymbolicLink(link).toString().startsWith(BIN)) Files.delete(link)
        }
        File(rootfs, WindowsPackage.DIR).takeIf { it.exists() }?.let { FileTrees.delete(it) }
        File(rootfs, "root/.local/share/applications").listFiles { f -> f.name.startsWith("handtop-windows-") && f.name.endsWith(".desktop") }
            ?.forEach { it.delete() }
        File(rootfs, "root/.cache/handtop-windows").takeIf { it.exists() }?.let { FileTrees.delete(it) }
        if (!keepPrograms) File(rootfs, WindowsPrefix.DIR).takeIf { it.exists() }?.let { FileTrees.delete(it) }
    }

    private fun finish(final: State, app: Context) {
        main.post {
            busy.set(false)
            state = final
            listeners.forEach { it(final) }
            SessionService.update(app)
        }
    }

    private fun publish(newState: State, app: Context) {
        main.post {
            val changed = newState.running != state.running || newState.position != state.position
            state = newState
            listeners.forEach { it(newState) }
            if (changed) SessionService.update(app)
        }
    }

    private class CountingInputStream(input: InputStream) : FilterInputStream(input) {
        @Volatile
        var count = 0L
            private set

        override fun read(): Int = super.read().also { if (it >= 0) count++ }

        override fun read(b: ByteArray, off: Int, len: Int): Int =
            super.read(b, off, len).also { if (it > 0) count += it }

        override fun skip(n: Long): Long = super.skip(n).also { count += it }
    }

    private const val TAG = "WindowsSetup"
    private const val KEY_AFTER_LINUX = "install_after_linux"
}
