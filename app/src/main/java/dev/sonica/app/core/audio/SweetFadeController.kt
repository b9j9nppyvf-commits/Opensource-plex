package dev.sonica.app.core.audio

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import dev.sonica.app.core.plex.RampParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Coordinates Plexamp-style Sweet Fades between the primary [ExoPlayer] and an auxiliary
 * fade-in [ExoPlayer] using Plex `startRamp` and `endRamp` telemetry.
 *
 * Consecutive tracks on the same album are left untouched so Media3 plays them 100% gaplessly.
 */
@OptIn(UnstableApi::class)
class SweetFadeController(
    context: Context,
    private val primaryPlayer: ExoPlayer,
    mediaSourceFactory: MediaSource.Factory,
    private val scope: CoroutineScope
) {
    private val fadeInPlayer: ExoPlayer = ExoPlayer.Builder(context)
        .setMediaSourceFactory(mediaSourceFactory)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.CONTENT_TYPE_MUSIC)
                .build(),
            /* handleAudioFocus = */ false
        )
        .build()

    @Volatile
    var enabled: Boolean = true

    private var monitorJob: Job? = null
    private var activeFadeJob: Job? = null
    private var preparedNextMediaId: String? = null

    fun startMonitoring() {
        if (monitorJob?.isActive == true) return
        monitorJob = scope.launch {
            while (isActive) {
                delay(250L)
                if (!enabled || !primaryPlayer.isPlaying || activeFadeJob?.isActive == true) {
                    continue
                }
                checkAndTriggerSweetFade()
            }
        }
    }

    fun cancelActiveFade() {
        activeFadeJob?.cancel()
        activeFadeJob = null
        fadeInPlayer.stop()
        fadeInPlayer.clearMediaItems()
        preparedNextMediaId = null
        primaryPlayer.volume = 1.0f
    }

    fun release() {
        monitorJob?.cancel()
        cancelActiveFade()
        fadeInPlayer.release()
    }

    private fun checkAndTriggerSweetFade() {
        val currentIdx = primaryPlayer.currentMediaItemIndex
        val nextIdx = primaryPlayer.nextMediaItemIndex
        if (nextIdx == C.INDEX_UNSET || nextIdx == currentIdx) return

        val durationMs = primaryPlayer.duration
        if (durationMs <= 0L || durationMs == C.TIME_UNSET) return

        val positionMs = primaryPlayer.currentPosition
        val remainingMs = durationMs - positionMs
        if (remainingMs <= 0L || remainingMs > 12_000L) return

        val currentItem = primaryPlayer.getMediaItemAt(currentIdx)
        val nextItem = primaryPlayer.getMediaItemAt(nextIdx)
        val currentTrack = MediaItemMapper.fromMediaItem(currentItem)
        val nextTrack = MediaItemMapper.fromMediaItem(nextItem)

        val isConsecutiveSameAlbum =
            !currentTrack.albumRatingKey.isNullOrBlank() &&
                currentTrack.albumRatingKey == nextTrack.albumRatingKey &&
                currentTrack.discNumber == nextTrack.discNumber &&
                currentTrack.trackNumber + 1 == nextTrack.trackNumber

        val plan = RampParser.computeSweetFade(
            endRamp = currentTrack.audioProfile.endRamp,
            startRamp = nextTrack.audioProfile.startRamp,
            isConsecutiveSameAlbum = isConsecutiveSameAlbum
        )
        if (!plan.shouldCrossfade) return

        // Pre-buffer incoming track 4 seconds before fade begins
        if (remainingMs <= plan.triggerBeforeEndMs + 4_000L && preparedNextMediaId != nextItem.mediaId) {
            prepareSecondaryPlayer(nextItem, plan.nextTrackStartOffsetMs)
        }

        if (remainingMs <= plan.triggerBeforeEndMs && preparedNextMediaId == nextItem.mediaId) {
            launchCrossfade(nextIdx, plan)
        }
    }

    private fun prepareSecondaryPlayer(nextItem: MediaItem, startOffsetMs: Long) {
        preparedNextMediaId = nextItem.mediaId
        fadeInPlayer.stop()
        fadeInPlayer.setMediaItem(nextItem, startOffsetMs)
        fadeInPlayer.volume = 0f
        fadeInPlayer.prepare()
    }

    private fun launchCrossfade(nextIndex: Int, plan: RampParser.SweetFadePlan) {
        activeFadeJob = scope.launch {
            try {
                val steps = 40
                val stepMs = (plan.fadeDurationMs / steps).coerceAtLeast(30L)
                fadeInPlayer.volume = 0f
                fadeInPlayer.play()

                for (i in 1..steps) {
                    if (!primaryPlayer.isPlaying) {
                        cancelActiveFade()
                        return@launch
                    }
                    val progress = i.toFloat() / steps.toFloat()
                    // Equal-power crossfade curve
                    val outVol = cos(progress * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
                    val inVol = sin(progress * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
                    primaryPlayer.volume = outVol
                    fadeInPlayer.volume = inVol
                    delay(stepMs)
                }

                // Hand off cleanly to primary player at the exact position of fadeInPlayer
                val handoffPosMs = fadeInPlayer.currentPosition.coerceAtLeast(plan.nextTrackStartOffsetMs)
                fadeInPlayer.pause()
                fadeInPlayer.volume = 0f
                primaryPlayer.seekTo(nextIndex, handoffPosMs)
                primaryPlayer.volume = 1.0f
                preparedNextMediaId = null
            } finally {
                primaryPlayer.volume = 1.0f
                fadeInPlayer.stop()
                preparedNextMediaId = null
            }
        }
    }
}
