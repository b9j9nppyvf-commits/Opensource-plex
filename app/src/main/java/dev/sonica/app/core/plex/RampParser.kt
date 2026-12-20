package dev.sonica.app.core.plex

import dev.sonica.app.core.plex.model.RampPoint

/**
 * Parses Plex's Loudness/Sweet Fades ramp strings such as:
 *   "-51.00 0.00;-27.66 1.60;-12.40 3.20"
 * and computes optimal Sweet Fade transition parameters between two tracks.
 */
object RampParser {

    data class SweetFadePlan(
        val shouldCrossfade: Boolean,
        val triggerBeforeEndMs: Long,
        val fadeDurationMs: Long,
        val nextTrackStartOffsetMs: Long
    )

    fun parse(rawRamp: String?): List<RampPoint> {
        if (rawRamp.isNullOrBlank()) return emptyList()
        return rawRamp.split(';')
            .mapNotNull { entry ->
                val parts = entry.trim().split(Regex("""\s+"""))
                if (parts.size < 2) return@mapNotNull null
                val db = parts[0].toFloatOrNull() ?: return@mapNotNull null
                val seconds = parts[1].toFloatOrNull() ?: return@mapNotNull null
                RampPoint(db = db, seconds = seconds)
            }
            .sortedBy { it.seconds }
    }

    /**
     * Computes a Plexamp-inspired Sweet Fade transition between an outgoing track's [endRamp]
     * and an incoming track's [startRamp].
     *
     * Rules matching Plexamp behavior:
     * - Consecutive tracks on the same album should NOT crossfade (keep true gapless).
     * - Trim leading silence below [silenceThresholdDb] from the incoming track.
     * - Start bringing in the next track when outgoing energy drops below [crossfadeThresholdDb].
     * - Clamp fade duration to [minFadeMs]..[maxFadeMs] for musical transitions.
     */
    fun computeSweetFade(
        endRamp: List<RampPoint>,
        startRamp: List<RampPoint>,
        isConsecutiveSameAlbum: Boolean,
        crossfadeThresholdDb: Float = -14.0f,
        silenceThresholdDb: Float = -36.0f,
        minFadeMs: Long = 1_200L,
        maxFadeMs: Long = 8_000L
    ): SweetFadePlan {
        if (isConsecutiveSameAlbum) {
            return SweetFadePlan(
                shouldCrossfade = false,
                triggerBeforeEndMs = 0L,
                fadeDurationMs = 0L,
                nextTrackStartOffsetMs = 0L
            )
        }

        if (endRamp.isEmpty() && startRamp.isEmpty()) {
            // Sensible default gentle blend if server hasn't computed ramps yet
            return SweetFadePlan(
                shouldCrossfade = true,
                triggerBeforeEndMs = 2_500L,
                fadeDurationMs = 2_500L,
                nextTrackStartOffsetMs = 0L
            )
        }

        // EndRamp timestamps represent seconds remaining (or offset from tail start).
        // Find where the outgoing track falls below crossfadeThresholdDb.
        val outTailSeconds = endRamp
            .firstOrNull { it.db <= crossfadeThresholdDb }
            ?.seconds
            ?: endRamp.lastOrNull()?.seconds
            ?: 2.5f

        // StartRamp: trim initial near-silence below silenceThresholdDb.
        val inSkipSeconds = startRamp
            .firstOrNull { it.db >= silenceThresholdDb }
            ?.seconds
            ?.coerceAtMost(3.0f)
            ?: 0f

        // Find where incoming track reaches full musical energy.
        val inRiseSeconds = startRamp
            .firstOrNull { it.db >= crossfadeThresholdDb }
            ?.seconds
            ?.minus(inSkipSeconds)
            ?.coerceAtLeast(0.5f)
            ?: 1.5f

        val rawOverlapMs = ((outTailSeconds + inRiseSeconds) * 500f).toLong()
        val fadeMs = rawOverlapMs.coerceIn(minFadeMs, maxFadeMs)

        return SweetFadePlan(
            shouldCrossfade = true,
            triggerBeforeEndMs = fadeMs,
            fadeDurationMs = fadeMs,
            nextTrackStartOffsetMs = (inSkipSeconds * 1000f).toLong().coerceAtLeast(0L)
        )
    }
}
