package dev.sonica.app.core.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.sonica.app.core.plex.StreamQuality
import dev.sonica.app.core.plex.model.PlexServerConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "sonica_prefs")

enum class LoudnessMode {
    TRACK, ALBUM, OFF
}

enum class AppTheme(val label: String, val subtitle: String) {
    PLEXAMP_DARK("Plexamp 5.0 Dark", "Obsidian glass with Plex Gold accents"),
    OLED_BLACK("High Contrast OLED", "Pure black surfaces with crisp borders"),
    MOONLIGHT("Moonlight", "Deep midnight indigo with lunar blue accents"),
    BUBBLE_GUM("Bubble Gum", "Velvet plum with vibrant pink accents"),
    SUNSET("Sunset", "Warm charcoal with coral-amber accents")
}

enum class GuestDjMode(val label: String, val subtitle: String) {
    OFF("Off", "Play queue as-is"),
    STRETCH("DJ Stretch", "Sonic Adventure bridges between every pair of tracks"),
    FREEZE("DJ Freeze", "Locks onto the current track's sonic vibe endlessly"),
    DOPPELGANGER("DJ Doppelgänger", "Follows each track with a sonically similar track by another artist"),
    TWOFER("DJ Twofer", "Plays a second popular track from the same artist after each song"),
    GROUPIE("DJ Groupie", "Follows each track with a track from a sonically similar artist"),
    SIDEKICK("DJ Sidekick", "Follows each track with a song from a sonically similar album"),
    CONTENDER("DJ Contender", "Interleaves top tracks from artists in your sonic neighborhood"),
    GEMINI("DJ Gemini", "Pairs each track with a close sonic twin from a different album")
}

data class UserSession(
    val clientIdentifier: String = "",
    val authToken: String? = null,
    val username: String? = null,
    val userThumb: String? = null,
    val hasPlexPass: Boolean = false,
    val server: PlexServerConfig? = null
)

data class PlaybackPreferences(
    val loudnessMode: LoudnessMode = LoudnessMode.TRACK,
    val sweetFadesEnabled: Boolean = true,
    val animatedArtEnabled: Boolean = true,
    val animatedArtWifiOnly: Boolean = false,
    val wifiQuality: StreamQuality = StreamQuality.MAXIMUM,
    val cellularQuality: StreamQuality = StreamQuality.OPUS_128,
    val downloadQuality: StreamQuality = StreamQuality.MP3_192,
    val precacheTrackCount: Int = 3,
    val guestDjMode: GuestDjMode = GuestDjMode.OFF,
    val eqEnabled: Boolean = false,
    val eqPreampDb: Float = 0f,
    val eqPresetName: String = "Flat",
    val eqBandGainsDb: List<Float> = List(10) { 0f },
    val appTheme: AppTheme = AppTheme.PLEXAMP_DARK,
    val playbackSpeed: Float = 1.0f,
    val listenBrainzToken: String = ""
)

class SessionStore(private val context: Context) {

    private object Keys {
        val CLIENT_ID = stringPreferencesKey("client_id")
        val AUTH_TOKEN = stringPreferencesKey("auth_token")
        val USERNAME = stringPreferencesKey("username")
        val USER_THUMB = stringPreferencesKey("user_thumb")
        val HAS_PLEX_PASS = booleanPreferencesKey("has_plex_pass")

        val SERVER_NAME = stringPreferencesKey("server_name")
        val SERVER_MACHINE_ID = stringPreferencesKey("server_machine_id")
        val SERVER_BASE_URL = stringPreferencesKey("server_base_url")
        val SERVER_ACCESS_TOKEN = stringPreferencesKey("server_access_token")
        val SERVER_SECTION_ID = stringPreferencesKey("server_section_id")
        val SERVER_SECTION_TITLE = stringPreferencesKey("server_section_title")

