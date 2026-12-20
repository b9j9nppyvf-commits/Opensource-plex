package dev.sonica.app.feature.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import dev.sonica.app.core.artwork.AnimatedAlbumArt
import dev.sonica.app.core.plex.LrcParser
import dev.sonica.app.ui.theme.SonicaBg
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    viewModel: NowPlayingViewModel,
    onDismiss: () -> Unit
) {
    val playback by viewModel.playbackState.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val extras by viewModel.extras.collectAsStateWithLifecycle()

    val track = playback.currentTrack ?: return

    val animatedDominant by animateColorAsState(
        targetValue = extras.colors.dominant,
        animationSpec = tween(700),
        label = "bg_dominant"
    )
    val animatedAccent by animateColorAsState(
        targetValue = extras.colors.accent,
        animationSpec = tween(700),
        label = "bg_accent"
    )

    val motionUrl = extras.motionArt.tallHlsUrl ?: extras.motionArt.squareHlsUrl

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(animatedDominant.copy(alpha = 0.92f), SonicaBg, SonicaBg)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Close", modifier = Modifier.size(30.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (extras.showLyrics) "LYRICS" else "NOW PLAYING",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                    if (prefs.animatedArtEnabled && !motionUrl.isNullOrBlank() && !extras.showLyrics) {
                        Text(
                            text = "MOTION ART",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = animatedAccent
                        )
                    }
                }
                IconButton(onClick = { viewModel.setShowQueue(true) }) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "Queue")
                }
            }

            Spacer(Modifier.height(12.dp))

            // Main Hero: Animated Album Art OR Synced Lyrics
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                if (extras.showLyrics) {
                    SyncedLyricsPane(
                        lyrics = extras.lyrics,
                        isLoading = extras.isLoadingLyrics,
                        positionMs = playback.positionMs,
                        accentColor = animatedAccent,
                        onSeekTo = viewModel::seekTo
                    )
                } else {
                    AnimatedAlbumArt(
                        staticArtworkUrl = track.thumbUrl,
                        motionHlsUrl = motionUrl,
                        enabled = prefs.animatedArtEnabled,
                        contentDescription = track.album,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(if (extras.motionArt.tallHlsUrl != null && prefs.animatedArtEnabled) 0.84f else 1f)
                            .clip(RoundedCornerShape(24.dp))
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // Track Metadata & Audio Profile Pill
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.headlineMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${track.artist} — ${track.album}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                val techBadge = buildList {
                    track.audioProfile.codec?.let { add(it.uppercase()) }
                    track.audioProfile.samplingRateHz?.let { add("${it / 1000}kHz") }
                    track.audioProfile.bitDepth?.let { add("${it}-bit") }
                    track.audioProfile.bitrateKbps?.let { add("${it} kbps") }
                    track.audioProfile.gainDb?.let {
                        add(String.format(Locale.US, "%+.1f dB", it))
                    }
                }.joinToString(" • ")

                if (techBadge.isNotBlank()) {
                    Surface(
                        color = Color.White.copy(alpha = 0.10f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = techBadge,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Seek Slider
            val duration = playback.durationMs.coerceAtLeast(1L)
            var isDragging by remember { mutableStateOf(false) }
            var dragPos by remember { mutableFloatStateOf(0f) }
            val displayedPos = if (isDragging) dragPos else playback.positionMs.toFloat().coerceIn(0f, duration.toFloat())

            Slider(
                value = displayedPos,
                onValueChange = {
                    isDragging = true
                    dragPos = it
                },
                onValueChangeFinished = {
                    viewModel.seekTo(dragPos.toLong())
                    isDragging = false
                },
                valueRange = 0f..duration.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = animatedAccent,
                    inactiveTrackColor = Color.White.copy(alpha = 0.22f)
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(formatTime(displayedPos.toLong()), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
                Text(formatTime(duration), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
            }

            Spacer(Modifier.height(8.dp))

            // Transport Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = viewModel::toggleShuffle) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (playback.shuffleEnabled) animatedAccent else Color.White.copy(alpha = 0.65f)
                    )
                }
                IconButton(onClick = viewModel::skipPrevious, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(36.dp))
                }
                Surface(
                    onClick = viewModel::togglePlayPause,
                    shape = CircleShape,
                    color = Color.White,
                    modifier = Modifier.size(68.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = Color.Black,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                }
                IconButton(onClick = viewModel::skipNext, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(36.dp))
                }
                IconButton(onClick = viewModel::cycleRepeatMode) {
                    val icon = if (playback.repeatMode == Player.REPEAT_MODE_ONE) {
                        Icons.Rounded.RepeatOne
                    } else {
                        Icons.Rounded.Repeat
                    }
                    val active = playback.repeatMode != Player.REPEAT_MODE_OFF
                    Icon(
                        imageVector = icon,
                        contentDescription = "Repeat",
                        tint = if (active) animatedAccent else Color.White.copy(alpha = 0.65f)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Quick Actions: Synced Lyrics & Sonic Radio
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Surface(
                    onClick = viewModel::toggleLyrics,
                    color = if (extras.showLyrics) animatedAccent.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Lyrics, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Lyrics", style = MaterialTheme.typography.labelMedium)
                    }
                }

                Surface(
                    onClick = viewModel::startSonicRadio,
                    color = Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = animatedAccent, modifier = Modifier.size(18.dp))
                        Text("Sonic Radio", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }

    if (extras.showQueue) {
        ModalBottomSheet(onDismissRequest = { viewModel.setShowQueue(false) }) {
            Text(
                text = "Up Next (${playback.queue.size})",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(playback.queue, key = { i, t -> "q_${i}_${t.ratingKey}" }) { index, item ->
                    val isCurrent = index == playback.currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isCurrent) animatedAccent.copy(alpha = 0.16f) else Color.Transparent)
                            .clickable {
                                viewModel.jumpToQueueIndex(index)
                                viewModel.setShowQueue(false)
                            }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AsyncImage(
                            model = item.thumbUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                color = if (isCurrent) animatedAccent else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.artist,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncedLyricsPane(
    lyrics: dev.sonica.app.core.plex.model.LyricsDocument?,
    isLoading: Boolean,
    positionMs: Long,
    accentColor: Color,
    onSeekTo: (Long) -> Unit
) {
    if (isLoading) {
        CircularProgressIndicator(color = accentColor)
        return
    }
    if (lyrics == null || lyrics.lines.isEmpty()) {
        Text(
            text = "No lyrics available for this track on your Plex server.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.7f)
        )
        return
    }

    val activeIndex = remember(lyrics, positionMs) {
        LrcParser.findActiveLineIndex(lyrics, positionMs)
    }
    val listState = rememberLazyListState()

    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) {
            listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        itemsIndexed(lyrics.lines) { idx, line ->
            val isActive = idx == activeIndex
            Text(
                text = line.text.ifBlank { "♪" },
                fontSize = if (isActive) 22.sp else 17.sp,
                lineHeight = if (isActive) 29.sp else 23.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                color = if (isActive) Color.White else Color.White.copy(alpha = 0.42f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = line.timestampMs != null) {
                        line.timestampMs?.let(onSeekTo)
                    }
            )
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", min, sec)
}
