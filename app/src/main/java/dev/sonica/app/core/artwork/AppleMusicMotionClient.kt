package dev.sonica.app.core.artwork

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

@Serializable
private data class ItunesSearchResponse(
    val resultCount: Int = 0,
    val results: List<ItunesAlbumResult> = emptyList()
)

@Serializable
private data class ItunesAlbumResult(
    val collectionId: Long = 0L,
    val artistName: String = "",
    val collectionName: String = "",
    val country: String = "USA"
)

/**
 * Resolves Apple Music animated album covers (`editorialVideo`: `motionDetailSquare` & `motionDetailTall`)
 * by matching Plex artist/album metadata via iTunes Search and querying Apple Music's public catalog API.
 * Results (including misses) are cached in SQLite to avoid redundant network requests.
 */
class AppleMusicMotionClient(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val json: Json,
    private val cacheDb: MotionArtworkCacheDb
) {
    companion object {
        private val HIT_TTL_MS = TimeUnit.DAYS.toMillis(14)
        private val MISS_TTL_MS = TimeUnit.DAYS.toMillis(3)
        private val SCRIPT_SRC_REGEX = Regex("""(/assets/index[^"']+\.js)""")
        private val JWT_REGEX = Regex("""eyJ[a-zA-Z0-9_-]{20,}\.[a-zA-Z0-9_-]{20,}\.[a-zA-Z0-9_-]{20,}""")
    }

    private val tokenMutex = Mutex()
    @Volatile
    private var cachedWebToken: String? = null

    fun isOnWifi(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    suspend fun resolveMotionArtwork(
        artist: String,
        album: String,
        wifiOnly: Boolean
    ): MotionArtworkUrls = withContext(Dispatchers.IO) {
        if (album.isBlank()) return@withContext MotionArtworkUrls(null, null)

        val cacheKey = "${AlbumMatcher.normalize(artist)}::${AlbumMatcher.normalize(album)}"
        val now = System.currentTimeMillis()
        cacheDb.get(cacheKey)?.let { cached ->
            val ttl = if (cached.urls.hasAny) HIT_TTL_MS else MISS_TTL_MS
            if (now - cached.fetchedAtMs < ttl) {
                return@withContext cached.urls
            }
        }

        if (wifiOnly && !isOnWifi()) {
            return@withContext MotionArtworkUrls(null, null)
        }

        var shouldCache = true
        val resolved = runCatching {
            val match = findBestItunesAlbum(artist, album) ?: return@runCatching MotionArtworkUrls(null, null)
            val storefront = mapCountryToStorefront(match.country)
            val token = getOrFetchWebToken(forceRefresh = false)
            if (token == null) {
                shouldCache = false
                return@runCatching MotionArtworkUrls(null, null)
            }
            fetchEditorialVideo(storefront, match.collectionId)
        }.onFailure {
            shouldCache = false
        }.getOrDefault(MotionArtworkUrls(null, null))

        if (shouldCache) {
            cacheDb.put(cacheKey, resolved, now)
        }
        resolved
    }

    private fun findBestItunesAlbum(artist: String, album: String): ItunesAlbumResult? {
        val query = URLEncoder.encode("$artist $album".trim(), "UTF-8")
        val url = "https://itunes.apple.com/search?term=$query&entity=album&limit=8"
        val request = Request.Builder().url(url).get().build()

        val body = httpClient.newCall(request).execute().use { res ->
            if (!res.isSuccessful) return null
            res.body?.string().orEmpty()
        }
        val parsed = json.decodeFromString<ItunesSearchResponse>(body)
        return parsed.results
            .map { candidate ->
                candidate to AlbumMatcher.scoreMatch(
                    targetArtist = artist,
                    targetAlbum = album,
                    candidateArtist = candidate.artistName,
                    candidateAlbum = candidate.collectionName
                )
            }
            .filter { (_, score) -> score >= 0.62 }
            .maxByOrNull { (_, score) -> score }
            ?.first
    }

    private suspend fun fetchEditorialVideo(storefront: String, collectionId: Long): MotionArtworkUrls {
        val token = getOrFetchWebToken(forceRefresh = false) ?: return MotionArtworkUrls(null, null)
        val firstAttempt = queryAmpApi(storefront, collectionId, token)
        if (firstAttempt.second == 401 || firstAttempt.second == 403) {
            val refreshed = getOrFetchWebToken(forceRefresh = true) ?: return MotionArtworkUrls(null, null)
            return queryAmpApi(storefront, collectionId, refreshed).first
        }
        return firstAttempt.first
    }

    private fun queryAmpApi(
        storefront: String,
        collectionId: Long,
        bearerToken: String
    ): Pair<MotionArtworkUrls, Int> {
        val url = "https://amp-api.music.apple.com/v1/catalog/$storefront/albums/$collectionId?extend=editorialVideo"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $bearerToken")
            .header("Origin", "https://music.apple.com")
            .header("Referer", "https://music.apple.com/")
            .get()
            .build()

        return httpClient.newCall(request).execute().use { res ->
            if (!res.isSuccessful) {
                return@use MotionArtworkUrls(null, null) to res.code
            }
            val raw = res.body?.string().orEmpty()
            val root = json.parseToJsonElement(raw).jsonObject
            val data = root["data"]?.jsonArray?.firstOrNull()?.jsonObject
            val attrs = data?.get("attributes")?.jsonObject
            val editorial = attrs?.get("editorialVideo")?.jsonObject

            val square = editorial?.get("motionDetailSquare")?.jsonObject?.get("video")?.jsonPrimitive?.content
                ?: editorial?.get("motionSquareVideo1x1")?.jsonObject?.get("video")?.jsonPrimitive?.content
            val tall = editorial?.get("motionDetailTall")?.jsonObject?.get("video")?.jsonPrimitive?.content
                ?: editorial?.get("motionTallVideo3x4")?.jsonObject?.get("video")?.jsonPrimitive?.content

            MotionArtworkUrls(squareHlsUrl = square, tallHlsUrl = tall) to res.code
        }
    }

    private suspend fun getOrFetchWebToken(forceRefresh: Boolean): String? = tokenMutex.withLock {
        if (!forceRefresh && !cachedWebToken.isNullOrBlank()) {
            return@withLock cachedWebToken
        }
        val htmlReq = Request.Builder()
            .url("https://music.apple.com/us/browse")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 17) AppleWebKit/537.36 Chrome/135.0 Mobile Safari/537.36")
            .get()
            .build()

        val html = runCatching {
            httpClient.newCall(htmlReq).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" }
        }.getOrDefault("")

        val scriptPath = SCRIPT_SRC_REGEX.find(html)?.groupValues?.getOrNull(1) ?: return@withLock null
        val jsUrl = if (scriptPath.startsWith("http")) scriptPath else "https://music.apple.com$scriptPath"
        val jsReq = Request.Builder()
            .url(jsUrl)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 17) AppleWebKit/537.36 Chrome/135.0 Mobile Safari/537.36")
            .get()
            .build()

        val js = runCatching {
            httpClient.newCall(jsReq).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" }
        }.getOrDefault("")

        val token = JWT_REGEX.find(js)?.value
        cachedWebToken = token
        token
    }

    private fun mapCountryToStorefront(country: String): String {
        return when (country.uppercase()) {
            "USA", "US" -> "us"
            "GBR", "GB", "UK" -> "gb"
            "CAN", "CA" -> "ca"
            "AUS", "AU" -> "au"
            "DEU", "DE" -> "de"
            "FRA", "FR" -> "fr"
            "JPN", "JP" -> "jp"
            else -> "us"
        }
    }
}
