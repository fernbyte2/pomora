package io.github.fernbyte2.pomora.service

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhaseAlerterVibrationSpecTest {

    @Test
    fun alarmMode_loopsFromOffIndexToAvoidDoublePulse() {
        val spec = PhaseAlerter.buildVibrationSpec(
            onMillis = 1_000L,
            offMillis = 800L,
            amplitude = 180,
            hasAmplitudeControl = true,
            loop = true,
        )

        assertEquals(PhaseAlerter.VIBRATION_REPEAT_INDEX, spec.repeatIndex)
        assertEquals(2, spec.repeatIndex)
        assertArrayEquals(longArrayOf(0L, 1_000L, 800L, 1_000L), spec.timings)
        assertArrayEquals(intArrayOf(0, 180, 0, 180), spec.amplitudes)
    }

    @Test
    fun previewMode_doesNotRepeat() {
        val spec = PhaseAlerter.buildVibrationSpec(
            onMillis = 500L,
            offMillis = 500L,
            amplitude = 200,
            hasAmplitudeControl = true,
            loop = false,
        )

        assertEquals(PhaseAlerter.VIBRATION_NO_REPEAT, spec.repeatIndex)
        assertEquals(-1, spec.repeatIndex)
    }

    @Test
    fun systemDefaultAmplitudeOrUnsupportedHardware_omitsAmplitudeArray() {
        val defaultAmp = PhaseAlerter.buildVibrationSpec(
            onMillis = 1_000L,
            offMillis = 1_000L,
            amplitude = -1,
            hasAmplitudeControl = true,
            loop = true,
        )
        assertNull(defaultAmp.amplitudes)

        val unsupportedHardware = PhaseAlerter.buildVibrationSpec(
            onMillis = 1_000L,
            offMillis = 1_000L,
            amplitude = 200,
            hasAmplitudeControl = false,
            loop = true,
        )
        assertNull(unsupportedHardware.amplitudes)
    }

    @Test
    fun nonPositiveDurationsAndOutOfRangeAmplitude_areClampedSafely() {
        val spec = PhaseAlerter.buildVibrationSpec(
            onMillis = 0L,
            offMillis = -50L,
            amplitude = 999,
            hasAmplitudeControl = true,
            loop = false,
        )

        assertArrayEquals(longArrayOf(0L, 1L, 1L, 1L), spec.timings)
        assertArrayEquals(intArrayOf(0, 255, 0, 255), spec.amplitudes)
    }
}
