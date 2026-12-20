package dev.sonica.app.core.plex

import dev.sonica.app.core.plex.PlexHeaders.addPlexHeaders
import dev.sonica.app.core.plex.model.LyricsDocument
import dev.sonica.app.core.plex.model.MusicAlbum
import dev.sonica.app.core.plex.model.MusicArtist
import dev.sonica.app.core.plex.model.MusicPlaylist
import dev.sonica.app.core.plex.model.MusicSection
import dev.sonica.app.core.plex.model.MusicTrack
import dev.sonica.app.core.plex.model.PlexContainerResponse
import dev.sonica.app.core.plex.model.PlexMetadataDto
import dev.sonica.app.core.plex.model.PlexServerConfig
import dev.sonica.app.core.plex.model.PlexTagItem
import dev.sonica.app.core.plex.model.SonicStation
import dev.sonica.app.core.plex.model.TrackAudioProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder

class PlexMediaClient(
    private val httpClient: OkHttpClient,
    private val json: Json
) {
    private suspend fun getContainer(
        server: PlexServerConfig,
        clientIdentifier: String,
        path: String
    ): PlexContainerResponse = withContext(Dispatchers.IO) {
        val url = "${server.baseUrl.trimEnd('/')}/${path.trimStart('/')}"
        val request = Request.Builder()
            .url(url)
            .get()
            .addPlexHeaders(clientIdentifier, server.accessToken)
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Plex request failed (${response.code}) for $path")
            }
            val body = response.body?.string().orEmpty()
            json.decodeFromString<PlexContainerResponse>(body)
        }
    }

    fun artworkUrl(server: PlexServerConfig, thumbPath: String?, width: Int = 600, height: Int = 600): String? {
        if (thumbPath.isNullOrBlank()) return null
        val encoded = URLEncoder.encode(thumbPath, "UTF-8")
        return "${server.baseUrl.trimEnd('/')}/photo/:/transcode?width=$width&height=$height&minSize=1&upscale=1&url=$encoded&X-Plex-Token=${server.accessToken}"
    }

    fun streamUrl(server: PlexServerConfig, partKey: String): String {
        val cleanBase = server.baseUrl.trimEnd('/')
        val cleanKey = partKey.trimStart('/')
        return "$cleanBase/$cleanKey?X-Plex-Token=${server.accessToken}"
    }

    suspend fun getMusicSections(
        server: PlexServerConfig,
        clientIdentifier: String
    ): List<MusicSection> {
        val res = getContainer(server, clientIdentifier, "/library/sections")
        return res.mediaContainer.directories
            .filter { it.type == "artist" }
            .map { MusicSection(id = it.key, title = it.title, uuid = it.uuid) }
    }

    suspend fun getRecentlyAddedAlbums(
        server: PlexServerConfig,
        clientIdentifier: String,
        limit: Int = 25
    ): List<MusicAlbum> {
        val path = "/library/sections/${server.sectionId}/all?type=9&sort=addedAt:desc&X-Plex-Container-Start=0&X-Plex-Container-Size=$limit"
        return getContainer(server, clientIdentifier, path).mediaContainer.metadata.map { it.toAlbum(server) }
    }

    suspend fun getRecentlyPlayedTracks(
        server: PlexServerConfig,
        clientIdentifier: String,
        limit: Int = 25
    ): List<MusicTrack> {
        val path = "/library/sections/${server.sectionId}/all?type=10&sort=lastViewedAt:desc&X-Plex-Container-Start=0&X-Plex-Container-Size=$limit"
        return getContainer(server, clientIdentifier, path).mediaContainer.metadata.mapNotNull { it.toTrack(server) }
    }

    suspend fun getArtists(
        server: PlexServerConfig,
        clientIdentifier: String,
        limit: Int = 100
    ): List<MusicArtist> {
        val path = "/library/sections/${server.sectionId}/all?type=8&sort=titleSort:asc&X-Plex-Container-Start=0&X-Plex-Container-Size=$limit"
        return getContainer(server, clientIdentifier, path).mediaContainer.metadata.map { it.toArtist(server) }
    }

    suspend fun getAlbums(
        server: PlexServerConfig,
        clientIdentifier: String,
        limit: Int = 100
    ): List<MusicAlbum> {
        val path = "/library/sections/${server.sectionId}/all?type=9&sort=titleSort:asc&X-Plex-Container-Start=0&X-Plex-Container-Size=$limit"
        return getContainer(server, clientIdentifier, path).mediaContainer.metadata.map { it.toAlbum(server) }
    }

    suspend fun getArtistAlbums(
        server: PlexServerConfig,
        clientIdentifier: String,
        artistRatingKey: String
    ): List<MusicAlbum> {
        val path = "/library/metadata/$artistRatingKey/children"
        return getContainer(server, clientIdentifier, path).mediaContainer.metadata.map { it.toAlbum(server) }
    }

    suspend fun getArtistTopTracks(
        server: PlexServerConfig,
        clientIdentifier: String,
        artistRatingKey: String,
        limit: Int = 10
    ): List<MusicTrack> {
        val ranked = runCatching {
            val path = "/library/sections/${server.sectionId}/all?type=10&artist.id=$artistRatingKey&sort=ratingCount:desc&X-Plex-Container-Start=0&X-Plex-Container-Size=$limit"
            getContainer(server, clientIdentifier, path).mediaContainer.metadata.mapNotNull { it.toTrack(server) }
        }.getOrDefault(emptyList())
        if (ranked.isNotEmpty()) return ranked

        return runCatching {
            val leaves = getContainer(server, clientIdentifier, "/library/metadata/$artistRatingKey/allLeaves")
                .mediaContainer.metadata
                .sortedByDescending { it.viewCount ?: 0 }
                .take(limit)
                .mapNotNull { it.toTrack(server) }
            leaves
        }.getOrDefault(emptyList())
    }

    suspend fun getMostPlayedTracks(
        server: PlexServerConfig,
        clientIdentifier: String,
        limit: Int = 20
    ): List<MusicTrack> {
        val path = "/library/sections/${server.sectionId}/all?type=10&sort=viewCount:desc&X-Plex-Container-Start=0&X-Plex-Container-Size=$limit"
        return getContainer(server, clientIdentifier, path).mediaContainer.metadata.mapNotNull { it.toTrack(server) }
    }

    suspend fun getFiveStarTracks(
        server: PlexServerConfig,
        clientIdentifier: String,
        limit: Int = 25
    ): List<MusicTrack> {
        val path = "/library/sections/${server.sectionId}/all?type=10&userRating%3E%3D8&sort=lastViewedAt:desc&X-Plex-Container-Start=0&X-Plex-Container-Size=$limit"
        return getContainer(server, clientIdentifier, path).mediaContainer.metadata.mapNotNull { it.toTrack(server) }
    }

    suspend fun getDeepCutsTracks(
        server: PlexServerConfig,
        clientIdentifier: String,
        limit: Int = 25
    ): List<MusicTrack> {
        val path = "/library/sections/${server.sectionId}/all?type=10&viewCount=0&sort=random&X-Plex-Container-Start=0&X-Plex-Container-Size=$limit"
        return getContainer(server, clientIdentifier, path).mediaContainer.metadata.mapNotNull { it.toTrack(server) }
    }

    suspend fun createPlaylist(
        server: PlexServerConfig,
        clientIdentifier: String,
        title: String,
        trackRatingKeys: List<String>
    ): Boolean = withContext(Dispatchers.IO) {
        if (trackRatingKeys.isEmpty()) return@withContext false
        val joinedKeys = trackRatingKeys.joinToString(",")
        val uri = "server://${server.machineIdentifier}/com.plexapp.plugins.library/library/metadata/$joinedKeys"
        val httpUrl = "${server.baseUrl.trimEnd('/')}/playlists".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("type", "audio")
            ?.addQueryParameter("title", title)
            ?.addQueryParameter("smart", "0")
            ?.addQueryParameter("uri", uri)
            ?.build()
            ?: return@withContext false

        val req = Request.Builder()
            .url(httpUrl)
            .post(FormBody.Builder().build())
            .addPlexHeaders(clientIdentifier, server.accessToken)
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun getTags(
        server: PlexServerConfig,
        clientIdentifier: String,
        tagType: String // "mood", "style", "decade"
    ): List<PlexTagItem> {
        val path = "/library/sections/${server.sectionId}/$tagType?type=10"
        return getContainer(server, clientIdentifier, path).mediaContainer.directories
            .filter { it.key.isNotBlank() && it.title.isNotBlank() }
            .take(24)
            .map { PlexTagItem(id = it.key, title = it.title, filterKey = tagType) }
    }

    suspend fun getTracksByTag(
        server: PlexServerConfig,
        clientIdentifier: String,
        tag: PlexTagItem,
        limit: Int = 40
    ): List<MusicTrack> {
        val path = "/library/sections/${server.sectionId}/all?type=10&${tag.filterKey}=${tag.id}&sort=random&X-Plex-Container-Start=0&X-Plex-Container-Size=$limit"
        return getContainer(server, clientIdentifier, path).mediaContainer.metadata.mapNotNull { it.toTrack(server) }
    }

    /**
     * Fetches Plex audio levels for a track's audio stream (`/library/streams/{id}/levels`)
     * with fallback to `/loudness`, returning normalized waveform bar amplitudes (`0.1..1.0`).
     */
    suspend fun fetchTrackWaveformLevels(
        server: PlexServerConfig,
        clientIdentifier: String,
        audioStreamId: Long?,
        bars: Int = 72
    ): List<Float> = withContext(Dispatchers.IO) {
        if (audioStreamId == null || audioStreamId <= 0L) return@withContext emptyList()
        val base = server.baseUrl.trimEnd('/')

        for (endpoint in listOf("levels", "loudness")) {
            val url = "$base/library/streams/$audioStreamId/$endpoint?subsample=$bars"
            val req = Request.Builder()
                .url(url)
                .get()
                .addPlexHeaders(clientIdentifier, server.accessToken)
                .build()
            val parsed = runCatching {
                httpClient.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use emptyList()
                    val body = res.body?.string().orEmpty()
                    WaveformLevelsParser.parse(body, targetBars = bars)
                }
            }.getOrDefault(emptyList())
            if (parsed.isNotEmpty()) return@withContext parsed
        }
        emptyList()
    }

    suspend fun getAlbumTracks(
        server: PlexServerConfig,
        clientIdentifier: String,
        albumRatingKey: String
    ): List<MusicTrack> {
        val path = "/library/metadata/$albumRatingKey/children"
        return getContainer(server, clientIdentifier, path).mediaContainer.metadata.mapNotNull { it.toTrack(server) }
    }

    suspend fun getPlaylists(
        server: PlexServerConfig,
        clientIdentifier: String
    ): List<MusicPlaylist> {
        val path = "/playlists?playlistType=audio"
        return getContainer(server, clientIdentifier, path).mediaContainer.metadata.map {
            MusicPlaylist(
                ratingKey = it.ratingKey,
                title = it.title,
                thumbUrl = artworkUrl(server, it.thumb),
                trackCount = it.leafCount ?: 0
            )
        }
    }

    suspend fun getPlaylistTracks(
        server: PlexServerConfig,
        clientIdentifier: String,
        playlistRatingKey: String
    ): List<MusicTrack> {
        val path = "/playlists/$playlistRatingKey/items"
        return getContainer(server, clientIdentifier, path).mediaContainer.metadata.mapNotNull { it.toTrack(server) }
    }

    suspend fun searchMusic(
        server: PlexServerConfig,
        clientIdentifier: String,
        query: String
    ): Triple<List<MusicTrack>, List<MusicAlbum>, List<MusicArtist>> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val path = "/hubs/search?query=$encoded&sectionId=${server.sectionId}&limit=15"
        val hubs = getContainer(server, clientIdentifier, path).mediaContainer.hubs
        val tracks = mutableListOf<MusicTrack>()
        val albums = mutableListOf<MusicAlbum>()
        val artists = mutableListOf<MusicArtist>()

        for (hub in hubs) {
            when (hub.type) {
                "track" -> tracks += hub.metadata.mapNotNull { it.toTrack(server) }
                "album" -> albums += hub.metadata.map { it.toAlbum(server) }
                "artist" -> artists += hub.metadata.map { it.toArtist(server) }
            }
        }
        return Triple(tracks, albums, artists)
    }

    // --- Sonic Analysis Endpoints (Plex Pass) ---

    suspend fun getSonicallySimilarTracks(
        server: PlexServerConfig,
        clientIdentifier: String,
        trackRatingKey: String,
        limit: Int = 25,
        maxDistance: Double = 0.50,
        excludeParentId: String? = null,
        excludeGrandparentId: String? = null
    ): List<MusicTrack> {
        val params = buildString {
            append("limit=$limit&maxDistance=$maxDistance")
            if (!excludeParentId.isNullOrBlank()) append("&excludeParentID=$excludeParentId")
            if (!excludeGrandparentId.isNullOrBlank()) append("&excludeGrandparentID=$excludeGrandparentId")
        }
        val path = "/library/metadata/$trackRatingKey/nearest?$params"
        return getContainer(server, clientIdentifier, path).mediaContainer.metadata
            .mapNotNull { it.toTrack(server) }
            .filterNot { it.ratingKey == trackRatingKey }
    }

    /**
     * Plexamp-style multi-stage Sonic Radio resolver with strict artist diversity:
     * 1. Sonic neighbors excluding same artist (`/nearest?excludeGrandparentID=...&maxDistance=0.65`)
     * 2. Wider sonic neighbors excluding same artist (`maxDistance=1.0`)
     * 3. Tracks from sonically similar artists (`/library/metadata/{artistKey}/nearest`)
     * 4. Random library radio fallback (`/library/sections/{id}/all?type=10&sort=random`)
     * Finally interleaves & shuffles across artists so the same artist never repeats back-to-back.
     */
    suspend fun getSonicRadioTracks(
        server: PlexServerConfig,
        clientIdentifier: String,
        seedTrack: MusicTrack,
        limit: Int = 25
    ): List<MusicTrack> {
        val pool = mutableListOf<MusicTrack>()
        val seen = mutableSetOf(seedTrack.ratingKey)

        fun addUnique(items: List<MusicTrack>) {
            for (t in items) {
                if (seen.add(t.ratingKey)) pool += t
            }
        }

        // 1. Sonically similar tracks from OTHER artists
        val tightOtherArtists = runCatching {
            getSonicallySimilarTracks(
                server = server,
                clientIdentifier = clientIdentifier,
                trackRatingKey = seedTrack.ratingKey,
                limit = limit * 2,
                maxDistance = 0.65,
                excludeParentId = seedTrack.albumRatingKey,
                excludeGrandparentId = seedTrack.artistRatingKey
            )
        }.getOrDefault(emptyList())
        addUnique(tightOtherArtists)

        // 2. Wider sonic neighborhood from OTHER artists if pool is still small
        if (pool.size < limit) {
            val wideOtherArtists = runCatching {
                getSonicallySimilarTracks(
                    server = server,
                    clientIdentifier = clientIdentifier,
                    trackRatingKey = seedTrack.ratingKey,
                    limit = limit * 2,
                    maxDistance = 1.0,
                    excludeGrandparentId = seedTrack.artistRatingKey
                )
            }.getOrDefault(emptyList())
            addUnique(wideOtherArtists)
        }

        // 3. Tracks from sonically similar artists
        if (pool.size < limit && !seedTrack.artistRatingKey.isNullOrBlank()) {
            val simArtists = runCatching {
                getSonicallySimilarArtists(
                    server = server,
                    clientIdentifier = clientIdentifier,
                    artistRatingKey = seedTrack.artistRatingKey,
                    limit = 10,
                    maxDistance = 0.90
                )
            }.getOrDefault(emptyList())

            for (artist in simArtists.shuffled().take(8)) {
                val tracks = getArtistTopTracks(server, clientIdentifier, artist.ratingKey, limit = 4)
                addUnique(tracks.shuffled().take(2))
                if (pool.size >= limit * 2) break
            }
        }

        // 4. Random library radio fallback (never lock onto a single artist)
        if (pool.size < limit) {
            val randomLib = runCatching {
                val path = "/library/sections/${server.sectionId}/all?type=10&sort=random&X-Plex-Container-Start=0&X-Plex-Container-Size=${limit * 2}"
                getContainer(server, clientIdentifier, path).mediaContainer.metadata
                    .mapNotNull { it.toTrack(server) }
                    .filterNot { it.artistRatingKey == seedTrack.artistRatingKey }
            }.getOrDefault(emptyList())
            addUnique(randomLib)
        }

        return diversifyAndShuffleByArtist(
            tracks = pool,
            seedArtistKey = seedTrack.artistRatingKey,
            limit = limit
        )
    }

    companion object {
        /**
         * Shuffles tracks and interleaves by artist (round-robin) so Radio never plays
         * back-to-back tracks from the same artist when multiple artists are available.
         */
        fun diversifyAndShuffleByArtist(
            tracks: List<MusicTrack>,
            seedArtistKey: String?,
            limit: Int
        ): List<MusicTrack> {
            if (tracks.isEmpty()) return emptyList()
            val byArtist = tracks
                .groupBy { it.artistRatingKey ?: it.artist.lowercase() }
                .mapValues { (_, list) -> list.shuffled().toMutableList() }
                .toMutableMap()

            // Deprioritize seed artist to the back if present
            val artistOrder = byArtist.keys
                .shuffled()
                .sortedBy { if (seedArtistKey != null && it == seedArtistKey) 1 else 0 }
                .toMutableList()

            val result = mutableListOf<MusicTrack>()
            while (result.size < limit && artistOrder.isNotEmpty()) {
                val iter = artistOrder.iterator()
                while (iter.hasNext() && result.size < limit) {
                    val artistKey = iter.next()
                    val bucket = byArtist[artistKey]
                    if (bucket.isNullOrEmpty()) {
                        iter.remove()
                    } else {
                        result += bucket.removeAt(0)
                        if (bucket.isEmpty()) iter.remove()
                    }
                }
            }
            return result
        }
    }

    suspend fun getSonicallySimilarAlbums(
        server: PlexServerConfig,
        clientIdentifier: String,
        albumRatingKey: String,
        limit: Int = 15,
        maxDistance: Double = 0.35
    ): List<MusicAlbum> {
        val path = "/library/metadata/$albumRatingKey/nearest?limit=$limit&maxDistance=$maxDistance"
        return getContainer(server, clientIdentifier, path).mediaContainer.metadata.map { it.toAlbum(server) }
    }

    suspend fun getSonicallySimilarArtists(
        server: PlexServerConfig,
        clientIdentifier: String,
        artistRatingKey: String,
        limit: Int = 15,
        maxDistance: Double = 0.40
    ): List<MusicArtist> {
        val path = "/library/metadata/$artistRatingKey/nearest?limit=$limit&maxDistance=$maxDistance"
        return getContainer(server, clientIdentifier, path).mediaContainer.metadata.map { it.toArtist(server) }
    }

    /**
     * Plexamp's Sonic Adventure: computes the smoothest stepping-stone path between two tracks
     * in Plex's high-dimensional sonic embedding space.
     */
    suspend fun computeSonicPath(
        server: PlexServerConfig,
        clientIdentifier: String,
        startTrackKey: String,
        endTrackKey: String
    ): List<MusicTrack> {
        val path = "/library/sections/${server.sectionId}/computePath?startID=$startTrackKey&endID=$endTrackKey"
        return getContainer(server, clientIdentifier, path).mediaContainer.metadata.mapNotNull { it.toTrack(server) }
    }

    /**
     * Chains 2+ waypoint tracks into a continuous multi-stop Sonic Adventure.
     */
    suspend fun computeMultiStopSonicAdventure(
        server: PlexServerConfig,
        clientIdentifier: String,
        waypointTrackKeys: List<String>
    ): List<MusicTrack> {
        if (waypointTrackKeys.size < 2) return emptyList()
        val combined = mutableListOf<MusicTrack>()
        for (i in 0 until waypointTrackKeys.lastIndex) {
            val leg = computeSonicPath(
                server = server,
                clientIdentifier = clientIdentifier,
                startTrackKey = waypointTrackKeys[i],
                endTrackKey = waypointTrackKeys[i + 1]
            )
            if (combined.isNotEmpty() && leg.isNotEmpty() && combined.last().ratingKey == leg.first().ratingKey) {
                combined.addAll(leg.drop(1))
            } else {
                combined.addAll(leg)
            }
        }
        return combined
    }

    /**
     * Multi-seed Sonic Mix Builder: queries `/nearest` for each seed track concurrently,
     * deduplicates, and interleaves tracks ordered by sonic distance.
     */
    suspend fun buildSonicMix(
        server: PlexServerConfig,
        clientIdentifier: String,
        seedTrackKeys: List<String>,
        limitPerSeed: Int = 15,
        maxDistance: Double = 0.35
    ): List<MusicTrack> = coroutineScope {
        if (seedTrackKeys.isEmpty()) return@coroutineScope emptyList()
        val neighborhoods = seedTrackKeys.map { seedKey ->
            async {
                runCatching {
                    getSonicallySimilarTracks(
                        server = server,
                        clientIdentifier = clientIdentifier,
                        trackRatingKey = seedKey,
                        limit = limitPerSeed,
                        maxDistance = maxDistance
                    )
                }.getOrDefault(emptyList())
            }
        }.awaitAll()

        val seen = mutableSetOf<String>()
        val result = mutableListOf<MusicTrack>()
        val maxLen = neighborhoods.maxOfOrNull { it.size } ?: 0
        for (idx in 0 until maxLen) {
            for (list in neighborhoods) {
                val candidate = list.getOrNull(idx) ?: continue
                if (seen.add(candidate.ratingKey)) {
                    result.add(candidate)
                }
            }
        }
        result
    }

    suspend fun getStations(
        server: PlexServerConfig,
        clientIdentifier: String
    ): List<SonicStation> {
        val path = "/library/sections/${server.sectionId}/stations"
        val container = getContainer(server, clientIdentifier, path).mediaContainer
        val fromMetadata = container.metadata.map {
            SonicStation(
                key = it.key,
                title = it.title,
                type = it.type,
                thumbUrl = artworkUrl(server, it.thumb)
            )
        }
        if (fromMetadata.isNotEmpty()) return fromMetadata
        return container.directories.map {
            SonicStation(
                key = it.key,
                title = it.title,
                type = it.type,
                thumbUrl = artworkUrl(server, it.thumb)
            )
        }
    }

    suspend fun startStationOrRadio(
        server: PlexServerConfig,
        clientIdentifier: String,
        keyOrUri: String,
        degreesOfSeparation: Int = 2
    ): List<MusicTrack> = withContext(Dispatchers.IO) {
        val uri = if (keyOrUri.startsWith("server://")) {
            keyOrUri
        } else {
            "server://${server.machineIdentifier}/com.plexapp.plugins.library$keyOrUri"
        }

        val httpUrl = "${server.baseUrl.trimEnd('/')}/playQueues".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("type", "audio")
            ?.addQueryParameter("uri", uri)
            ?.addQueryParameter("continuous", "1")
            ?.addQueryParameter("repeat", "0")
            ?.addQueryParameter("own", "1")
            ?.addQueryParameter("degreesOfSeparation", degreesOfSeparation.toString())
            ?.build()
            ?: throw IOException("Invalid server URL")

        val request = Request.Builder()
            .url(httpUrl)
            .post(FormBody.Builder().build())
            .addPlexHeaders(clientIdentifier, server.accessToken)
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Failed to start radio playQueue (${response.code})")
            }
            val body = response.body?.string().orEmpty()
            json.decodeFromString<PlexContainerResponse>(body)
                .mediaContainer
                .metadata
                .mapNotNull { it.toTrack(server) }
        }
    }

    // --- Lyrics (Plex Pass LyricFind & Local .lrc/.txt) ---

    suspend fun fetchTrackLyrics(
        server: PlexServerConfig,
        clientIdentifier: String,
        track: MusicTrack
    ): LyricsDocument? = withContext(Dispatchers.IO) {
        // If stream key wasn't populated in list response, fetch full track metadata first.
        var lyricsKey = track.lyricsStreamKey
        var lyricsFormat = track.lyricsFormat

        if (lyricsKey == null) {
            val detail = runCatching {
                getContainer(server, clientIdentifier, "/library/metadata/${track.ratingKey}")
            }.getOrNull()
            val stream = detail?.mediaContainer?.metadata?.firstOrNull()
                ?.media?.firstOrNull()
                ?.parts?.firstOrNull()
                ?.streams?.firstOrNull { it.streamType == 4 }
            lyricsKey = stream?.key
            lyricsFormat = stream?.format ?: stream?.codec
        }

        val key = lyricsKey ?: return@withContext null
        val url = "${server.baseUrl.trimEnd('/')}/${key.trimStart('/')}"
        val request = Request.Builder()
            .url(url)
            .get()
            .addPlexHeaders(clientIdentifier, server.accessToken)
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val raw = response.body?.string().orEmpty()
                if (raw.isBlank()) return@use null
                val isPlainText = lyricsFormat.equals("txt", ignoreCase = true)
                LrcParser.parse(raw, forcePlainText = isPlainText)
            }
        }.getOrNull()
    }

    // --- Timeline, Scrobbling & Rating ---

    suspend fun updateTimeline(
        server: PlexServerConfig,
        clientIdentifier: String,
        ratingKey: String,
        state: String, // playing, paused, stopped
        timeMs: Long,
        durationMs: Long
    ) = withContext(Dispatchers.IO) {
        val url = "${server.baseUrl.trimEnd('/')}/:/timeline" +
            "?ratingKey=$ratingKey" +
            "&key=/library/metadata/$ratingKey" +
            "&state=$state" +
            "&time=$timeMs" +
            "&duration=$durationMs"
        runCatching {
            val req = Request.Builder()
                .url(url)
                .get()
                .addPlexHeaders(clientIdentifier, server.accessToken)
                .build()
            httpClient.newCall(req).execute().close()
        }
    }

    suspend fun rateTrack(
        server: PlexServerConfig,
        clientIdentifier: String,
        ratingKey: String,
        rating: Float // 0..10 (Plex uses 2 per star)
    ) = withContext(Dispatchers.IO) {
        val url = "${server.baseUrl.trimEnd('/')}/:/rate?identifier=com.plexapp.plugins.library&key=$ratingKey&rating=$rating"
        runCatching {
            val req = Request.Builder()
                .url(url)
                .get()
                .addPlexHeaders(clientIdentifier, server.accessToken)
                .build()
            httpClient.newCall(req).execute().close()
        }
    }

    // --- DTO Mapping ---

    private fun PlexMetadataDto.toTrack(server: PlexServerConfig): MusicTrack? {
        val firstMedia = media.firstOrNull() ?: return null
        val firstPart = firstMedia.parts.firstOrNull() ?: return null
        if (firstPart.key.isBlank()) return null

        val audioStream = firstPart.streams.firstOrNull { it.streamType == 2 }
        val lyricsStream = firstPart.streams.firstOrNull { it.streamType == 4 }

        val profile = TrackAudioProfile(
            audioStreamId = audioStream?.id?.takeIf { it > 0L },
            gainDb = audioStream?.gain?.toFloatOrNull(),
            albumGainDb = audioStream?.albumGain?.toFloatOrNull(),
            peak = audioStream?.peak?.toFloatOrNull(),
            albumPeak = audioStream?.albumPeak?.toFloatOrNull(),
            loudnessLufs = audioStream?.loudness?.toFloatOrNull(),
            startRamp = RampParser.parse(audioStream?.startRamp),
            endRamp = RampParser.parse(audioStream?.endRamp),
            codec = audioStream?.codec ?: firstMedia.audioCodec,
            bitrateKbps = audioStream?.bitrate ?: firstMedia.bitrate,
            samplingRateHz = audioStream?.samplingRate,
            bitDepth = audioStream?.bitDepth
        )

        val bestThumb = thumb ?: parentThumb ?: grandparentThumb
        return MusicTrack(
            ratingKey = ratingKey,
            title = title,
            artist = originalTitle?.takeIf { it.isNotBlank() } ?: grandparentTitle.orEmpty(),
            album = parentTitle.orEmpty(),
            albumRatingKey = parentRatingKey,
            artistRatingKey = grandparentRatingKey,
            trackNumber = index ?: 0,
            discNumber = parentIndex ?: 1,
            durationMs = duration ?: firstMedia.duration ?: 0L,
            year = year,
            thumbUrl = artworkUrl(server, bestThumb, 800, 800),
            streamUrl = streamUrl(server, firstPart.key),
            lyricsStreamKey = lyricsStream?.key,
            lyricsFormat = lyricsStream?.format ?: lyricsStream?.codec,
            userRating = userRating,
            sonicDistance = distance,
            audioProfile = profile
        )
    }

    private fun PlexMetadataDto.toAlbum(server: PlexServerConfig): MusicAlbum {
        return MusicAlbum(
            ratingKey = ratingKey,
            title = title,
            artist = parentTitle.orEmpty(),
            artistRatingKey = parentRatingKey,
            year = year,
            thumbUrl = artworkUrl(server, thumb ?: parentThumb, 600, 600),
            trackCount = leafCount ?: 0,
            sonicDistance = distance
        )
    }

    private fun PlexMetadataDto.toArtist(server: PlexServerConfig): MusicArtist {
        return MusicArtist(
            ratingKey = ratingKey,
            name = title,
            thumbUrl = artworkUrl(server, thumb, 500, 500),
            summary = summary,
            sonicDistance = distance
        )
    }
}
