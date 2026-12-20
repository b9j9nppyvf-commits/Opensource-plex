package dev.sonica.app.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.sonica.app.AppContainer
import dev.sonica.app.core.plex.model.MusicAlbum
import dev.sonica.app.core.plex.model.MusicTrack
import dev.sonica.app.core.plex.model.PlexTagItem
import dev.sonica.app.core.plex.model.SonicStation
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val serverName: String = "",
    val recentAlbums: List<MusicAlbum> = emptyList(),
    val stations: List<SonicStation> = emptyList(),
    val moodTags: List<PlexTagItem> = emptyList(),
    val styleTags: List<PlexTagItem> = emptyList(),
    val decadeTags: List<PlexTagItem> = emptyList(),
    val recentTracks: List<MusicTrack> = emptyList(),
    val mostPlayedTracks: List<MusicTrack> = emptyList(),
    val fiveStarTracks: List<MusicTrack> = emptyList(),
    val deepCutsTracks: List<MusicTrack> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                val session = container.sessionStore.sessionFlow.first()
                val server = session.server ?: throw IllegalStateException("No Plex server selected")
                val clientId = session.clientIdentifier

                coroutineScope {
                    val albumsDef = async {
                        runCatching { container.plexMediaClient.getRecentlyAddedAlbums(server, clientId, 20) }
                            .getOrDefault(emptyList())
                    }
                    val stationsDef = async {
                        runCatching { container.plexMediaClient.getStations(server, clientId) }
                            .getOrDefault(emptyList())
                    }
                    val tracksDef = async {
                        runCatching { container.plexMediaClient.getRecentlyPlayedTracks(server, clientId, 15) }
                            .getOrDefault(emptyList())
                    }
                    val mostPlayedDef = async {
                        runCatching { container.plexMediaClient.getMostPlayedTracks(server, clientId, 15) }
                            .getOrDefault(emptyList())
                    }
                    val fiveStarDef = async {
                        runCatching { container.plexMediaClient.getFiveStarTracks(server, clientId, 25) }
                            .getOrDefault(emptyList())
                    }
                    val deepCutsDef = async {
                        runCatching { container.plexMediaClient.getDeepCutsTracks(server, clientId, 25) }
                            .getOrDefault(emptyList())
                    }
                    val moodsDef = async {
                        runCatching { container.plexMediaClient.getTags(server, clientId, "mood") }
                            .getOrDefault(emptyList())
                    }
                    val stylesDef = async {
                        runCatching { container.plexMediaClient.getTags(server, clientId, "style") }
                            .getOrDefault(emptyList())
                    }
                    val decadesDef = async {
                        runCatching { container.plexMediaClient.getTags(server, clientId, "decade") }
                            .getOrDefault(emptyList())
                    }
                    _uiState.value = HomeUiState(
                        serverName = server.name,
                        recentAlbums = albumsDef.await(),
                        stations = stationsDef.await(),
                        moodTags = moodsDef.await(),
                        styleTags = stylesDef.await(),
                        decadeTags = decadesDef.await(),
                        recentTracks = tracksDef.await(),
                        mostPlayedTracks = mostPlayedDef.await(),
                        fiveStarTracks = fiveStarDef.await(),
                        deepCutsTracks = deepCutsDef.await(),
                        isLoading = false
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message) }
            }
        }
    }

    fun playStation(station: SonicStation) {
        viewModelScope.launch {
            val session = container.sessionStore.sessionFlow.first()
            val server = session.server ?: return@launch
            runCatching {
                val tracks = container.plexMediaClient.startStationOrRadio(
                    server = server,
                    clientIdentifier = session.clientIdentifier,
                    keyOrUri = station.key
                )
                container.playbackController.playTracks(tracks, 0)
            }
        }
    }

    fun playTagRadio(tag: PlexTagItem) {
        viewModelScope.launch {
            val session = container.sessionStore.sessionFlow.first()
            val server = session.server ?: return@launch
            runCatching {
                val tracks = container.plexMediaClient.getTracksByTag(server, session.clientIdentifier, tag, 40)
                container.playbackController.playTracks(tracks, 0)
            }
        }
    }

    fun playTracks(tracks: List<MusicTrack>, startIndex: Int) {
        container.playbackController.playTracks(tracks, startIndex)
    }
}
