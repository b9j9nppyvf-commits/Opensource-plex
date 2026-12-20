package dev.sonica.app.core.audio

import dev.sonica.app.core.data.LoudnessMode
import dev.sonica.app.core.plex.model.TrackAudioProfile
import kotlin.math.pow

/**
 * Pure math helpers for EBU R128 / ReplayGain loudness leveling with true-peak limiting.
 */
object LoudnessMath {

    private const val MAX_SAFE_PEAK = 0.99f
    private const val MIN_LINEAR_GAIN = 0.05f
    private const val MAX_LINEAR_GAIN = 4.0f // +12 dB cap

    fun dbToLinear(db: Float): Float = 10.0.pow(db / 20.0).toFloat()

    /**
     * Computes the safe linear gain multiplier for a track given the selected [LoudnessMode].
     * Applies true-peak protection so boosted quiet tracks never clip.
     */
    fun computeLinearGain(
        profile: TrackAudioProfile,
        mode: LoudnessMode,
        preampDb: Float = 0f
    ): Float {
        if (mode == LoudnessMode.OFF) return 1.0f

        val gainDb = when (mode) {
            LoudnessMode.TRACK -> profile.gainDb ?: profile.albumGainDb
            LoudnessMode.ALBUM -> profile.albumGainDb ?: profile.gainDb
            LoudnessMode.OFF -> null
        } ?: return 1.0f

        val peak = when (mode) {
            LoudnessMode.TRACK -> profile.peak ?: profile.albumPeak
            LoudnessMode.ALBUM -> profile.albumPeak ?: profile.peak
            LoudnessMode.OFF -> null
        }

        var linear = dbToLinear(gainDb + preampDb)
        if (peak != null && peak > 0f && linear * peak > MAX_SAFE_PEAK) {
            linear = MAX_SAFE_PEAK / peak
        }
        return linear.coerceIn(MIN_LINEAR_GAIN, MAX_LINEAR_GAIN)
    }
}
