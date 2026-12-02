package org.handtop.desktop.windows

import java.io.File
import java.io.IOException

/**
 * Optional parts of Windows programs support, each downloaded from its original publisher (with
 * the size shown and the user's consent: checkboxes in the settings page) and pinned by SHA-256:
 *  - [Component.FONTS]: Microsoft's core fonts (Arial, Times New Roman…, with Cyrillic), which
 *    documents from Windows expect; their self-extracting installers from the corefonts project;
 *  - [Component.DOTNET]: Wine Mono, Wine's .NET for .NET programs, the version Wine 11.0 asks for;
 *  - [Component.VCRUNTIME]: Microsoft's Visual C++ runtimes (64- and 32-bit) that most programs
 *    built with Visual Studio need, from Microsoft's versioned download addresses.
 */
object WindowsComponents {

    enum class Component(val step: WindowsSetup.Step) {
        FONTS(WindowsSetup.Step.FONTS),
        DOTNET(WindowsSetup.Step.DOTNET),
        VCRUNTIME(WindowsSetup.Step.VCRUNTIME),
    }

    data class Download(val url: String, val sha256: String, val bytes: Long, val name: String)

    private const val WINE = "/opt/handtop-windows/bin/wine"
    private const val FONTS_DIR = "/root/.wine/drive_c/windows/Fonts"
    private const val MONO = "wine-mono-10.4.1-x86.msi"

    private val COREFONTS = listOf(
        Triple("andale32", "0524fe42951adc3a7eb870e32f0920313c71f170c859b5f770d82b4ee111e970", 198_384L),
        Triple("arial32", "85297a4d146e9c87ac6f74822734bdee5f4b2a722d7eaa584b7f2cbf76f478f6", 554_208L),
        Triple("arialb32", "a425f0ffb6a1a5ede5b979ed6177f4f4f4fdef6ae7c302a7b7720ef332fec0a8", 168_176L),
        Triple("comic32", "9c6df3feefde26d4e41d4a4fe5db2a89f9123a772594d7f59afd062625cd204e", 246_008L),
        Triple("courie32", "bb511d861655dde879ae552eb86b134d6fae67cb58502e6ff73ec5d9151f3384", 646_368L),
        Triple("georgi32", "2c2c7dcda6606ea5cf08918fb7cd3f3359e9e84338dc690013f20cd42e930301", 392_440L),
        Triple("impact32", "6061ef3b7401d9642f5dfdb5f2b376aa14663f6275e60a51207ad4facf2fccfb", 173_288L),
        Triple("times32", "db56595ec6ef5d3de5c24994f001f03b2a13e37cee27bc25c58f6f43e8f807ab", 661_728L),
        Triple("trebuc32", "5a690d9bb8510be1b8b4fe49f1f2319651fe51bbe54775ddddd8ef0bd07fdac9", 357_200L),
        Triple("verdan32", "c1cb61255e363166794e47664e2f21af8e3a26cb6346eb8d2ae2fa85dd5aad96", 351_992L),
        Triple("webdin32", "64595b5abc1080fba8610c5c34fab5863408e806aafe84653ca8575bed17d75a", 185_072L),
    ).map { (name, sha, bytes) -> Download("https://downloads.sourceforge.net/corefonts/$name.exe", sha, bytes, "$name.exe") }

    /** Visual C++ 2015–2026 (14.5x), Microsoft's versioned addresses (the path names the SHA-256). */
    private const val VC = "https://download.visualstudio.microsoft.com/download/pr/78d061c5-9ef3-42ab-98ed-3309d1095dc4"

    fun downloads(c: Component): List<Download> = when (c) {
        Component.FONTS -> COREFONTS
        Component.DOTNET -> listOf(
            Download("https://dl.winehq.org/wine/wine-mono/10.4.1/$MONO", "071f4b2887e1c97a11d791ff3d65be9429eed6dec4c2708888bfd546ba358e23", 85_504_000L, MONO),
        )
        Component.VCRUNTIME -> listOf(
            Download("$VC/9C02C9ED120F671B900E6B9471D890E3B2414117A7E53F4AE2E855466FA2B7C9/VC_redist.x64.exe",
                "9c02c9ed120f671b900e6b9471d890e3b2414117a7e53f4ae2e855466fa2b7c9", 18_863_624L, "VC_redist.x64.exe"),
            Download("$VC/7B0117E6E20E9E349029C000A8A2715A52CF37C15B6BB697B2908E8BC7066CDF/VC_redist.x86.exe",
                "7b0117e6e20e9e349029c000a8a2715a52cf37c15b6bb697b2908e8bc7066cdf", 6_919_464L, "VC_redist.x86.exe"),
        )
    }

