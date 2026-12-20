package dev.sonica.app.core.plex

import dev.sonica.app.core.plex.PlexHeaders.addPlexHeaders
import dev.sonica.app.core.plex.model.PlexConnection
import dev.sonica.app.core.plex.model.PlexPinResponse
import dev.sonica.app.core.plex.model.PlexResource
import dev.sonica.app.core.plex.model.PlexUserResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class PlexAuthClient(
    private val httpClient: OkHttpClient,
    private val json: Json
) {
    suspend fun createPin(clientIdentifier: String): PlexPinResponse = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://plex.tv/api/v2/pins?strong=true")
            .post(FormBody.Builder().build())
            .addPlexHeaders(clientIdentifier)
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Failed to create Plex PIN (${response.code})")
            }
            val body = response.body?.string().orEmpty()
            json.decodeFromString<PlexPinResponse>(body)
        }
    }

    fun buildAuthUrl(clientIdentifier: String, pinCode: String): String {
        val product = URLEncoder.encode(PlexHeaders.PRODUCT, "UTF-8")
        val clientId = URLEncoder.encode(clientIdentifier, "UTF-8")
        val code = URLEncoder.encode(pinCode, "UTF-8")
        return "https://app.plex.tv/auth#?clientID=$clientId&code=$code&context%5Bdevice%5D%5Bproduct%5D=$product"
    }

    suspend fun pollPin(clientIdentifier: String, pinId: Long): PlexPinResponse =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("https://plex.tv/api/v2/pins/$pinId")
                .get()
                .addPlexHeaders(clientIdentifier)
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Failed to poll Plex PIN (${response.code})")
                }
                val body = response.body?.string().orEmpty()
                json.decodeFromString<PlexPinResponse>(body)
            }
        }

    suspend fun fetchUser(clientIdentifier: String, authToken: String): PlexUserResponse =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("https://plex.tv/api/v2/user")
                .get()
                .addPlexHeaders(clientIdentifier, authToken)
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Failed to fetch Plex user (${response.code})")
                }
                val body = response.body?.string().orEmpty()
                json.decodeFromString<PlexUserResponse>(body)
            }
        }

    suspend fun fetchServers(clientIdentifier: String, authToken: String): List<PlexResource> =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("https://plex.tv/api/v2/resources?includeHttps=1&includeRelay=1")
                .get()
                .addPlexHeaders(clientIdentifier, authToken)
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Failed to fetch Plex servers (${response.code})")
                }
                val body = response.body?.string().orEmpty()
                json.decodeFromString<List<PlexResource>>(body)
                    .filter { it.provides.contains("server", ignoreCase = true) }
            }
        }

    /**
     * Probes all connections of a Plex Media Server concurrently and returns the best reachable URI.
     * Preference order: local LAN -> direct remote -> relay.
     */
    suspend fun selectBestConnection(
        resource: PlexResource,
        clientIdentifier: String,
        fallbackToken: String
    ): String? = coroutineScope {
        val token = resource.accessToken ?: fallbackToken
        val probeClient = httpClient.newBuilder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .build()

        val sorted = resource.connections.sortedWith(
            compareBy<PlexConnection> { it.relay }
                .thenByDescending { it.local }
                .thenByDescending { it.protocol == "https" }
        )

        val results = sorted.map { conn ->
            async(Dispatchers.IO) {
                val ok = runCatching {
                    val req = Request.Builder()
                        .url("${conn.uri.trimEnd('/')}/identity")
                        .get()
                        .addPlexHeaders(clientIdentifier, token)
                        .build()
                    probeClient.newCall(req).execute().use { it.isSuccessful }
                }.getOrDefault(false)
                if (ok) conn else null
            }
        }.awaitAll().filterNotNull()

        results.firstOrNull()?.uri?.trimEnd('/')
            ?: sorted.firstOrNull()?.uri?.trimEnd('/')
    }
}
