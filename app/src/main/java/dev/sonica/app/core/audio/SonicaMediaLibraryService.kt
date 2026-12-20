package dev.sonica.app.core.audio

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.sonica.app.MainActivity
import dev.sonica.app.SonicaApplication
import dev.sonica.app.core.data.GuestDjMode
import dev.sonica.app.core.data.LoudnessMode
import dev.sonica.app.core.plex.PlexTranscoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class SonicaMediaLibraryService : MediaLibraryService() {

    companion object {
        const val ROOT_ID = "sonica_root"
        const val NODE_RECENT_ALBUMS = "sonica_recent_albums"
        const val NODE_STATIONS = "sonica_stations"
        const val NODE_PLAYLISTS = "sonica_playlists"
        const val NODE_ARTISTS = "sonica_artists"
        const val PREFIX_ALBUM = "album:"
        const val PREFIX_PLAYLIST = "playlist:"
        const val PREFIX_ARTIST = "artist:"
        const val PREFIX_STATION = "station:"

        const val CMD_SONIC_RADIO = "dev.sonica.app.CMD_SONIC_RADIO"
        const val CMD_RATE_FIVE_STARS = "dev.sonica.app.CMD_RATE_FIVE_STARS"
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val eqProcessor = EqAudioProcessor()
    private val loudnessProcessor = LoudnessAudioProcessor()

    private lateinit var player: ExoPlayer
    private lateinit var mediaLibrarySession: MediaLibrarySession
    private lateinit var sweetFadeController: SweetFadeController

    @Volatile
    private var currentLoudnessMode: LoudnessMode = LoudnessMode.TRACK

    @Volatile
    private var currentGuestDjMode: GuestDjMode = GuestDjMode.OFF

    private var lastDjProcessedMediaId: String? = null

    override fun onCreate() {
        super.onCreate()
        val container = (application as SonicaApplication).container

        val httpFactory = OkHttpDataSource.Factory(container.okHttpClient)
            .setDefaultRequestProperties(
                mapOf(
                    "X-Plex-Product" to "Sonica",
                    "X-Plex-Platform" to "Android",
                    "X-Plex-Client-Profile-Name" to "Android"
                )
            )
        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(eqProcessor, loudnessProcessor))
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
            }
        }

        player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        sweetFadeController = SweetFadeController(
            context = this,
            primaryPlayer = player,
            mediaSourceFactory = mediaSourceFactory,
            scope = serviceScope
        )
        sweetFadeController.startMonitoring()

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                applyLoudnessForCurrentItem(mediaItem)
                reportTimeline("playing")
                runGuestDjIfEnabled(mediaItem)
                triggerQueuePrecache()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                reportTimeline(if (isPlaying) "playing" else "paused")
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    sweetFadeController.cancelActiveFade()
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                // If an Opus transcode fails, retry as MP3 transcode first before falling back to Direct Play
                val idx = player.currentMediaItemIndex
                if (idx !in 0 until player.mediaItemCount) return
                val currentItem = player.getMediaItemAt(idx)
                val currentUri = currentItem.localConfiguration?.uri?.toString().orEmpty()
                if (currentUri.contains("/transcode/universal/start.ogg")) {
                    val mp3Uri = currentUri
                        .replace("/transcode/universal/start.ogg", "/transcode/universal/start.mp3")
                        .replace("container%3Dogg", "container%3Dmp3")
                        .replace("audioCodec%3Dopus", "audioCodec%3Dmp3")
                    val track = MediaItemMapper.fromMediaItem(currentItem)
                    player.replaceMediaItem(idx, MediaItemMapper.toMediaItem(track, mp3Uri))
                    player.prepare()
                    player.play()
                } else if (currentUri.contains("/transcode/universal/")) {
                    val track = MediaItemMapper.fromMediaItem(currentItem)
                    if (track.streamUrl.isNotBlank() && track.streamUrl != currentUri) {
                        val directItem = MediaItemMapper.toMediaItem(track, track.streamUrl)
                        player.replaceMediaItem(idx, directItem)
                        player.prepare()
                        player.play()
                    }
                }
            }
        })

        // Observe playback preferences (EQ, loudness mode, Sweet Fades, Guest DJ)
        serviceScope.launch {
            container.sessionStore.playbackPreferencesFlow.collect { prefs ->
                currentLoudnessMode = prefs.loudnessMode
                currentGuestDjMode = prefs.guestDjMode
                sweetFadeController.enabled = prefs.sweetFadesEnabled
                eqProcessor.updateSettings(
                    enabled = prefs.eqEnabled,
                    preampDb = prefs.eqPreampDb,
                    bandGains = prefs.eqBandGainsDb
                )
                applyLoudnessForCurrentItem(player.currentMediaItem)
            }
        }

        // Periodic Plex timeline heartbeat while playing (every 10 seconds)
        serviceScope.launch {
            while (isActive) {
                delay(10_000L)
                if (player.isPlaying) {
                    reportTimeline("playing")
                }
            }
        }

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaLibrarySession = MediaLibrarySession.Builder(this, player, LibrarySessionCallback())
            .setSessionActivity(sessionActivityIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession {
        return mediaLibrarySession
    }

    override fun onDestroy() {
        reportTimeline("stopped")
        sweetFadeController.release()
        mediaLibrarySession.release()
        player.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun applyLoudnessForCurrentItem(mediaItem: MediaItem?) {
        if (mediaItem == null) {
            loudnessProcessor.setTargetGain(1.0f)
            return
        }
        val track = MediaItemMapper.fromMediaItem(mediaItem)
        val linearGain = LoudnessMath.computeLinearGain(track.audioProfile, currentLoudnessMode)
        loudnessProcessor.setTargetGain(linearGain)
    }

    private fun runGuestDjIfEnabled(mediaItem: MediaItem?) {
        val mode = currentGuestDjMode
        if (mode == GuestDjMode.OFF || mediaItem == null) return
        if (lastDjProcessedMediaId == mediaItem.mediaId) return
        lastDjProcessedMediaId = mediaItem.mediaId

        val container = (application as SonicaApplication).container
        val currentIndex = player.currentMediaItemIndex
        val currentTrack = MediaItemMapper.fromMediaItem(mediaItem)
        val nextTrack = if (currentIndex + 1 in 0 until player.mediaItemCount) {
            MediaItemMapper.fromMediaItem(player.getMediaItemAt(currentIndex + 1))
        } else {
            null
        }
        val existingKeys = buildSet {
            for (i in 0 until player.mediaItemCount) {
                add(player.getMediaItemAt(i).mediaId)
            }
        }

        serviceScope.launch {
            val session = container.sessionStore.sessionFlow.first()
            val server = session.server ?: return@launch
            val prefs = container.sessionStore.playbackPreferencesFlow.first()
            val quality = if (container.motionArtClient.isOnWifi()) prefs.wifiQuality else prefs.cellularQuality

            val insertions = container.guestDjEngine.generateInsertions(
                mode = mode,
                server = server,
                clientIdentifier = session.clientIdentifier,
                currentTrack = currentTrack,
                nextTrack = nextTrack,
                existingQueueKeys = existingKeys
            )
            if (insertions.isEmpty()) return@launch

            val mediaItems = insertions.map { track ->
                val localUri = container.offlineDownloadManager.resolveLocalUri(track.ratingKey)
                val uri = localUri ?: PlexTranscoder.buildStreamUrl(server, session.clientIdentifier, track, quality)
                MediaItemMapper.toMediaItem(track, uri)
            }
            val insertAt = (player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount)
            player.addMediaItems(insertAt, mediaItems)
        }
    }

    private fun triggerQueuePrecache() {
        val container = (application as SonicaApplication).container
        val currentIdx = player.currentMediaItemIndex
        if (currentIdx < 0) return
        val queue = buildList(player.mediaItemCount) {
            for (i in 0 until player.mediaItemCount) {
                add(MediaItemMapper.fromMediaItem(player.getMediaItemAt(i)))
            }
        }
        serviceScope.launch(Dispatchers.IO) {
            val session = container.sessionStore.sessionFlow.first()
            val server = session.server ?: return@launch
            val prefs = container.sessionStore.playbackPreferencesFlow.first()
            if (prefs.precacheTrackCount <= 0) return@launch
            val quality = if (container.motionArtClient.isOnWifi()) prefs.wifiQuality else prefs.cellularQuality
            container.offlineDownloadManager.precacheUpcoming(
                server = server,
                clientIdentifier = session.clientIdentifier,
                queue = queue,
                currentIndex = currentIdx,
                count = prefs.precacheTrackCount,
                quality = quality
            )
        }
    }

    private fun reportTimeline(state: String) {
        val currentItem = player.currentMediaItem ?: return
        val ratingKey = currentItem.mediaId
        val posMs = player.currentPosition.coerceAtLeast(0L)
        val durMs = player.duration.coerceAtLeast(0L)
        val container = (application as SonicaApplication).container

        serviceScope.launch(Dispatchers.IO) {
            val session = container.sessionStore.sessionFlow.first()
            val server = session.server ?: return@launch
            if (session.clientIdentifier.isBlank()) return@launch
            container.plexMediaClient.updateTimeline(
                server = server,
                clientIdentifier = session.clientIdentifier,
                ratingKey = ratingKey,
                state = state,
                timeMs = posMs,
                durationMs = durMs
            )
        }
    }

    private inner class LibrarySessionCallback : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val sonicRadioCmd = SessionCommand(CMD_SONIC_RADIO, Bundle.EMPTY)
            val rateCmd = SessionCommand(CMD_RATE_FIVE_STARS, Bundle.EMPTY)
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                .buildUpon()
                .add(sonicRadioCmd)
                .add(rateCmd)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            val container = (application as SonicaApplication).container
            return serviceScope.future {
                val userSession = container.sessionStore.sessionFlow.first()
                val server = userSession.server ?: return@future SessionResult(SessionResult.RESULT_ERROR_SESSION_AUTHENTICATION_EXPIRED)
                val currentItem = player.currentMediaItem ?: return@future SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE)

                when (customCommand.customAction) {
                    CMD_SONIC_RADIO -> {
                        val similar = runCatching {
                            container.plexMediaClient.getSonicallySimilarTracks(
                                server = server,
                                clientIdentifier = userSession.clientIdentifier,
                                trackRatingKey = currentItem.mediaId,
                                limit = 25
                            )
                        }.getOrDefault(emptyList())
                        if (similar.isNotEmpty()) {
                            val items = similar.map(MediaItemMapper::toMediaItem)
                            player.addMediaItems(player.currentMediaItemIndex + 1, items)
                        }
                        SessionResult(SessionResult.RESULT_SUCCESS)
                    }

                    CMD_RATE_FIVE_STARS -> {
                        container.plexMediaClient.rateTrack(
                            server = server,
                            clientIdentifier = userSession.clientIdentifier,
                            ratingKey = currentItem.mediaId,
                            rating = 10f
                        )
                        SessionResult(SessionResult.RESULT_SUCCESS)
                    }

                    else -> SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED)
                }
            }
        }

        // --- Android Auto / MediaBrowser Browse Tree ---

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = browsableFolder(ROOT_ID, "Sonica", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val container = (application as SonicaApplication).container
            return serviceScope.future {
                val userSession = container.sessionStore.sessionFlow.first()
                val server = userSession.server
                if (server == null || server.sectionId.isBlank() || !userSession.hasPlexPass) {
                    return@future LibraryResult.ofItemList(ImmutableList.of(), params)
                }

                val items: List<MediaItem> = runCatching {
                    when {
                        parentId == ROOT_ID -> listOf(
                            browsableFolder(NODE_RECENT_ALBUMS, "Recently Added", MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS),
                            browsableFolder(NODE_STATIONS, "Sonic Stations", MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS),
                            browsableFolder(NODE_PLAYLISTS, "Playlists", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                            browsableFolder(NODE_ARTISTS, "Artists", MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS)
                        )

                        parentId == NODE_RECENT_ALBUMS ->
                            container.plexMediaClient.getRecentlyAddedAlbums(server, userSession.clientIdentifier, 30)
                                .map { album ->
                                    browsableFolder(
                                        id = "$PREFIX_ALBUM${album.ratingKey}",
                                        title = album.title,
                                        mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                                        subtitle = album.artist,
                                        artworkUrl = album.thumbUrl
                                    )
                                }

                        parentId == NODE_STATIONS ->
                            container.plexMediaClient.getStations(server, userSession.clientIdentifier)
                                .map { station ->
                                    browsableFolder(
                                        id = "$PREFIX_STATION${station.key}",
                                        title = station.title,
                                        mediaType = MediaMetadata.MEDIA_TYPE_RADIO_STATION,
                                        artworkUrl = station.thumbUrl
                                    )
                                }

                        parentId == NODE_PLAYLISTS ->
                            container.plexMediaClient.getPlaylists(server, userSession.clientIdentifier)
                                .map { pl ->
                                    browsableFolder(
                                        id = "$PREFIX_PLAYLIST${pl.ratingKey}",
                                        title = pl.title,
                                        mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                                        artworkUrl = pl.thumbUrl
                                    )
                                }

                        parentId == NODE_ARTISTS ->
                            container.plexMediaClient.getArtists(server, userSession.clientIdentifier, 60)
                                .map { artist ->
                                    browsableFolder(
                                        id = "$PREFIX_ARTIST${artist.ratingKey}",
                                        title = artist.name,
                                        mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
                                        artworkUrl = artist.thumbUrl
                                    )
                                }

                        parentId.startsWith(PREFIX_ALBUM) -> {
                            val albumKey = parentId.removePrefix(PREFIX_ALBUM)
                            container.plexMediaClient.getAlbumTracks(server, userSession.clientIdentifier, albumKey)
                                .map(MediaItemMapper::toMediaItem)
                        }

                        parentId.startsWith(PREFIX_PLAYLIST) -> {
                            val plKey = parentId.removePrefix(PREFIX_PLAYLIST)
                            container.plexMediaClient.getPlaylistTracks(server, userSession.clientIdentifier, plKey)
                                .map(MediaItemMapper::toMediaItem)
                        }

                        parentId.startsWith(PREFIX_ARTIST) -> {
                            val artistKey = parentId.removePrefix(PREFIX_ARTIST)
                            container.plexMediaClient.getArtistAlbums(server, userSession.clientIdentifier, artistKey)
                                .map { album ->
                                    browsableFolder(
                                        id = "$PREFIX_ALBUM${album.ratingKey}",
                                        title = album.title,
                                        mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                                        subtitle = album.year?.toString(),
                                        artworkUrl = album.thumbUrl
                                    )
                                }
                        }

                        parentId.startsWith(PREFIX_STATION) -> {
                            val stationKey = parentId.removePrefix(PREFIX_STATION)
                            container.plexMediaClient.startStationOrRadio(server, userSession.clientIdentifier, stationKey)
                                .map(MediaItemMapper::toMediaItem)
                        }

                        else -> emptyList()
                    }
                }.getOrDefault(emptyList())

                LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
            }
        }

        private fun browsableFolder(
            id: String,
            title: String,
            mediaType: Int,
            subtitle: String? = null,
            artworkUrl: String? = null
        ): MediaItem {
            val meta = MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setArtworkUri(artworkUrl?.let(Uri::parse))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(mediaType)
                .build()
            return MediaItem.Builder()
                .setMediaId(id)
                .setMediaMetadata(meta)
                .build()
        }
    }
}
