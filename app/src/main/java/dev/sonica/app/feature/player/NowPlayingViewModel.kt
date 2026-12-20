package dev.sonica.app.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.sonica.app.AppContainer
import dev.sonica.app.core.artwork.DynamicArtworkColors
import dev.sonica.app.core.artwork.MotionArtworkUrls
import dev.sonica.app.core.artwork.PaletteExtractor
import dev.sonica.app.core.audio.PlaybackUiState
import dev.sonica.app.core.data.PlaybackPreferences
import dev.sonica.app.core.plex.model.LyricsDocument
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NowPlayingExtrasState(
    val motionArt: MotionArtworkUrls = MotionArtworkUrls(null, null),
    val colors: DynamicArtworkColors = DynamicArtworkColors(),
    val lyrics: LyricsDocument? = null,
    val isLoadingLyrics: Boolean = false,
    val showLyrics: Boolean = false,
    val showQueue: Boolean = false
)

class NowPlayingViewModel(private val container: AppContainer) : ViewModel() {

    val playbackState: StateFlow<PlaybackUiState> = container.playbackController.state

    val preferences: StateFlow<PlaybackPreferences> = container.sessionStore.playbackPreferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaybackPreferences())

    private val _extras = MutableStateFlow(NowPlayingExtrasState())
    val extras: StateFlow<NowPlayingExtrasState> = _extras.asStateFlow()

    init {
        viewModelScope.launch {
            playbackState
                .map { it.currentTrack }
                .distinctUntilChanged { a, b -> a?.ratingKey == b?.ratingKey }
                .collect { track ->
                    if (track == null) {
                        _extras.value = NowPlayingExtrasState()
                        return@collect
                    }

                    // 1. Dynamic artwork palette colors
                    launch {
                        val colors = PaletteExtractor.extractFromUrl(
                            context = container.appContext,
                            imageLoader = container.imageLoader,
                            url = track.thumbUrl
                        )
                        _extras.update { it.copy(colors = colors) }
                    }

                    // 2. Apple Music animated album art
                    launch {
                        val prefs = container.sessionStore.playbackPreferencesFlow.first()
                        val motion = if (prefs.animatedArtEnabled) {
                            container.motionArtClient.resolveMotionArtwork(
                                artist = track.artist,
                                album = track.album,
                                wifiOnly = prefs.animatedArtWifiOnly
                            )
                        } else {
                            MotionArtworkUrls(null, null)
                        }
                        _extras.update { it.copy(motionArt = motion) }
                    }

                    // 3. Plex synced / plain lyrics
                    launch {
                        _extras.update { it.copy(isLoadingLyrics = true, lyrics = null) }
                        val session = container.sessionStore.sessionFlow.first()
                        val server = session.server
                        val docs = if (server != null) {
                            container.plexMediaClient.fetchTrackLyrics(server, session.clientIdentifier, track)
                        } else {
                            null
                        }
                        _extras.update { it.copy(lyrics = docs, isLoadingLyrics = false) }
                    }
                }
        }
    }

    fun toggleLyrics() = _extras.update { it.copy(showLyrics = !it.showLyrics) }
    fun setShowQueue(show: Boolean) = _extras.update { it.copy(showQueue = show) }

    fun togglePlayPause() = container.playbackController.togglePlayPause()
    fun skipNext() = container.playbackController.skipNext()
    fun skipPrevious() = container.playbackController.skipPrevious()
    fun seekTo(ms: Long) = container.playbackController.seekTo(ms)
    fun toggleShuffle() = container.playbackController.toggleShuffle()
    fun cycleRepeatMode() = container.playbackController.cycleRepeatMode()
    fun jumpToQueueIndex(index: Int) = container.playbackController.jumpToQueueIndex(index)
    fun startSonicRadio() = container.playbackController.triggerSonicRadioForCurrent()
}
