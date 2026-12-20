package dev.sonica.app.core.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.sonica.app.core.plex.model.PlexServerConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "sonica_prefs")

enum class LoudnessMode {
    TRACK, ALBUM, OFF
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
    val animatedArtWifiOnly: Boolean = false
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
        val mode = prefs[Keys.LOUDNESS_MODE]?.let {
            runCatching { LoudnessMode.valueOf(it) }.getOrNull()
        } ?: LoudnessMode.TRACK
        PlaybackPreferences(
            loudnessMode = mode,
            sweetFadesEnabled = prefs[Keys.SWEET_FADES_ENABLED] ?: true,
            animatedArtEnabled = prefs[Keys.ANIMATED_ART_ENABLED] ?: true,
            animatedArtWifiOnly = prefs[Keys.ANIMATED_ART_WIFI_ONLY] ?: false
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
