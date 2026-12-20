package dev.sonica.app

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import dev.sonica.app.core.artwork.AppleMusicMotionClient
import dev.sonica.app.core.artwork.MotionArtworkCacheDb
import dev.sonica.app.core.audio.GuestDjEngine
import dev.sonica.app.core.audio.PlaybackController
import dev.sonica.app.core.data.SessionStore
import dev.sonica.app.core.offline.OfflineDownloadManager
import dev.sonica.app.core.plex.PlexAuthClient
import dev.sonica.app.core.plex.PlexMediaClient
import dev.sonica.app.core.scrobble.ListenBrainzClient
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    val imageLoader: ImageLoader = ImageLoader.Builder(appContext)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient }))
        }
        .build()

    val sessionStore = SessionStore(appContext)
    val plexAuthClient = PlexAuthClient(okHttpClient, json)
    val plexMediaClient = PlexMediaClient(okHttpClient, json)
    val listenBrainzClient = ListenBrainzClient(okHttpClient, json)
    val guestDjEngine = GuestDjEngine(plexMediaClient)
    val offlineDownloadManager = OfflineDownloadManager(appContext, okHttpClient)

    private val motionCacheDb = MotionArtworkCacheDb(appContext)
    val motionArtClient = AppleMusicMotionClient(appContext, okHttpClient, json, motionCacheDb)

    val playbackController = PlaybackController(
        context = appContext,
        httpClient = okHttpClient,
        sessionStore = sessionStore,
        offlineDownloadManager = offlineDownloadManager,
        motionArtClient = motionArtClient
    )
}

class SonicaApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
