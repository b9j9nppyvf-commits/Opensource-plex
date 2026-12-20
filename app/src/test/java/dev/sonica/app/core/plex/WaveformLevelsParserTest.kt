package dev.sonica.app.core.plex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveformLevelsParserTest {

    @Test
    fun parse_parsesJsonLevelsAndResamples() {
        val raw = """
            {"MediaContainer":{"Level":[{"v":0.1},{"v":0.5},{"v":1.0},{"v":0.3}]}}
        """.trimIndent()
        val bars = WaveformLevelsParser.parse(raw, targetBars = 16)
        assertEquals(16, bars.size)
        assertTrue(bars.all { it in 0.10f..1.0f })
    }

    @Test
    fun parse_parsesPlainTextDbLoudness() {
        val raw = "-45.0 -30.0 -18.5 -12.0 -8.0 -22.0 -40.0"
        val bars = WaveformLevelsParser.parse(raw, targetBars = 7)
        assertEquals(7, bars.size)
        assertTrue("Loudest bar should exceed quietest bar", bars[4] > bars[0])
    }
}
