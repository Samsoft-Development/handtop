package org.handtop.desktop.linux

import android.content.Context
import android.os.SystemClock
import java.io.File
import java.io.FileWriter

/**
 * Commands that HandTop runs in the distribution without a terminal, for its setups (Linux,
 * Windows programs): how each distribution installs packages, and running a command while
 * guessing from its output how far it has got.
 */
internal object DistroCommands {

    /** Run once before the first installation of a run: a fresh image has no package lists. */
    fun refresh(distro: Distro): String? = when (distro) {
        // A broken third-party repository must not stop the setup: the distribution's own
        // lists are refreshed all the same.
        Distro.DEBIAN, Distro.UBUNTU -> "apt-get update -q || true"
        Distro.FEDORA, Distro.ALPINE -> null
    }

    /** The command that installs [packages]. */
    fun install(distro: Distro, packages: List<String>): String = when (distro) {
        Distro.DEBIAN, Distro.UBUNTU ->
            "DEBIAN_FRONTEND=noninteractive apt-get install -y -q --no-install-recommends " +
                "-o DPkg::Lock::Timeout=300 " + packages.joinToString(" ")
        Distro.FEDORA -> "dnf install -y --setopt=install_weak_deps=False " + packages.joinToString(" ")
        Distro.ALPINE -> "apk add " + packages.joinToString(" ")
    }

    /**
     * [command] in the distribution, without a terminal. Its output is appended to [log]; each
     * line goes to [onLine] with a guess of how far the command has got (0..1).
     */
    fun run(app: Context, log: File, command: String, onLine: (Float, String) -> Unit): Int {
        val spec = LinuxEnv.commandSpec(app, command)
        val process = ProcessBuilder(listOf(spec.executable) + spec.args.drop(1))
            .directory(File(spec.cwd))
            .redirectErrorStream(true)
            .apply { environment().apply { clear(); putAll(spec.env) } }
            .start()
        process.outputStream.close()
        val progress = OutputProgress()
        var lastReport = 0L
        FileWriter(log, true).buffered().use { out ->
            out.write("\n# $command\n")
            val line = StringBuilder()
            fun endLine() {
                val text = line.toString().trim()
                line.setLength(0)
                if (text.isEmpty()) return
                progress.line(text)
                val shown = displayLine(text) ?: return
                // At most a few updates a second: the main thread has windows to draw.
                val now = SystemClock.uptimeMillis()
                if (now - lastReport >= 150) {
                    lastReport = now
                    onLine(progress.fraction, shown)
                }
            }
            process.inputStream.bufferedReader().use { reader ->
                while (true) {
                    val c = reader.read()
                    if (c < 0) break
                    out.write(c)
                    if (c == '\n'.code || c == '\r'.code) endLine() else line.append(c.toChar())
                }
                endLine()
            }
        }
        return process.waitFor()
    }

    /** Terminal colour and cursor codes (CSI sequences). */
    private val ANSI = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]")

    /**
     * [line] of a command's output as the progress line shows it: without terminal colours, and
     * nothing for box64's own messages (a missing optional library, say), which read like
     * failures. The log keeps everything.
     */
    fun displayLine(line: String): String? {
        val text = ANSI.replace(line, "").trim()
        if (text.isEmpty() || text.startsWith("[BOX64]")) return null
        return text
    }

    /**
     * Guesses how far a package manager has got from its output: apt says how many packages it
     * installs, then fetches, unpacks and sets up each; dnf and apk number their lines ("[3/32]",
     * "(3/17)"), dnf once for the downloads and once for the installation.
     */
    private class OutputProgress {
        var fraction = 0f
            private set
        private var aptTotal = 0
        private var aptEvents = 0
        private var downloads = false

        fun line(text: String) {
            APT_TOTAL.find(text)?.let { aptTotal = it.groupValues[1].toInt() }
            if (aptTotal > 0 && APT_EVENTS.any { text.startsWith(it) }) {
                aptEvents++
                advance(aptEvents / (3f * aptTotal))
            }
            COUNTER.find(text)?.let { match ->
                val total = match.groupValues[2].toFloat()
                if (total <= 0) return@let
                val part = match.groupValues[1].toFloat() / total
                if (INSTALLING.containsMatchIn(text)) {
                    advance(if (downloads) 0.5f + part / 2 else part)
                } else {
                    downloads = true
                    advance(part / 2)
                }
            }
        }

        private fun advance(value: Float) {
            fraction = maxOf(fraction, value.coerceAtMost(1f))
        }

        companion object {
            val APT_TOTAL = Regex("(\\d+) newly installed")
            val APT_EVENTS = listOf("Get:", "Unpacking ", "Setting up ")
            val COUNTER = Regex("[\\[(]\\s*(\\d+)/(\\d+)\\s*[\\])]")
            val INSTALLING = Regex("Installing|Upgrading|Reinstalling")
        }
    }
}
