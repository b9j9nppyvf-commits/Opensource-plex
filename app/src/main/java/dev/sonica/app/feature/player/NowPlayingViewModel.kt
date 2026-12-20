package dev.sonica.app.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.sonica.app.AppContainer
import dev.sonica.app.core.artwork.DynamicArtworkColors
import dev.sonica.app.core.artwork.MotionArtworkUrls
import dev.sonica.app.core.artwork.PaletteExtractor
import dev.sonica.app.core.audio.EqPreset
import dev.sonica.app.core.audio.PlaybackUiState
import dev.sonica.app.core.audio.SleepTimerController
import dev.sonica.app.core.audio.SleepTimerOption
import dev.sonica.app.core.audio.SleepTimerState
import dev.sonica.app.core.data.GuestDjMode
import dev.sonica.app.core.data.PlaybackPreferences
import dev.sonica.app.core.plex.model.LyricsDocument
import kotlinx.coroutines.delay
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
    val waveformLevels: List<Float> = emptyList(),
    val lyrics: LyricsDocument? = null,
    val isLoadingLyrics: Boolean = false,
    val userStarRating: Int = 0, // 0..5 stars
    val showLyrics: Boolean = false,
    val showQueue: Boolean = false,
    val showEq: Boolean = false,
    val showGuestDj: Boolean = false,
    val showTimerAndSpeed: Boolean = false,
    val visualizerStyle: VisualizerStyle = VisualizerStyle.OFF,
    val isRadioLoading: Boolean = false,
    val statusBanner: String? = null
)

class NowPlayingViewModel(private val container: AppContainer) : ViewModel() {

    val playbackState: StateFlow<PlaybackUiState> = container.playbackController.state

