package dev.sonica.app.core.plex

import android.os.Build
import dev.sonica.app.BuildConfig
import okhttp3.Request

object PlexHeaders {
    const val PRODUCT = "Sonica"
    const val PLATFORM = "Android"

    fun Request.Builder.addPlexHeaders(
        clientIdentifier: String,
        token: String? = null
    ): Request.Builder {
        header("Accept", "application/json")
        header("X-Plex-Product", PRODUCT)
        header("X-Plex-Version", BuildConfig.VERSION_NAME)
        header("X-Plex-Client-Identifier", clientIdentifier)
        header("X-Plex-Platform", PLATFORM)
        header("X-Plex-Platform-Version", Build.VERSION.RELEASE ?: "17")
        header("X-Plex-Device", Build.MODEL ?: "Android")
        header("X-Plex-Device-Name", "$PRODUCT (${Build.MODEL ?: "Android"})")
        if (!token.isNullOrBlank()) {
            header("X-Plex-Token", token)
        }
        return this
    }
}
