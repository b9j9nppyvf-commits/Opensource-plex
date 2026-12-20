package dev.sonica.app.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class BiquadFilterTest {

    @Test
    fun flatZeroDb_preservesSignal() {
        val filter = BiquadFilter()
        filter.configurePeaking(sampleRate = 48_000, frequencyHz = 1000.0, gainDb = 0.0)
        for (i in 0 until 200) {
            val x = sin(2.0 * PI * 1000.0 * i / 48_000.0)
            val y = filter.process(x)
            assertEquals(x, y, 1e-6)
        }
    }

    @Test
    fun positiveGain_boostsTargetFrequency() {
        val filter = BiquadFilter()
        filter.configurePeaking(sampleRate = 48_000, frequencyHz = 1000.0, gainDb = 6.0)
        var maxOut = 0.0
        for (i in 0 until 1000) {
            val x = 0.25 * sin(2.0 * PI * 1000.0 * i / 48_000.0)
            val y = filter.process(x)
            if (i > 400) maxOut = maxOf(maxOut, abs(y))
        }
        assertTrue("Expected +6dB boost (~0.5), got $maxOut", maxOut > 0.45)
    }
}
