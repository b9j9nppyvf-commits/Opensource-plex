package dev.sonica.app.core.plex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RampParserTest {

    @Test
    fun parse_readsSemicolonSeparatedDbAndSeconds() {
        val points = RampParser.parse("-51.00 0.00;-27.66 1.60;-12.40 3.20")
        assertEquals(3, points.size)
        assertEquals(-51.0f, points[0].db, 0.01f)
        assertEquals(0.0f, points[0].seconds, 0.01f)
        assertEquals(-12.40f, points[2].db, 0.01f)
        assertEquals(3.20f, points[2].seconds, 0.01f)
    }

    @Test
    fun computeSweetFade_disablesCrossfadeForConsecutiveSameAlbumTracks() {
        val endRamp = RampParser.parse("-10.0 0.0;-20.0 3.0;-45.0 6.0")
        val startRamp = RampParser.parse("-48.0 0.0;-10.0 1.2")

        val plan = RampParser.computeSweetFade(
            endRamp = endRamp,
            startRamp = startRamp,
            isConsecutiveSameAlbum = true
        )

        assertFalse(plan.shouldCrossfade)
        assertEquals(0L, plan.fadeDurationMs)
    }

    @Test
    fun computeSweetFade_computesOverlapAndTrimsLeadingSilence() {
        val endRamp = RampParser.parse("-8.0 0.0;-16.0 4.0;-45.0 7.0")
        val startRamp = RampParser.parse("-55.0 0.0;-40.0 0.5;-30.0 1.1;-10.0 2.5")

        val plan = RampParser.computeSweetFade(
            endRamp = endRamp,
            startRamp = startRamp,
            isConsecutiveSameAlbum = false
        )

        assertTrue(plan.shouldCrossfade)
        assertTrue(plan.fadeDurationMs in 1_200L..8_000L)
        assertEquals(1_100L, plan.nextTrackStartOffsetMs)
    }
}