    fun bytes(c: Component): Long = downloads(c).sumOf { it.bytes }

    fun of(step: WindowsSetup.Step): Component? = Component.entries.firstOrNull { it.step == step }

    /** The 64-bit VC++ runtimes' key as system.reg writes it (backslashes doubled). */
    private const val VC_KEY = "[Software\\\\Microsoft\\\\VisualStudio\\\\14.0\\\\VC\\\\Runtimes\\\\x64]"

    /**
     * The parts already in the prefix: the fonts and Wine Mono by their files, the VC++ runtimes
     * by the «Installed» flag their installer registers.
     */
    fun installed(rootfs: File): Set<Component> {
        val found = HashSet<Component>()
        if (File(rootfs, FONTS_DIR.removePrefix("/") + "/arial.ttf").isFile) found += Component.FONTS
        if (File(rootfs, "root/.wine/drive_c/windows/mono").isDirectory) found += Component.DOTNET
        if (vcRuntimeRegistered(File(rootfs, "root/.wine/system.reg"))) found += Component.VCRUNTIME
        return found
    }

    private fun vcRuntimeRegistered(systemReg: File): Boolean = try {
        systemReg.isFile && systemReg.useLines { lines ->
            var inKey = false
            var installed = false
            for (line in lines) {
                if (line.startsWith("[")) {
                    if (inKey) break
                    inKey = line.startsWith(VC_KEY)
                } else if (inKey && line.trim() == "\"Installed\"=dword:00000001") {
                    installed = true
                    break
                }
            }
            installed
        }
    } catch (_: IOException) {
        false
    }

    /** The shell command that installs [c] from its files in [dir] (a path inside Linux). */
    fun installCommand(c: Component, dir: String): String = when (c) {
        Component.FONTS -> "mkdir -p $FONTS_DIR && for f in " +
            downloads(c).joinToString(" ") { "$dir/${it.name}" } +
            "; do cabextract -q -L -F '*.ttf' -d $FONTS_DIR \"\$f\" || exit 1; done"
        Component.DOTNET -> "$WINE msiexec /i $dir/$MONO /qn"
        Component.VCRUNTIME -> downloads(c).joinToString(" && ") { burnInstall("$dir/${it.name}") }
    }

    /** Seconds a Burn installer whose log has its exit code gets to end by itself. */
    private const val BURN_GRACE_S = 20

    /**
     * Installs with the WiX Burn installer [exe] (a path inside Linux), quietly. Exit code 3010
     * means installed (Windows would want a restart). Under box64 such an installer can hang on
     * exit after its work is done (seen 2026-12-02, once in three runs): it logs where HandTop
     * reads it, and once the log has the exit code an installer still running after
     * [BURN_GRACE_S] seconds is ended. The exit code in the log decides, else the exit status.
     */
    private fun burnInstall(exe: String): String {
        val name = exe.substringAfterLast('/')
        val log = "$exe.log"
        val windowsLog = "Z:" + log.replace('/', '\\') // Z: is the Linux root
        val finished = "grep -q 'i007: Exit code:' $log 2>/dev/null"
        val succeeded = "grep -qE 'i007: Exit code: 0x(0|bc2),' $log 2>/dev/null"
        return "{ rm -f $log; $WINE $exe /install /quiet /norestart /log '$windowsLog' & p=\$!; w=0; " +
            "while kill -0 \$p 2>/dev/null; do " +
            "if $finished; then w=\$((w+2)); if [ \$w -ge $BURN_GRACE_S ]; then " +
            "$WINE taskkill /f /im $name; sleep 2; kill \$p 2>/dev/null; break; fi; fi; " +
            "sleep 2; done; wait \$p; r=\$?; $succeeded || [ \$r -eq 0 ] || [ \$r -eq 3010 ]; }"
    }
}
