package dev.sonica.app.core.artwork

import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage

/**
 * Displays high-resolution static Plex album artwork and, when an Apple Music animated
 * HLS video stream is available and enabled, smoothly crossfades into a muted,
 * seamlessly looping motion cover.
 */
@OptIn(UnstableApi::class)
@Composable
fun AnimatedAlbumArt(
    staticArtworkUrl: String?,
    motionHlsUrl: String?,
    enabled: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val shouldPlayMotion = enabled && !motionHlsUrl.isNullOrBlank()
    var firstFrameRendered by remember(motionHlsUrl) { mutableStateOf(false) }

    val videoAlpha by animateFloatAsState(
        targetValue = if (shouldPlayMotion && firstFrameRendered) 1f else 0f,
        animationSpec = tween(durationMillis = 550),
        label = "motion_art_alpha"
    )

    Box(modifier = modifier.background(Color(0xFF1A1D29))) {
        AsyncImage(
            model = staticArtworkUrl,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        if (shouldPlayMotion && motionHlsUrl != null) {
            val videoPlayer = remember(motionHlsUrl) {
                ExoPlayer.Builder(context)
                    .build()
                    .apply {
                        volume = 0f
                        repeatMode = Player.REPEAT_MODE_ONE
                        playWhenReady = true
                        setMediaItem(MediaItem.fromUri(motionHlsUrl))
                        prepare()
                    }
            }

            DisposableEffect(videoPlayer) {
                val listener = object : Player.Listener {
                    override fun onRenderedFirstFrame() {
                        firstFrameRendered = true
                    }
                }
                videoPlayer.addListener(listener)
                onDispose {
                    videoPlayer.removeListener(listener)
                    videoPlayer.release()
                }
            }

            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).also { tv ->
                        videoPlayer.setVideoTextureView(tv)
                    }
                },
                update = { tv ->
                    videoPlayer.setVideoTextureView(tv)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(videoAlpha)
            )
        }
    }
}