        val LOUDNESS_MODE = stringPreferencesKey("loudness_mode")
        val SWEET_FADES_ENABLED = booleanPreferencesKey("sweet_fades_enabled")
        val ANIMATED_ART_ENABLED = booleanPreferencesKey("animated_art_enabled")
        val ANIMATED_ART_WIFI_ONLY = booleanPreferencesKey("animated_art_wifi_only")
        val WIFI_QUALITY = stringPreferencesKey("wifi_quality")
        val CELLULAR_QUALITY = stringPreferencesKey("cellular_quality")
        val DOWNLOAD_QUALITY = stringPreferencesKey("download_quality")
        val PRECACHE_COUNT = intPreferencesKey("precache_count")
        val GUEST_DJ_MODE = stringPreferencesKey("guest_dj_mode")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_PREAMP_DB = floatPreferencesKey("eq_preamp_db")
        val EQ_PRESET_NAME = stringPreferencesKey("eq_preset_name")
        val EQ_BANDS_CSV = stringPreferencesKey("eq_bands_csv")
        val APP_THEME = stringPreferencesKey("app_theme")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val LISTENBRAINZ_TOKEN = stringPreferencesKey("listenbrainz_token")
    }

    val sessionFlow: Flow<UserSession> = context.dataStore.data.map { prefs ->
        val serverName = prefs[Keys.SERVER_NAME]
        val serverMachineId = prefs[Keys.SERVER_MACHINE_ID]
        val serverBaseUrl = prefs[Keys.SERVER_BASE_URL]
        val serverToken = prefs[Keys.SERVER_ACCESS_TOKEN]
        val server = if (serverName != null && serverMachineId != null && serverBaseUrl != null && serverToken != null) {
            PlexServerConfig(
                name = serverName,
                machineIdentifier = serverMachineId,
                baseUrl = serverBaseUrl,
                accessToken = serverToken,
                sectionId = prefs[Keys.SERVER_SECTION_ID].orEmpty(),
                sectionTitle = prefs[Keys.SERVER_SECTION_TITLE] ?: "Music"
            )
        } else {
            null
        }

        UserSession(
            clientIdentifier = prefs[Keys.CLIENT_ID].orEmpty(),
            authToken = prefs[Keys.AUTH_TOKEN],
            username = prefs[Keys.USERNAME],
            userThumb = prefs[Keys.USER_THUMB],
            hasPlexPass = prefs[Keys.HAS_PLEX_PASS] ?: false,
            server = server
        )
    }

    val playbackPreferencesFlow: Flow<PlaybackPreferences> = context.dataStore.data.map { prefs ->
        val mode = prefs[Keys.LOUDNESS_MODE]?.let { runCatching { LoudnessMode.valueOf(it) }.getOrNull() }
            ?: LoudnessMode.TRACK
        val wifiQ = prefs[Keys.WIFI_QUALITY]?.let { runCatching { StreamQuality.valueOf(it) }.getOrNull() }
            ?: StreamQuality.MAXIMUM
        val cellQ = prefs[Keys.CELLULAR_QUALITY]?.let { runCatching { StreamQuality.valueOf(it) }.getOrNull() }
            ?: StreamQuality.OPUS_128
        val dlQ = prefs[Keys.DOWNLOAD_QUALITY]?.let { runCatching { StreamQuality.valueOf(it) }.getOrNull() }
            ?: StreamQuality.MP3_192
        val dj = prefs[Keys.GUEST_DJ_MODE]?.let { runCatching { GuestDjMode.valueOf(it) }.getOrNull() }
            ?: GuestDjMode.OFF
        val bands = prefs[Keys.EQ_BANDS_CSV]
            ?.split(',')
            ?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == 10 }
            ?: List(10) { 0f }
        val theme = prefs[Keys.APP_THEME]?.let { runCatching { AppTheme.valueOf(it) }.getOrNull() }
            ?: AppTheme.PLEXAMP_DARK

