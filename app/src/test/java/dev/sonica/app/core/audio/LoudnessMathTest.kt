package dev.sonica.app.core.audio

import dev.sonica.app.core.data.LoudnessMode
import dev.sonica.app.core.plex.model.TrackAudioProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoudnessMathTest {

    @Test
    fun computeLinearGain_returnsUnityWhenOff() {
        val profile = TrackAudioProfile(gainDb = -6.0f, peak = 0.98f)
        assertEquals(1.0f, LoudnessMath.computeLinearGain(profile, LoudnessMode.OFF), 0.0001f)
    }

    @Test
    fun computeLinearGain_attenuatesHotMasterInTrackMode() {
        val profile = TrackAudioProfile(gainDb = -6.0206f, peak = 0.99f)
        val linear = LoudnessMath.computeLinearGain(profile, LoudnessMode.TRACK)
        assertEquals(0.5f, linear, 0.01f)
    }

    @Test
    fun computeLinearGain_preventsClippingWhenBoostingQuietTrack() {
        val profile = TrackAudioProfile(gainDb = 10.0f, peak = 0.80f)
        val linear = LoudnessMath.computeLinearGain(profile, LoudnessMode.TRACK)
        assertTrue("Expected peak-limited gain <= 0.99 / 0.80", linear * 0.80f <= 0.991f)
    }
}
