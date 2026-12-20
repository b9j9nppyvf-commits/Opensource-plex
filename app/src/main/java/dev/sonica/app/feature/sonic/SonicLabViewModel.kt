package dev.sonica.app.feature.sonic

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.sonica.app.AppContainer
import dev.sonica.app.core.plex.model.MusicTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SonicLabMode {
    ADVENTURE, MIX_BUILDER, SIMILAR
}

data class SonicLabUiState(
    val mode: SonicLabMode = SonicLabMode.ADVENTURE,
    val searchQuery: String = "",
    val searchResults: List<MusicTrack> = emptyList(),
    val adventureWaypoints: List<MusicTrack> = emptyList(),
    val adventureResult: List<MusicTrack> = emptyList(),
    val mixSeeds: List<MusicTrack> = emptyList(),
    val mixResult: List<MusicTrack> = emptyList(),
    val similarSeed: MusicTrack? = null,
    val similarTracks: List<MusicTrack> = emptyList(),
    val maxDistance: Float = 0.35f,
    val excludeSameArtist: Boolean = false,
    val isLoading: Boolean = false,
    val error: String? = null
)

class SonicLabViewModel(private val container: AppContainer) : ViewModel() {

    private val _uiState = MutableStateFlow(SonicLabUiState())
    val uiState: StateFlow<SonicLabUiState> = _uiState.asStateFlow()

    fun setMode(mode: SonicLabMode) {
        _uiState.update { it.copy(mode = mode, error = null) }
        if (mode == SonicLabMode.SIMILAR) {
            val current = container.playbackController.state.value.currentTrack
            if (current != null && _uiState.value.similarSeed?.ratingKey != current.ratingKey) {
                loadSimilarTo(current)
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        if (query.trim().length < 2) {
            _uiState.update { it.copy(searchResults = emptyList()) }
            return
        }
        viewModelScope.launch {
            val session = container.sessionStore.sessionFlow.first()
            val server = session.server ?: return@launch
            runCatching {
                val (tracks, _, _) = container.plexMediaClient.searchMusic(
                    server, session.clientIdentifier, query.trim()
                )
                _uiState.update { it.copy(searchResults = tracks) }
            }
        }
    }

    fun addWaypoint(track: MusicTrack) {
        _uiState.update { state ->
            if (state.adventureWaypoints.size >= 5 || state.adventureWaypoints.any { it.ratingKey == track.ratingKey }) {
                state
            } else {
                state.copy(
                    adventureWaypoints = state.adventureWaypoints + track,
                    searchQuery = "",
                    searchResults = emptyList()
                )
            }
        }
    }

    fun removeWaypoint(ratingKey: String) {
        _uiState.update { state ->
            state.copy(adventureWaypoints = state.adventureWaypoints.filterNot { it.ratingKey == ratingKey })
        }
    }

    fun buildSonicAdventure() {
        val waypoints = _uiState.value.adventureWaypoints
        if (waypoints.size < 2) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                val session = container.sessionStore.sessionFlow.first()
                val server = session.server ?: throw IllegalStateException("No Plex server connected")
                val path = container.plexMediaClient.computeMultiStopSonicAdventure(
                    server = server,
                    clientIdentifier = session.clientIdentifier,
                    waypointTrackKeys = waypoints.map { it.ratingKey }
                )
                if (path.isEmpty()) {
                    throw IllegalStateException("No sonic path returned. Ensure Sonic Analysis has completed on your Plex server.")
                }
                _uiState.update { it.copy(adventureResult = path, isLoading = false) }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message) }
            }
        }
    }

    fun addMixSeed(track: MusicTrack) {
        _uiState.update { state ->
            if (state.mixSeeds.size >= 6 || state.mixSeeds.any { it.ratingKey == track.ratingKey }) {
                state
            } else {
                state.copy(
                    mixSeeds = state.mixSeeds + track,
                    searchQuery = "",
                    searchResults = emptyList()
                )
            }
        }
    }

    fun removeMixSeed(ratingKey: String) {
        _uiState.update { state ->
            state.copy(mixSeeds = state.mixSeeds.filterNot { it.ratingKey == ratingKey })
        }
    }

    fun buildMix() {
        val seeds = _uiState.value.mixSeeds
        if (seeds.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                val session = container.sessionStore.sessionFlow.first()
                val server = session.server ?: throw IllegalStateException("No Plex server connected")
                val mix = container.plexMediaClient.buildSonicMix(
                    server = server,
                    clientIdentifier = session.clientIdentifier,
                    seedTrackKeys = seeds.map { it.ratingKey },
                    limitPerSeed = 15,
                    maxDistance = _uiState.value.maxDistance.toDouble()
                )
                if (mix.isEmpty()) {
                    throw IllegalStateException("No sonically similar tracks found for these seeds.")
                }
                _uiState.update { it.copy(mixResult = mix, isLoading = false) }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message) }
            }
        }
    }

    fun updateMaxDistance(value: Float) {
        _uiState.update { it.copy(maxDistance = value) }
        _uiState.value.similarSeed?.let { loadSimilarTo(it) }
    }

    fun toggleExcludeSameArtist() {
        _uiState.update { it.copy(excludeSameArtist = !it.excludeSameArtist) }
        _uiState.value.similarSeed?.let { loadSimilarTo(it) }
    }

    fun loadSimilarTo(track: MusicTrack) {
        viewModelScope.launch {
            _uiState.update { it.copy(similarSeed = track, isLoading = true, error = null) }
            runCatching {
                val session = container.sessionStore.sessionFlow.first()
                val server = session.server ?: throw IllegalStateException("No Plex server connected")
                val state = _uiState.value
                val results = container.plexMediaClient.getSonicallySimilarTracks(
                    server = server,
                    clientIdentifier = session.clientIdentifier,
                    trackRatingKey = track.ratingKey,
                    limit = 30,
                    maxDistance = state.maxDistance.toDouble(),
                    excludeGrandparentId = if (state.excludeSameArtist) track.artistRatingKey else null
                )
                _uiState.update { it.copy(similarTracks = results, isLoading = false) }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message) }
            }
        }
    }

    fun playTracks(tracks: List<MusicTrack>, startIndex: Int = 0) {
        container.playbackController.playTracks(tracks, startIndex)
    }
}
