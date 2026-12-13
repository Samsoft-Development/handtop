package am.samsoft.handtop.shell

import android.os.PowerManager
import java.io.File
import java.io.IOException
import kotlin.math.floor

/** How a temperature on the taskbar is coloured: as usual, getting hot, too hot. */
enum class Heat { NORMAL, WARNING, DANGER }

/**
 * The processor and battery temperatures the taskbar shows. Android has no public way for an
 * ordinary app to read the processor's temperature (HardwarePropertiesManager needs a system
 * permission, `dumpsys thermalservice` is closed to apps), so the processor's value comes from
 * the kernel's thermal zones ([ThermalZones]); its colour comes from Android's own thermal
 * status, which knows when this phone starts to slow itself down. The battery's value is in
 * the battery broadcast every app gets.
 */
object Temperatures {

    private val CORE_CLUSTERS = setOf("big", "mid", "little")

    /**
     * Whether a thermal zone's `type` names the processor: Qualcomm's `cpu-1-0-0` and
     * `cpuss-2`, MediaTek's `mtktscpu`, or a core cluster (`BIG`, `MID`, `LITTLE` on Exynos and
     * Tensor).
     */
    fun isCpuZone(type: String): Boolean {
        val t = type.trim().lowercase()
        return "cpu" in t || t in CORE_CLUSTERS
    }

    /** A zone's `temp` (millidegrees) in °C, or null when it is not a number or not a real reading. */
    fun zoneCelsius(raw: String): Double? {
        val c = raw.trim().toLongOrNull()?.div(1000.0) ?: return null
        return c.takeIf { it > 0.0 && it < 150.0 }
    }

    /** The processor's colour from Android's thermal status (Android 10+). */
    fun cpuHeat(thermalStatus: Int): Heat = when {
        thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE -> Heat.DANGER
        thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE -> Heat.WARNING
        else -> Heat.NORMAL
    }

    /**
     * `BatteryManager.EXTRA_TEMPERATURE` (tenths of a degree) in °C; [Int.MIN_VALUE] stands for
     * a missing extra. Null when missing or not a real reading.
     */
    fun batteryCelsius(tenths: Int): Double? {
        if (tenths == Int.MIN_VALUE) return null
        return (tenths / 10.0).takeIf { it >= -40.0 && it <= 100.0 }
    }

    /** The battery's colour: Android starts to warn at about 45 °C. */
    fun batteryHeat(celsius: Double): Heat = when {
        celsius >= 45.0 -> Heat.DANGER
        celsius >= 40.0 -> Heat.WARNING
        else -> Heat.NORMAL
    }

    /**
     * Whether the processor's temperature is read now: only while the taskbar can be seen — its
     * window on screen, the taskbar itself not hidden (a full-screen program, the on-screen
     * keyboard), not in portrait mode — and the setting is on.
     */
    fun pollCpu(attached: Boolean, windowVisible: Boolean, shown: Boolean, enabled: Boolean, compact: Boolean): Boolean =
        attached && windowVisible && shown && enabled && !compact

    /** Whole degrees for the label, rounded half up. */
    fun degrees(celsius: Double): Int = floor(celsius + 0.5).toInt()
}

/**
 * The kernel's thermal zones under [root]: each `thermal_zone<n>` has a `type` and a `temp` in
 * millidegrees. Ordinary apps may read them on many phones (on the Galaxy S24 Ultra: 81 zones,
 * 23 of them the processor's); where SELinux closes them or none is the processor's, there is no
 * processor temperature and nothing fails.
 */
class ThermalZones(private val root: File = File("/sys/class/thermal")) {

    /** The `temp` files of the processor's zones that give a real reading now. Reads files: off the main thread. */
    fun cpuTempFiles(): List<File> {
        val zones = root.listFiles { f -> f.name.startsWith("thermal_zone") } ?: return emptyList()
        return zones.sortedBy { it.name }.mapNotNull { zone ->
            val type = read(File(zone, "type")) ?: return@mapNotNull null
            if (!Temperatures.isCpuZone(type)) return@mapNotNull null
            val temp = File(zone, "temp")
            temp.takeIf { read(it)?.let(Temperatures::zoneCelsius) != null }
        }
    }

    /** The hottest of [files] in whole degrees, or null when none gives a real reading. Reads files. */
    fun hottestCpu(files: List<File>): Int? =
        files.mapNotNull { f -> read(f)?.let(Temperatures::zoneCelsius) }.maxOrNull()?.let(Temperatures::degrees)

    private fun read(file: File): String? = try {
        file.readText()
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}