    val preferences: StateFlow<PlaybackPreferences> = container.sessionStore.playbackPreferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaybackPreferences())

    private val _extras = MutableStateFlow(NowPlayingExtrasState())
    val extras: StateFlow<NowPlayingExtrasState> = _extras.asStateFlow()

    private val sleepTimerController = SleepTimerController(
        scope = viewModelScope,
        onSetVolume = { /* Volume fade handled on pause */ },
        onPause = {
            if (container.playbackController.state.value.isPlaying) {
                container.playbackController.togglePlayPause()
            }
        }
    )
    val sleepTimerState: StateFlow<SleepTimerState> = sleepTimerController.state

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

                    sleepTimerController.onTrackEnded()

                    val initialStars = ((track.userRating ?: 0f) / 2f).toInt().coerceIn(0, 5)
                    _extras.update { it.copy(userStarRating = initialStars, waveformLevels = emptyList()) }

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

                    // 3. Plex audio waveform levels (/library/streams/{id}/levels)
                    launch {
                        val session = container.sessionStore.sessionFlow.first()
                        val server = session.server ?: return@launch
                        val levels = container.plexMediaClient.fetchTrackWaveformLevels(
                            server = server,
                            clientIdentifier = session.clientIdentifier,
                            audioStreamId = track.audioProfile.audioStreamId,
                            bars = 72
                        )
                        _extras.update { it.copy(waveformLevels = levels) }
                    }

                    // 4. Plex synced / plain lyrics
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

    fun toggleLyrics() = _extras.update { it.copy(showLyrics = !it.showLyrics, visualizerStyle = VisualizerStyle.OFF) }
    fun setShowQueue(show: Boolean) = _extras.update { it.copy(showQueue = show) }
    fun setShowEq(show: Boolean) = _extras.update { it.copy(showEq = show) }
    fun setShowGuestDj(show: Boolean) = _extras.update { it.copy(showGuestDj = show) }
    fun setShowTimerAndSpeed(show: Boolean) = _extras.update { it.copy(showTimerAndSpeed = show) }

    fun cycleVisualizerStyle() {
        val all = VisualizerStyle.entries
        _extras.update { state ->
            val next = all[(all.indexOf(state.visualizerStyle) + 1) % all.size]
            state.copy(visualizerStyle = next, showLyrics = false)
        }
    }

    fun setSleepTimer(option: SleepTimerOption) {
        sleepTimerController.setTimer(option)
        showStatusBanner(if (option == SleepTimerOption.OFF) "Sleep timer off" else "Sleep timer: ${option.label}")
    }

    fun setPlaybackSpeed(speed: Float) {
        viewModelScope.launch {
            container.sessionStore.updatePlaybackPreferences { it.copy(playbackSpeed = speed) }
            showStatusBanner("Speed: ${speed}x")
        }
    }

    fun saveQueueAsPlexPlaylist(title: String) {
        val queue = playbackState.value.queue
        if (queue.isEmpty() || title.isBlank()) return
        viewModelScope.launch {
            val session = container.sessionStore.sessionFlow.first()
            val server = session.server ?: return@launch
            val ok = container.plexMediaClient.createPlaylist(
                server = server,
                clientIdentifier = session.clientIdentifier,
                title = title.trim(),
                trackRatingKeys = queue.map { it.ratingKey }
            )
            showStatusBanner(if (ok) "Saved playlist \"$title\" to Plex" else "Failed to save playlist")
        }
    }

    fun rateCurrentTrack(stars: Int) {
        val track = playbackState.value.currentTrack ?: return
        val newStars = if (_extras.value.userStarRating == stars) 0 else stars
        _extras.update { it.copy(userStarRating = newStars) }
        viewModelScope.launch {
            val session = container.sessionStore.sessionFlow.first()
            val server = session.server ?: return@launch
            container.plexMediaClient.rateTrack(
                server = server,
                clientIdentifier = session.clientIdentifier,
                ratingKey = track.ratingKey,
                rating = newStars * 2f
            )
        }
    }

    fun setGuestDjMode(mode: GuestDjMode) {
        viewModelScope.launch {
            container.sessionStore.updatePlaybackPreferences { it.copy(guestDjMode = mode) }
            if (mode == GuestDjMode.OFF) {
                showStatusBanner("Guest DJ turned off")
                return@launch
            }
            val state = playbackState.value
            val current = state.currentTrack ?: return@launch
            val session = container.sessionStore.sessionFlow.first()
            val server = session.server ?: return@launch
            showStatusBanner("${mode.label}: building queue…")

            val nextTrack = state.queue.getOrNull(state.currentIndex + 1)
            val existingKeys = state.queue.map { it.ratingKey }.toSet()
            val picks = container.guestDjEngine.generateInsertions(
                mode = mode,
                server = server,
                clientIdentifier = session.clientIdentifier,
                currentTrack = current,
                nextTrack = nextTrack,
                existingQueueKeys = existingKeys
            )
            if (picks.isNotEmpty()) {
                container.playbackController.insertAfterCurrent(picks)
                showStatusBanner("${mode.label}: +${picks.size} tracks added to Up Next")
            } else {
                showStatusBanner("${mode.label} active (no new tracks found)")
            }
        }
    }

    fun startSonicRadio() {
        val state = playbackState.value
        val current = state.currentTrack ?: return
        if (_extras.value.isRadioLoading) return

        viewModelScope.launch {
            _extras.update { it.copy(isRadioLoading = true) }
            runCatching {
                val session = container.sessionStore.sessionFlow.first()
                val server = session.server ?: throw IllegalStateException("No Plex server connected")
                val existingKeys = state.queue.map { it.ratingKey }.toSet()
                val radioTracks = container.plexMediaClient.getSonicRadioTracks(
                    server = server,
                    clientIdentifier = session.clientIdentifier,
                    seedTrack = current,
                    limit = 25
                ).filterNot { it.ratingKey in existingKeys }

                if (radioTracks.isNotEmpty()) {
                    container.playbackController.insertAfterCurrent(radioTracks)
                    showStatusBanner("Sonic Radio: +${radioTracks.size} tracks queued")
                } else {
                    showStatusBanner("No similar tracks found for Radio")
                }
            }.onFailure { err ->
                showStatusBanner("Radio failed: ${err.message ?: "error"}")
            }
            _extras.update { it.copy(isRadioLoading = false) }
        }
    }

    private fun showStatusBanner(message: String) {
        viewModelScope.launch {
            _extras.update { it.copy(statusBanner = message) }
            delay(3_000L)
            _extras.update { if (it.statusBanner == message) it.copy(statusBanner = null) else it }
        }
    }

    fun setEqEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.sessionStore.updatePlaybackPreferences { it.copy(eqEnabled = enabled) }
        }
    }

    fun selectEqPreset(preset: EqPreset) {
        viewModelScope.launch {
            container.sessionStore.updatePlaybackPreferences {
                it.copy(
                    eqEnabled = true,
                    eqPresetName = preset.name,
                    eqPreampDb = preset.preampDb,
                    eqBandGainsDb = preset.bandGainsDb
                )
            }
        }
    }

    fun setEqPreamp(db: Float) {
        viewModelScope.launch {
            container.sessionStore.updatePlaybackPreferences {
                it.copy(eqPreampDb = db, eqPresetName = "Custom")
            }
        }
    }

    fun setEqBandGain(index: Int, db: Float) {
        viewModelScope.launch {
            container.sessionStore.updatePlaybackPreferences { prefs ->
                val updated = prefs.eqBandGainsDb.toMutableList()
                if (index in updated.indices) updated[index] = db
                prefs.copy(eqBandGainsDb = updated, eqPresetName = "Custom")
            }
        }
    }

    fun togglePlayPause() = container.playbackController.togglePlayPause()
    fun skipNext() = container.playbackController.skipNext()
    fun skipPrevious() = container.playbackController.skipPrevious()
    fun seekTo(ms: Long) = container.playbackController.seekTo(ms)
    fun toggleShuffle() = container.playbackController.toggleShuffle()
    fun cycleRepeatMode() = container.playbackController.cycleRepeatMode()
    fun jumpToQueueIndex(index: Int) = container.playbackController.jumpToQueueIndex(index)
}
