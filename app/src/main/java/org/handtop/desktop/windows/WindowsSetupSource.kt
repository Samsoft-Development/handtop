package org.handtop.desktop.windows

import android.content.Context
import org.handtop.desktop.R
import org.handtop.desktop.linux.LinuxInstaller
import org.handtop.desktop.linux.SetupProgressView

/** [WindowsSetup] for [SetupProgressView]. */
object WindowsSetupSource : SetupProgressView.Source {
    override val title = R.string.windows_setup_title
    override val readyTitle = R.string.windows_setup_ready
    override val text = R.string.windows_setup_text
    override val failedText = R.string.windows_setup_failed
    override val log = WindowsSetup.LOG
    private val wrapped = HashMap<() -> Unit, (WindowsSetup.State) -> Unit>()

    override fun snapshot(context: Context) = WindowsSetup.state.let { s ->
        SetupProgressView.Snapshot(
            s.steps.map { WindowsSetup.title(context, it.first) to it.second },
            s.running, s.finished, s.failed, s.progress, s.detail, s.error,
        )
    }

    override fun addListener(listener: () -> Unit) {
        val l: (WindowsSetup.State) -> Unit = { listener() }
        wrapped[listener] = l
        WindowsSetup.addListener(l)
    }

    override fun removeListener(listener: () -> Unit) {
        wrapped.remove(listener)?.let { WindowsSetup.removeListener(it) }
    }

    override fun canRetry() = !LinuxInstaller.isRunning && !WindowsSetup.isRunning
    override fun retry(context: Context) = WindowsSetup.install(context, WindowsSetup.lastOptions)
}
