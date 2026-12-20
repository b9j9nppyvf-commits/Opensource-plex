package dev.sonica.app.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class FastFftAndAutoEqTest {

    @Test
    fun fastFft_returnsNormalizedSpectrumBandsForSineWave() {
        val samples = FloatArray(FastFft.SIZE) { i ->
            sin(2.0 * PI * 1000.0 * i / 48_000.0).toFloat()
        }
        val bands = FastFft.computeSpectrumBands(samples, bandCount = 32)
        assertEquals(32, bands.size)
        assertTrue(bands.all { it in 0f..1f })
        assertTrue("Expected non-zero energy in spectrum", bands.maxOrNull()!! > 0.2f)
    }

    @Test
    fun autoEqProfiles_searchFindsHeadphonesCaseInsensitively() {
        val sony = AutoEqProfiles.search("sony")
        assertTrue(sony.size >= 3)
        assertTrue(sony.all { it.bandGainsDb.size == 10 })

        val senn = AutoEqProfiles.search("HD 650")
        assertEquals(1, senn.size)
        assertEquals("Sennheiser HD 650", senn.first().name)
    }
}
