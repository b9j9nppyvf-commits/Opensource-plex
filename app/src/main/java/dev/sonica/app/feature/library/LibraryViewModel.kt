package dev.sonica.app.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.sonica.app.AppContainer
import dev.sonica.app.core.artwork.MotionArtworkUrls
import dev.sonica.app.core.offline.OfflineState
import dev.sonica.app.core.plex.model.MusicAlbum
import dev.sonica.app.core.plex.model.MusicArtist
import dev.sonica.app.core.plex.model.MusicPlaylist
import dev.sonica.app.core.plex.model.MusicTrack
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LibraryTab { ALBUMS, ARTISTS, PLAYLISTS }

data class LibraryUiState(
    val selectedTab: LibraryTab = LibraryTab.ALBUMS,
    val searchQuery: String = "",
    val albums: List<MusicAlbum> = emptyList(),
    val artists: List<MusicArtist> = emptyList(),
    val playlists: List<MusicPlaylist> = emptyList(),
    val searchTracks: List<MusicTrack> = emptyList(),
    val searchAlbums: List<MusicAlbum> = emptyList(),
    val searchArtists: List<MusicArtist> = emptyList(),
    val isLoading: Boolean = true
)

data class AlbumDetailUiState(
    val album: MusicAlbum? = null,
    val tracks: List<MusicTrack> = emptyList(),
    val similarAlbums: List<MusicAlbum> = emptyList(),
    val motionArt: MotionArtworkUrls = MotionArtworkUrls(null, null),
    val animatedArtEnabled: Boolean = true,
    val isLoading: Boolean = true
)

data class ArtistDetailUiState(
    val artist: MusicArtist? = null,
    val topTracks: List<MusicTrack> = emptyList(),
    val albums: List<MusicAlbum> = emptyList(),
    val similarArtists: List<MusicArtist> = emptyList(),
    val isLoading: Boolean = true
)

