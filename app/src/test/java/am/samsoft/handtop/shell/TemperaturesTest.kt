package am.samsoft.handtop.shell

import android.os.PowerManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TemperaturesTest {

    @get:Rule val tmp = TemporaryFolder()

    /** A `thermal_zone<n>` with its `type` and, unless [temp] is null, its `temp`. */
    private fun zone(n: Int, type: String, temp: String?) {
        val dir = File(tmp.root, "thermal_zone$n").apply { mkdirs() }
        File(dir, "type").writeText("$type\n")
        if (temp != null) File(dir, "temp").writeText("$temp\n")
    }

    @Test fun qualcommAndOtherCpuNamesAreCpuZones() {
        for (t in listOf("cpu-1-0-0", "cpuss-2", "CPU_BIG", "mtktscpu", "BIG", "mid", "Little")) assertTrue(t, Temperatures.isCpuZone(t))
        for (t in listOf("gpuss-0", "battery", "xo-therm", "ddr", "skin")) assertFalse(t, Temperatures.isCpuZone(t))
    }

    @Test fun millidegreesBecomeCelsius() {
        assertEquals(37.4, Temperatures.zoneCelsius("37400\n")!!, 1e-9)
        assertNull(Temperatures.zoneCelsius("-273000"))
        assertNull(Temperatures.zoneCelsius("0"))
        assertNull(Temperatures.zoneCelsius("150000"))
        assertNull(Temperatures.zoneCelsius(""))
        assertNull(Temperatures.zoneCelsius("n/a"))
    }

    @Test fun cpuHeatFollowsAndroid() {
        assertEquals(Heat.NORMAL, Temperatures.cpuHeat(PowerManager.THERMAL_STATUS_NONE))
        assertEquals(Heat.NORMAL, Temperatures.cpuHeat(PowerManager.THERMAL_STATUS_LIGHT))
        assertEquals(Heat.WARNING, Temperatures.cpuHeat(PowerManager.THERMAL_STATUS_MODERATE))
        assertEquals(Heat.DANGER, Temperatures.cpuHeat(PowerManager.THERMAL_STATUS_SEVERE))
        assertEquals(Heat.DANGER, Temperatures.cpuHeat(PowerManager.THERMAL_STATUS_SHUTDOWN))
    }

    @Test fun batteryThresholds() {
        assertEquals(Heat.NORMAL, Temperatures.batteryHeat(39.9))
        assertEquals(Heat.WARNING, Temperatures.batteryHeat(40.0))
        assertEquals(Heat.DANGER, Temperatures.batteryHeat(45.0))
    }

    @Test fun missingBatteryTemperatureGivesNull() {
        assertNull(Temperatures.batteryCelsius(Int.MIN_VALUE))
        assertNull(Temperatures.batteryCelsius(1500)) // 150 °C: not a real reading
        assertEquals(24.6, Temperatures.batteryCelsius(246)!!, 1e-9)
    }

    @Test fun freezingBatteryIsShown() {
        assertEquals(-3, Temperatures.degrees(Temperatures.batteryCelsius(-30)!!))
    }

    @Test fun degreesRoundHalfUp() {
        assertEquals(25, Temperatures.degrees(24.5))
        assertEquals(24, Temperatures.degrees(24.4))
        assertEquals(-2, Temperatures.degrees(-2.5))
    }

    @Test fun hiddenTaskbarDoesNotPoll() {
        // A full-screen program or the on-screen keyboard hides the taskbar in a visible window.
        assertFalse(Temperatures.pollCpu(attached = true, windowVisible = true, shown = false, enabled = true, compact = false))
        assertTrue(Temperatures.pollCpu(attached = true, windowVisible = true, shown = true, enabled = true, compact = false))
        assertFalse(Temperatures.pollCpu(attached = false, windowVisible = true, shown = true, enabled = true, compact = false))
        assertFalse(Temperatures.pollCpu(attached = true, windowVisible = false, shown = true, enabled = true, compact = false))
        assertFalse(Temperatures.pollCpu(attached = true, windowVisible = true, shown = true, enabled = false, compact = false))
        assertFalse(Temperatures.pollCpu(attached = true, windowVisible = true, shown = true, enabled = true, compact = true))
    }

    @Test fun hottestCpuZoneWins() {
        zone(0, "aoss-0", "24100"); zone(1, "cpuss-0", "27200"); zone(2, "cpu-2-1-1", "37400"); zone(3, "battery", "60000")
        val z = ThermalZones(tmp.root)
        assertEquals(37, z.hottestCpu(z.cpuTempFiles()))
    }

    @Test fun missingRootGivesNoZones() {
        val z = ThermalZones(File(tmp.root, "nothing-here"))
        assertTrue(z.cpuTempFiles().isEmpty())
        assertNull(z.hottestCpu(emptyList()))
    }

    @Test fun noCpuZoneGivesNull() {
        zone(0, "battery", "30000"); zone(1, "gpuss-0", "50000")
        val z = ThermalZones(tmp.root)
        assertTrue(z.cpuTempFiles().isEmpty())
        assertNull(z.hottestCpu(z.cpuTempFiles()))
    }

    @Test fun brokenZoneIsSkipped() {
        zone(0, "cpu-0-0-0", "-273000"); zone(1, "cpu-0-1-0", "31000"); zone(2, "cpu-0-2-0", null)
        val z = ThermalZones(tmp.root)
        val files = z.cpuTempFiles()
        assertEquals(1, files.size) // only the zone that reads valid now
        File(tmp.root, "thermal_zone1/temp").writeText("garbage")
        assertNull(z.hottestCpu(files)) // later garbage: no value, no throw
    }

    @Test fun unreadableTempIsSkipped() {
        zone(0, "cpu-0-0-0", "33000"); zone(1, "cpu-0-1-0", "35000")
        val z = ThermalZones(tmp.root)
        val files = z.cpuTempFiles()
        File(tmp.root, "thermal_zone1/temp").delete() // a read error after the scan
        assertEquals(33, z.hottestCpu(files))
    }
}
