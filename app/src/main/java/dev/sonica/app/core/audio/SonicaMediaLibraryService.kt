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
import androidx.media3.common.PlaybackException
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
import androidx.media3.session.MediaConstants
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
import dev.sonica.app.core.plex.model.MusicTrack
import dev.sonica.app.core.widget.SonicaWidgetProvider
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
        const val NODE_FAVORITES = "sonica_favorites"
        const val NODE_DEEP_CUTS = "sonica_deep_cuts"
        const val NODE_DOWNLOADS = "sonica_downloads"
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
    private val visualizerProcessor = VisualizerAudioProcessor()

    private lateinit var player: ExoPlayer
    private lateinit var mediaLibrarySession: MediaLibrarySession
    private lateinit var sweetFadeController: SweetFadeController

    @Volatile
    private var currentLoudnessMode: LoudnessMode = LoudnessMode.TRACK

    @Volatile
    private var currentGuestDjMode: GuestDjMode = GuestDjMode.OFF

    private var lastDjProcessedMediaId: String? = null
    private var lastScrobbledMediaId: String? = null
    private var lastSearchQuery: String = ""
    private var lastSearchResults: List<MediaItem> = emptyList()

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
                    .setAudioProcessors(arrayOf(eqProcessor, loudnessProcessor, visualizerProcessor))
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
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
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
                submitListenBrainzPlayingNow(mediaItem)
                updateWidget()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                reportTimeline(if (isPlaying) "playing" else "paused")
                updateWidget()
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

            override fun onPlayerError(error: PlaybackException) {
                val idx = player.currentMediaItemIndex
                if (idx !in 0 until player.mediaItemCount) return
                val currentItem = player.getMediaItemAt(idx)
                val currentUri = currentItem.localConfiguration?.uri?.toString().orEmpty()
                if (currentUri.contains("/transcode/universal/start.m3u8") && currentUri.contains("audioCodec%3Dopus")) {
                    val mp3HlsUri = currentUri
                        .replace("container%3Dmp4", "container%3Dmpegts")
                        .replace("audioCodec%3Dopus", "audioCodec%3Dmp3")
                    val track = MediaItemMapper.fromMediaItem(currentItem)
                    player.replaceMediaItem(idx, MediaItemMapper.toMediaItem(track, mp3HlsUri))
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

        // Observe playback preferences (EQ, loudness, Sweet Fades, Guest DJ, Speed)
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
                player.setPlaybackSpeed(prefs.playbackSpeed.coerceIn(0.5f, 2.0f))
                applyLoudnessForCurrentItem(player.currentMediaItem)
            }
        }

        // Periodic Plex timeline heartbeat & ListenBrainz scrobble check
        serviceScope.launch {
            while (isActive) {
                delay(10_000L)
                if (player.isPlaying) {
                    reportTimeline("playing")
                    maybeScrobbleListenBrainz()
                }
            }
        }

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val radioButton = CommandButton.Builder(CommandButton.ICON_RADIO)
            .setDisplayName("Sonic Radio")
            .setSessionCommand(SessionCommand(CMD_SONIC_RADIO, Bundle.EMPTY))
            .build()
        val starButton = CommandButton.Builder(CommandButton.ICON_HEART_FILLED)
            .setDisplayName("5 Stars")
            .setSessionCommand(SessionCommand(CMD_RATE_FIVE_STARS, Bundle.EMPTY))
            .build()

        mediaLibrarySession = MediaLibrarySession.Builder(this, player, LibrarySessionCallback())
            .setSessionActivity(sessionActivityIntent)
            .setCustomLayout(ImmutableList.of(radioButton, starButton))
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            SonicaWidgetProvider.ACTION_PLAY_PAUSE -> if (player.isPlaying) player.pause() else player.play()
            SonicaWidgetProvider.ACTION_NEXT -> player.seekToNextMediaItem()
            SonicaWidgetProvider.ACTION_PREV -> {
                if (player.currentPosition > 3_000L) player.seekTo(0L) else player.seekToPreviousMediaItem()
            }
        }
        return super.onStartCommand(intent, flags, startId)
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

    private fun updateWidget() {
        val item = player.currentMediaItem
        val title = item?.mediaMetadata?.title?.toString().orEmpty()
        val artist = item?.mediaMetadata?.artist?.toString().orEmpty()
        SonicaWidgetProvider.updateAllWidgets(this, title, artist, player.isPlaying)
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

    private fun submitListenBrainzPlayingNow(mediaItem: MediaItem?) {
        if (mediaItem == null) return
        val track = MediaItemMapper.fromMediaItem(mediaItem)
        val container = (application as SonicaApplication).container
        serviceScope.launch(Dispatchers.IO) {
            val token = container.sessionStore.playbackPreferencesFlow.first().listenBrainzToken
            if (token.isNotBlank()) {
                container.listenBrainzClient.submitPlayingNow(token, track)
            }
        }
    }

    private fun maybeScrobbleListenBrainz() {
        val item = player.currentMediaItem ?: return
        if (lastScrobbledMediaId == item.mediaId) return
        val dur = player.duration
        val pos = player.currentPosition
        if (dur > 30_000L && (pos >= dur / 2L || pos >= 240_000L)) {
            lastScrobbledMediaId = item.mediaId
            val track = MediaItemMapper.fromMediaItem(item)
            val container = (application as SonicaApplication).container
            serviceScope.launch(Dispatchers.IO) {
                val token = container.sessionStore.playbackPreferencesFlow.first().listenBrainzToken
                if (token.isNotBlank()) {
                    container.listenBrainzClient.submitListen(token, track)
                }
            }
        }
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
                        val track = MediaItemMapper.fromMediaItem(currentItem)
                        val prefs = container.sessionStore.playbackPreferencesFlow.first()
                        val quality = if (container.motionArtClient.isOnWifi()) prefs.wifiQuality else prefs.cellularQuality
                        val radioTracks = container.plexMediaClient.getSonicRadioTracks(
                            server = server,
                            clientIdentifier = userSession.clientIdentifier,
                            seedTrack = track,
                            limit = 25
                        )
                        if (radioTracks.isNotEmpty()) {
                            val items = radioTracks.map { t ->
                                val local = container.offlineDownloadManager.resolveLocalUri(t.ratingKey)
                                val uri = local ?: PlexTranscoder.buildStreamUrl(server, userSession.clientIdentifier, t, quality)
                                MediaItemMapper.toMediaItem(t, uri)
                            }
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

        // --- Full Android Auto Browse Tree + Content Style Hints + Voice Search ---

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val rootExtras = Bundle().apply {
                putBoolean("android.media.browse.CONTENT_STYLE_SUPPORTED", true)
                putInt(
                    MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                    MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
                )
                putInt(
                    MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                    MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
                )
            }
            val root = browsableFolder(ROOT_ID, "Sonica", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, extras = rootExtras)
            return Futures.immediateFuture(
                LibraryResult.ofItem(root, LibraryParams.Builder().setExtras(rootExtras).build())
            )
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
                val prefs = container.sessionStore.playbackPreferencesFlow.first()
                val quality = if (container.motionArtClient.isOnWifi()) prefs.wifiQuality else prefs.cellularQuality

                fun mapTracks(tracks: List<MusicTrack>): List<MediaItem> = tracks.map { t ->
                    val local = container.offlineDownloadManager.resolveLocalUri(t.ratingKey)
                    val uri = local ?: if (server != null) {
                        PlexTranscoder.buildStreamUrl(server, userSession.clientIdentifier, t, quality)
                    } else {
                        t.streamUrl
                    }
                    MediaItemMapper.toMediaItem(t, uri)
                }

                if (parentId == NODE_DOWNLOADS) {
                    val offlineItems = container.offlineDownloadManager.state.value.downloadedTracks.values.map { d ->
                        val track = MusicTrack(
                            ratingKey = d.ratingKey,
                            title = d.title,
                            artist = d.artist,
                            album = d.album,
                            albumRatingKey = d.albumRatingKey,
                            artistRatingKey = null,
                            trackNumber = 0,
                            discNumber = 1,
                            durationMs = d.durationMs,
                            year = null,
                            thumbUrl = d.thumbUrl,
                            streamUrl = Uri.fromFile(java.io.File(d.localPath)).toString(),
                            lyricsStreamKey = null,
                            lyricsFormat = null,
                            userRating = null
                        )
                        MediaItemMapper.toMediaItem(track, track.streamUrl)
                    }
                    return@future LibraryResult.ofItemList(ImmutableList.copyOf(offlineItems), params)
                }

                if (server == null || server.sectionId.isBlank() || !userSession.hasPlexPass) {
                    return@future LibraryResult.ofItemList(ImmutableList.of(), params)
                }

                val listStyle = Bundle().apply {
                    putInt(
                        MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                        MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
                    )
                }
                val gridStyle = Bundle().apply {
                    putInt(
                        MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                        MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
                    )
                }

                val items: List<MediaItem> = runCatching {
                    when {
                        parentId == ROOT_ID -> listOf(
                            browsableFolder(NODE_RECENT_ALBUMS, "Recently Added", MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS, extras = gridStyle),
                            browsableFolder(NODE_STATIONS, "Sonic Stations", MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS, extras = gridStyle),
                            browsableFolder(NODE_FAVORITES, "5-Star Favorites", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, extras = listStyle),
                            browsableFolder(NODE_DEEP_CUTS, "Deep Cuts", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, extras = listStyle),
                            browsableFolder(NODE_DOWNLOADS, "Downloaded", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, extras = listStyle),
                            browsableFolder(NODE_PLAYLISTS, "Playlists", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, extras = listStyle),
                            browsableFolder(NODE_ARTISTS, "Artists", MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS, extras = listStyle)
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

                        parentId == NODE_FAVORITES ->
                            mapTracks(container.plexMediaClient.getFiveStarTracks(server, userSession.clientIdentifier, 30))

                        parentId == NODE_DEEP_CUTS ->
                            mapTracks(container.plexMediaClient.getDeepCutsTracks(server, userSession.clientIdentifier, 30))

                        parentId == NODE_PLAYLISTS ->
                            container.plexMediaClient.getPlaylists(server, userSession.clientIdentifier)
                                .map { pl ->
                                    browsableFolder(
                                        id = "$PREFIX_PLAYLIST${pl.ratingKey}",
                                        title = pl.title,
                                        mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                                        subtitle = "${pl.trackCount} tracks",
                                        artworkUrl = pl.thumbUrl
                                    )
                                }

                        parentId == NODE_ARTISTS ->
                            container.plexMediaClient.getArtists(server, userSession.clientIdentifier, 80)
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
                            mapTracks(container.plexMediaClient.getAlbumTracks(server, userSession.clientIdentifier, albumKey))
                        }

                        parentId.startsWith(PREFIX_PLAYLIST) -> {
                            val plKey = parentId.removePrefix(PREFIX_PLAYLIST)
                            mapTracks(container.plexMediaClient.getPlaylistTracks(server, userSession.clientIdentifier, plKey))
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
                            mapTracks(container.plexMediaClient.startStationOrRadio(server, userSession.clientIdentifier, stationKey))
                        }

                        else -> emptyList()
                    }
                }.getOrDefault(emptyList())

                LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
            }
        }

        // Android Auto Voice Search ("Hey Google, play <query> on Sonica")
        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            val container = (application as SonicaApplication).container
            return serviceScope.future {
                val userSession = container.sessionStore.sessionFlow.first()
                val server = userSession.server
                val prefs = container.sessionStore.playbackPreferencesFlow.first()
                val quality = if (container.motionArtClient.isOnWifi()) prefs.wifiQuality else prefs.cellularQuality

                if (server == null || query.isBlank()) {
                    lastSearchQuery = query
                    lastSearchResults = emptyList()
                    session.notifySearchResultChanged(browser, query, 0, params)
                    return@future LibraryResult.ofVoid(params)
                }

                val (tracks, albums, artists) = runCatching {
                    container.plexMediaClient.searchMusic(server, userSession.clientIdentifier, query)
                }.getOrDefault(Triple(emptyList(), emptyList(), emptyList()))

                val combined = buildList {
                    tracks.forEach { t ->
                        val local = container.offlineDownloadManager.resolveLocalUri(t.ratingKey)
                        val uri = local ?: PlexTranscoder.buildStreamUrl(server, userSession.clientIdentifier, t, quality)
                        add(MediaItemMapper.toMediaItem(t, uri))
                    }
                    albums.forEach { a ->
                        add(browsableFolder("$PREFIX_ALBUM${a.ratingKey}", a.title, MediaMetadata.MEDIA_TYPE_ALBUM, a.artist, a.thumbUrl))
                    }
                    artists.forEach { ar ->
                        add(browsableFolder("$PREFIX_ARTIST${ar.ratingKey}", ar.name, MediaMetadata.MEDIA_TYPE_ARTIST, null, ar.thumbUrl))
                    }
                }
                lastSearchQuery = query
                lastSearchResults = combined
                session.notifySearchResultChanged(browser, query, combined.size, params)
                LibraryResult.ofVoid(params)
            }
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val results = if (query == lastSearchQuery) lastSearchResults else emptyList()
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(results), params))
        }

        private fun browsableFolder(
            id: String,
            title: String,
            mediaType: Int,
            subtitle: String? = null,
            artworkUrl: String? = null,
            extras: Bundle? = null
        ): MediaItem {
            val meta = MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setArtworkUri(artworkUrl?.let(Uri::parse))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(mediaType)
                .apply { if (extras != null) setExtras(extras) }
                .build()
            return MediaItem.Builder()
                .setMediaId(id)
                .setMediaMetadata(meta)
                .build()
        }
    }
}
