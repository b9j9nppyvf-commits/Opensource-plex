package dev.sonica.app.core.audio

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import dev.sonica.app.core.artwork.AppleMusicMotionClient
import dev.sonica.app.core.data.SessionStore
import dev.sonica.app.core.offline.OfflineDownloadManager
import dev.sonica.app.core.plex.PlexTranscoder
import dev.sonica.app.core.plex.model.MusicTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

data class PlaybackUiState(
    val currentTrack: MusicTrack? = null,
    val queue: List<MusicTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val activeStreamBadge: String? = null
)

class PlaybackController(
    context: Context,
    private val httpClient: OkHttpClient,
    private val sessionStore: SessionStore,
    private val offlineDownloadManager: OfflineDownloadManager,
    private val motionArtClient: AppleMusicMotionClient
) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private var controller: MediaController? = null

    init {
        val token = SessionToken(appContext, ComponentName(appContext, SonicaMediaLibraryService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        future.addListener({
            val mc = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = mc
            attachListener(mc)
            syncState(mc)
            startPositionTicker()
        }, MoreExecutors.directExecutor())
    }

    private fun attachListener(mc: MediaController) {
        mc.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                syncState(mc)
            }
        })
    }

    private fun startPositionTicker() {
        scope.launch {
            while (isActive) {
                delay(200L)
                val mc = controller ?: continue
                if (mc.isPlaying) {
                    _state.update {
                        it.copy(
                            positionMs = mc.currentPosition.coerceAtLeast(0L),
                            durationMs = mc.duration.takeIf { d -> d > 0L } ?: it.durationMs
                        )
                    }
                }
            }
        }
    }

    private fun syncState(mc: MediaController) {
        val count = mc.mediaItemCount
        val queue = buildList(count) {
            for (i in 0 until count) {
                add(MediaItemMapper.fromMediaItem(mc.getMediaItemAt(i)))
            }
        }
        val currentIdx = mc.currentMediaItemIndex.takeIf { it in queue.indices } ?: -1
        val currentTrack = queue.getOrNull(currentIdx)
        val duration = mc.duration.takeIf { it > 0L } ?: currentTrack?.durationMs ?: 0L
        val currentUri = currentIdx.takeIf { it >= 0 }?.let { mc.getMediaItemAt(it).localConfiguration?.uri?.toString() }

        val bitrateParam = currentUri?.let { Regex("""musicBitrate=(\d+)""").find(it)?.groupValues?.getOrNull(1) }
        val badge = when {
            currentUri == null -> null
            currentUri.startsWith("file://") -> "OFFLINE"
            currentUri.contains("/transcode/universal/") && currentUri.contains("audioCodec%3Dopus") ->
                if (bitrateParam != null) "OPUS ${bitrateParam}k HLS" else "OPUS HLS"
            currentUri.contains("/transcode/universal/") ->
                if (bitrateParam != null) "MP3 ${bitrateParam}k HLS" else "MP3 HLS"
            else -> "DIRECT PLAY"
        }

        _state.value = PlaybackUiState(
            currentTrack = currentTrack,
            queue = queue,
            currentIndex = currentIdx,
            isPlaying = mc.isPlaying,
            isBuffering = mc.playbackState == Player.STATE_BUFFERING,
            positionMs = mc.currentPosition.coerceAtLeast(0L),
            durationMs = duration,
            shuffleEnabled = mc.shuffleModeEnabled,
            repeatMode = mc.repeatMode,
            activeStreamBadge = badge
        )
    }

    fun playTracks(tracks: List<MusicTrack>, startIndex: Int = 0) {
        val mc = controller ?: return
        if (tracks.isEmpty()) return
        scope.launch {
            val session = sessionStore.sessionFlow.first()
            val server = session.server
            val prefs = sessionStore.playbackPreferencesFlow.first()
            val quality = if (motionArtClient.isOnWifi()) prefs.wifiQuality else prefs.cellularQuality
            val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)

            val mediaItems = tracks.mapIndexed { idx, track ->
                val localUri = offlineDownloadManager.resolveLocalUri(track.ratingKey)
                val uri = localUri ?: if (server != null) {
                    if (idx == safeIndex) {
                        PlexTranscoder.resolveAndPrepareStreamUrl(httpClient, server, session.clientIdentifier, track, quality)
                    } else {
                        PlexTranscoder.buildStreamUrl(server, session.clientIdentifier, track, quality)
                    }
                } else {
                    track.streamUrl
                }
                MediaItemMapper.toMediaItem(track, uri)
            }
            mc.setMediaItems(mediaItems, safeIndex, 0L)
            mc.prepare()
            mc.play()
        }
    }

    /**
     * Re-resolves the active queue's URLs when the user changes Wi-Fi/Cellular transcode quality
     * and resumes at the exact current playback position.
     */
    fun reloadQualityForCurrentQueue() {
        val mc = controller ?: return
        val currentQueue = _state.value.queue
        val currentIdx = _state.value.currentIndex
        if (currentQueue.isEmpty() || currentIdx !in currentQueue.indices) return

        val resumePosMs = mc.currentPosition.coerceAtLeast(0L)
        val wasPlaying = mc.isPlaying
        scope.launch {
            val session = sessionStore.sessionFlow.first()
            val server = session.server ?: return@launch
            val prefs = sessionStore.playbackPreferencesFlow.first()
            val quality = if (motionArtClient.isOnWifi()) prefs.wifiQuality else prefs.cellularQuality

            val mediaItems = currentQueue.mapIndexed { idx, track ->
                val permanentOffline = if (offlineDownloadManager.isDownloaded(track.ratingKey)) {
                    offlineDownloadManager.resolveLocalUri(track.ratingKey)
                } else {
                    null
                }
                val uri = permanentOffline ?: if (idx == currentIdx) {
                    PlexTranscoder.resolveAndPrepareStreamUrl(httpClient, server, session.clientIdentifier, track, quality)
                } else {
                    PlexTranscoder.buildStreamUrl(server, session.clientIdentifier, track, quality)
                }
                MediaItemMapper.toMediaItem(track, uri)
            }
            mc.setMediaItems(mediaItems, currentIdx, resumePosMs)
            mc.prepare()
            if (wasPlaying) mc.play()
            syncState(mc)
        }
    }

    fun insertAfterCurrent(tracks: List<MusicTrack>) {
        val mc = controller ?: return
        if (tracks.isEmpty()) return
        scope.launch {
            val session = sessionStore.sessionFlow.first()
            val server = session.server
            val prefs = sessionStore.playbackPreferencesFlow.first()
            val quality = if (motionArtClient.isOnWifi()) prefs.wifiQuality else prefs.cellularQuality

            val mediaItems = tracks.map { track ->
                val localUri = offlineDownloadManager.resolveLocalUri(track.ratingKey)
                val uri = localUri ?: if (server != null) {
                    PlexTranscoder.buildStreamUrl(server, session.clientIdentifier, track, quality)
                } else {
                    track.streamUrl
                }
                MediaItemMapper.toMediaItem(track, uri)
            }
            val insertIndex = (mc.currentMediaItemIndex + 1).coerceIn(0, mc.mediaItemCount)
            mc.addMediaItems(insertIndex, mediaItems)
            syncState(mc)
        }
    }

    fun playNext(track: MusicTrack) = insertAfterCurrent(listOf(track))

    fun jumpToQueueIndex(index: Int) {
        val mc = controller ?: return
        if (index in 0 until mc.mediaItemCount) {
            mc.seekTo(index, 0L)
            mc.play()
        }
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        if (mc.isPlaying) mc.pause() else mc.play()
    }

    fun skipNext() {
        controller?.seekToNextMediaItem()
    }

    fun skipPrevious() {
        val mc = controller ?: return
        if (mc.currentPosition > 3_000L) {
            mc.seekTo(0L)
        } else {
            mc.seekToPreviousMediaItem()
        }
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun toggleShuffle() {
        val mc = controller ?: return
        mc.shuffleModeEnabled = !mc.shuffleModeEnabled
    }

    fun cycleRepeatMode() {
        val mc = controller ?: return
        mc.repeatMode = when (mc.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun triggerSonicRadioForCurrent() {
        controller?.sendCustomCommand(
            SessionCommand(SonicaMediaLibraryService.CMD_SONIC_RADIO, Bundle.EMPTY),
            Bundle.EMPTY
        )
    }
}