class LibraryViewModel(private val container: AppContainer) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private val _albumDetail = MutableStateFlow(AlbumDetailUiState())
    val albumDetail: StateFlow<AlbumDetailUiState> = _albumDetail.asStateFlow()

    private val _artistDetail = MutableStateFlow(ArtistDetailUiState())
    val artistDetail: StateFlow<ArtistDetailUiState> = _artistDetail.asStateFlow()

    val offlineState: StateFlow<OfflineState> = container.offlineDownloadManager.state

    init {
        loadLibrary()
    }

    fun selectTab(tab: LibraryTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun loadLibrary() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val session = container.sessionStore.sessionFlow.first()
            val server = session.server ?: return@launch
            val clientId = session.clientIdentifier

            coroutineScope {
                val albumsDef = async {
                    runCatching { container.plexMediaClient.getAlbums(server, clientId, 120) }.getOrDefault(emptyList())
                }
                val artistsDef = async {
                    runCatching { container.plexMediaClient.getArtists(server, clientId, 120) }.getOrDefault(emptyList())
                }
                val playlistsDef = async {
                    runCatching { container.plexMediaClient.getPlaylists(server, clientId) }.getOrDefault(emptyList())
                }
                _uiState.update {
                    it.copy(
                        albums = albumsDef.await(),
                        artists = artistsDef.await(),
                        playlists = playlistsDef.await(),
                        isLoading = false
                    )
                }
            }
        }
    }

    fun search(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        if (query.trim().length < 2) {
            _uiState.update { it.copy(searchTracks = emptyList(), searchAlbums = emptyList(), searchArtists = emptyList()) }
            return
        }
        viewModelScope.launch {
            val session = container.sessionStore.sessionFlow.first()
            val server = session.server ?: return@launch
            runCatching {
                val (tracks, albums, artists) = container.plexMediaClient.searchMusic(
                    server, session.clientIdentifier, query.trim()
                )
                _uiState.update {
                    it.copy(searchTracks = tracks, searchAlbums = albums, searchArtists = artists)
                }
            }
        }
    }

    fun loadAlbumDetail(album: MusicAlbum) {
        viewModelScope.launch {
            val prefs = container.sessionStore.playbackPreferencesFlow.first()
            _albumDetail.value = AlbumDetailUiState(
                album = album,
                animatedArtEnabled = prefs.animatedArtEnabled,
                isLoading = true
            )
            val session = container.sessionStore.sessionFlow.first()
            val server = session.server ?: return@launch
            val clientId = session.clientIdentifier

            coroutineScope {
                val tracksDef = async {
                    runCatching { container.plexMediaClient.getAlbumTracks(server, clientId, album.ratingKey) }
                        .getOrDefault(emptyList())
                }
                val similarDef = async {
                    runCatching { container.plexMediaClient.getSonicallySimilarAlbums(server, clientId, album.ratingKey, 12) }
                        .getOrDefault(emptyList())
                }
                val motionDef = async {
                    if (prefs.animatedArtEnabled) {
                        container.motionArtClient.resolveMotionArtwork(
                            artist = album.artist,
                            album = album.title,
                            wifiOnly = prefs.animatedArtWifiOnly
                        )
                    } else {
                        MotionArtworkUrls(null, null)
                    }
                }

                _albumDetail.update {
                    it.copy(
                        tracks = tracksDef.await(),
                        similarAlbums = similarDef.await(),
                        motionArt = motionDef.await(),
                        isLoading = false
                    )
                }
            }
        }
    }

    fun playPlaylist(playlist: MusicPlaylist) {
        viewModelScope.launch {
            val session = container.sessionStore.sessionFlow.first()
            val server = session.server ?: return@launch
            runCatching {
                val tracks = container.plexMediaClient.getPlaylistTracks(server, session.clientIdentifier, playlist.ratingKey)
                container.playbackController.playTracks(tracks, 0)
            }
        }
    }

    fun playArtistRadio(artist: MusicArtist) {
        viewModelScope.launch {
            val session = container.sessionStore.sessionFlow.first()
            val server = session.server ?: return@launch
            runCatching {
                val tracks = container.plexMediaClient.startStationOrRadio(
                    server = server,
                    clientIdentifier = session.clientIdentifier,
                    keyOrUri = "/library/metadata/${artist.ratingKey}"
                )
                container.playbackController.playTracks(tracks, 0)
            }
        }
    }

    fun loadArtistDetail(artist: MusicArtist) {
        viewModelScope.launch {
            _artistDetail.value = ArtistDetailUiState(artist = artist, isLoading = true)
            val session = container.sessionStore.sessionFlow.first()
            val server = session.server ?: return@launch
            val clientId = session.clientIdentifier

            coroutineScope {
                val topTracksDef = async {
                    runCatching { container.plexMediaClient.getArtistTopTracks(server, clientId, artist.ratingKey) }
                        .getOrDefault(emptyList())
                }
                val albumsDef = async {
                    runCatching { container.plexMediaClient.getArtistAlbums(server, clientId, artist.ratingKey) }
                        .getOrDefault(emptyList())
                }
                val similarDef = async {
                    runCatching { container.plexMediaClient.getSonicallySimilarArtists(server, clientId, artist.ratingKey, 12) }
                        .getOrDefault(emptyList())
                }
                _artistDetail.update {
                    it.copy(
                        topTracks = topTracksDef.await(),
                        albums = albumsDef.await(),
                        similarArtists = similarDef.await(),
                        isLoading = false
                    )
                }
            }
        }
    }

    fun downloadCurrentAlbum() {
        val tracks = _albumDetail.value.tracks
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val session = container.sessionStore.sessionFlow.first()
            val server = session.server ?: return@launch
            val prefs = container.sessionStore.playbackPreferencesFlow.first()
            container.offlineDownloadManager.downloadAlbum(
                server = server,
                clientIdentifier = session.clientIdentifier,
                tracks = tracks,
                quality = prefs.downloadQuality
            )
        }
    }

    fun playTracks(tracks: List<MusicTrack>, startIndex: Int = 0) {
        container.playbackController.playTracks(tracks, startIndex)
    }
}
