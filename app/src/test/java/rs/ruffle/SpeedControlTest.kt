package rs.ruffle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeedControlTest {
    @Test
    fun sliderProgressMapsToExpectedSpeeds() {
        assertEquals(0.0, SpeedControl.progressToSpeed(0), 1e-9)
        assertEquals(0.1, SpeedControl.progressToSpeed(1), 1e-9)
        assertEquals(0.5, SpeedControl.progressToSpeed(5), 1e-9)
        assertEquals(1.0, SpeedControl.progressToSpeed(10), 1e-9)
        assertEquals(2.0, SpeedControl.progressToSpeed(11), 1e-9)
        assertEquals(10.0, SpeedControl.progressToSpeed(19), 1e-9)
        assertEquals(10.0, SpeedControl.progressToSpeed(99), 1e-9)
    }

    @Test
    fun speedsMapToExpectedSliderProgress() {
        assertEquals(0, SpeedControl.speedToProgress(0.0))
        assertEquals(1, SpeedControl.speedToProgress(0.1))
        assertEquals(10, SpeedControl.speedToProgress(1.0))
        assertEquals(10, SpeedControl.speedToProgress(1.2))
        assertEquals(11, SpeedControl.speedToProgress(1.5))
        assertEquals(11, SpeedControl.speedToProgress(2.0))
        assertEquals(12, SpeedControl.speedToProgress(3.0))
        assertEquals(19, SpeedControl.speedToProgress(10.0))
        assertEquals(19, SpeedControl.speedToProgress(25.0))
    }

    @Test
    fun inputIsClampedAndInvalidValuesAreRejected() {
        assertNull(SpeedControl.parseSpeedInput(""))
        assertNull(SpeedControl.parseSpeedInput("abc"))
        assertNull(SpeedControl.parseSpeedInput("NaN"))
        assertEquals(0.0, SpeedControl.parseSpeedInput("-5")!!, 1e-9)
        assertEquals(100.0, SpeedControl.parseSpeedInput("150")!!, 1e-9)
        assertEquals(3.5, SpeedControl.parseSpeedInput(" 3.5 ")!!, 1e-9)
    }

    @Test
    fun switchOffForcesNormalSpeed() {
        assertEquals(1.0, SpeedControl.effectiveSpeed(false, 25.0), 1e-9)
        assertEquals(25.0, SpeedControl.effectiveSpeed(true, 25.0), 1e-9)
        assertEquals(1.0, SpeedControl.effectiveSpeed(true, Double.NaN), 1e-9)
    }

    @Test
    fun formattingIsCompact() {
        assertEquals("1", SpeedControl.formatSpeed(1.0))
        assertEquals("0.5", SpeedControl.formatSpeed(0.5))
        assertEquals("3.5", SpeedControl.formatSpeed(3.5))
        assertEquals("100", SpeedControl.formatSpeed(150.0))
    }
}