        PlaybackPreferences(
            loudnessMode = mode,
            sweetFadesEnabled = prefs[Keys.SWEET_FADES_ENABLED] ?: true,
            animatedArtEnabled = prefs[Keys.ANIMATED_ART_ENABLED] ?: true,
            animatedArtWifiOnly = prefs[Keys.ANIMATED_ART_WIFI_ONLY] ?: false,
            wifiQuality = wifiQ,
            cellularQuality = cellQ,
            downloadQuality = dlQ,
            precacheTrackCount = prefs[Keys.PRECACHE_COUNT] ?: 3,
            guestDjMode = dj,
            eqEnabled = prefs[Keys.EQ_ENABLED] ?: false,
            eqPreampDb = prefs[Keys.EQ_PREAMP_DB] ?: 0f,
            eqPresetName = prefs[Keys.EQ_PRESET_NAME] ?: "Flat",
            eqBandGainsDb = bands,
            appTheme = theme,
            playbackSpeed = prefs[Keys.PLAYBACK_SPEED] ?: 1.0f,
            listenBrainzToken = prefs[Keys.LISTENBRAINZ_TOKEN].orEmpty()
        )
    }

    suspend fun getOrCreateClientId(): String {
        val current = context.dataStore.data.first()[Keys.CLIENT_ID]
        if (!current.isNullOrBlank()) return current
        val created = "sonica-${UUID.randomUUID()}"
        context.dataStore.edit { it[Keys.CLIENT_ID] = created }
        return created
    }

    suspend fun saveAuth(
        token: String,
        username: String,
        userThumb: String?,
        hasPlexPass: Boolean
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.AUTH_TOKEN] = token
            prefs[Keys.USERNAME] = username
            if (userThumb != null) prefs[Keys.USER_THUMB] = userThumb else prefs.remove(Keys.USER_THUMB)
            prefs[Keys.HAS_PLEX_PASS] = hasPlexPass
        }
    }

    suspend fun saveServer(config: PlexServerConfig) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SERVER_NAME] = config.name
            prefs[Keys.SERVER_MACHINE_ID] = config.machineIdentifier
            prefs[Keys.SERVER_BASE_URL] = config.baseUrl
            prefs[Keys.SERVER_ACCESS_TOKEN] = config.accessToken
            prefs[Keys.SERVER_SECTION_ID] = config.sectionId
            prefs[Keys.SERVER_SECTION_TITLE] = config.sectionTitle
        }
    }

    suspend fun updatePlaybackPreferences(transform: (PlaybackPreferences) -> PlaybackPreferences) {
        val updated = transform(playbackPreferencesFlow.first())
        context.dataStore.edit { prefs ->
            prefs[Keys.LOUDNESS_MODE] = updated.loudnessMode.name
            prefs[Keys.SWEET_FADES_ENABLED] = updated.sweetFadesEnabled
            prefs[Keys.ANIMATED_ART_ENABLED] = updated.animatedArtEnabled
            prefs[Keys.ANIMATED_ART_WIFI_ONLY] = updated.animatedArtWifiOnly
            prefs[Keys.WIFI_QUALITY] = updated.wifiQuality.name
            prefs[Keys.CELLULAR_QUALITY] = updated.cellularQuality.name
            prefs[Keys.DOWNLOAD_QUALITY] = updated.downloadQuality.name
            prefs[Keys.PRECACHE_COUNT] = updated.precacheTrackCount
            prefs[Keys.GUEST_DJ_MODE] = updated.guestDjMode.name
            prefs[Keys.EQ_ENABLED] = updated.eqEnabled
            prefs[Keys.EQ_PREAMP_DB] = updated.eqPreampDb
            prefs[Keys.EQ_PRESET_NAME] = updated.eqPresetName
            prefs[Keys.EQ_BANDS_CSV] = updated.eqBandGainsDb.joinToString(",")
            prefs[Keys.APP_THEME] = updated.appTheme.name
            prefs[Keys.PLAYBACK_SPEED] = updated.playbackSpeed
            prefs[Keys.LISTENBRAINZ_TOKEN] = updated.listenBrainzToken
        }
    }

    suspend fun signOut() {
        context.dataStore.edit { prefs ->
            val clientId = prefs[Keys.CLIENT_ID]
            prefs.clear()
            if (clientId != null) prefs[Keys.CLIENT_ID] = clientId
        }
    }
}
