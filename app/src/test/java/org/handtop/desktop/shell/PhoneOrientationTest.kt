package org.handtop.desktop.shell

import android.content.pm.ActivityInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneOrientationTest {

    @Test
    fun unknownChoiceIsLandscape() {
        assertEquals(OrientationChoice.LANDSCAPE, OrientationChoice.fromKey(null))
        assertEquals(OrientationChoice.LANDSCAPE, OrientationChoice.fromKey("sideways"))
        assertEquals(OrientationChoice.AUTO, OrientationChoice.fromKey("auto"))
    }

    @Test
    fun phoneIsUnder600dpBySystemDensity() {
        assertTrue(PhoneOrientation.isPhoneScreen(false, 1440, 600)) // S24 Ultra: 384 dp
        assertFalse(PhoneOrientation.isPhoneScreen(false, 1600, 320)) // tablet: 800 dp
        assertFalse(PhoneOrientation.isPhoneScreen(true, 1440, 600)) // DeX / monitor
    }

    @Test
    fun requestedOrientationOnThePhone() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, PhoneOrientation.requested(OrientationChoice.LANDSCAPE, true, false))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT, PhoneOrientation.requested(OrientationChoice.PORTRAIT, true, true))
    }

    @Test
    fun automaticFollowsTheLock() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_USER, PhoneOrientation.requested(OrientationChoice.AUTO, true, rotationLocked = false))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_LOCKED, PhoneOrientation.requested(OrientationChoice.AUTO, true, rotationLocked = true))
    }

    @Test
    fun elsewhereTheSystemDecides() =
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, PhoneOrientation.requested(OrientationChoice.PORTRAIT, false, false))

    @Test
    fun portraitDesktopOnlyOnAPhoneStanding() {
        assertTrue(PhoneOrientation.portraitDesktop(true, 1440, 3120))
        assertFalse(PhoneOrientation.portraitDesktop(true, 3120, 1440))
        assertFalse(PhoneOrientation.portraitDesktop(false, 1080, 1920))
    }
}
