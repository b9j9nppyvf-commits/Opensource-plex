package dev.sonica.app.feature.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import dev.sonica.app.core.artwork.AnimatedAlbumArt
import dev.sonica.app.core.audio.SleepTimerOption
import dev.sonica.app.core.data.GuestDjMode
import dev.sonica.app.core.plex.LrcParser
import dev.sonica.app.ui.theme.SonicaAmber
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
    val sleepTimer by viewModel.sleepTimerState.collectAsStateWithLifecycle()

    var showSavePlaylistDialog by remember { mutableStateOf(false) }
    var playlistNameInput by remember { mutableStateOf("Sonica Mix") }

    val track = playback.currentTrack ?: return

    val animatedDominant by animateColorAsState(
        targetValue = extras.colors.dominant,
        animationSpec = tween(700),
        label = "bg_dominant"
    )
    val animatedSecondary by animateColorAsState(
        targetValue = extras.colors.secondary,
        animationSpec = tween(700),
        label = "bg_secondary"
    )
    val animatedAccent by animateColorAsState(
        targetValue = extras.colors.accent,
        animationSpec = tween(700),
        label = "bg_accent"
    )

    val motionUrl = extras.motionArt.tallHlsUrl ?: extras.motionArt.squareHlsUrl

    CompositionLocalProvider(LocalContentColor provides Color.White) {
    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF090A0E))) {
        // Plexamp 5.0 4-Corner UltraBlur artwork backdrop
        AsyncImage(
            model = track.thumbUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .blur(84.dp)
                .alpha(0.55f)
        )
        // Multi-stop UltraBlur color wash + contrast scrim for guaranteed white text legibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            animatedDominant.copy(alpha = 0.72f),
                            animatedSecondary.copy(alpha = 0.58f),
                            Color(0xFF090A0E).copy(alpha = 0.90f)
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.22f),
                            Color.Black.copy(alpha = 0.35f),
                            Color.Black.copy(alpha = 0.72f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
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
                    val statusTag = when {
                        prefs.guestDjMode != GuestDjMode.OFF -> prefs.guestDjMode.label.uppercase()
                        prefs.animatedArtEnabled && !motionUrl.isNullOrBlank() && !extras.showLyrics -> "MOTION ART"
                        else -> null
                    }
                    statusTag?.let {
                        Text(
                            text = it,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = animatedAccent
                        )
                    }
                }
                Row {
                    IconButton(onClick = { viewModel.setShowTimerAndSpeed(true) }) {
                        Icon(
                            Icons.Rounded.Bedtime,
                            contentDescription = "Sleep Timer & Speed",
                            tint = if (sleepTimer.isActive || prefs.playbackSpeed != 1.0f) animatedAccent else Color.White
                        )
                    }
                    IconButton(onClick = { viewModel.setShowQueue(true) }) {
                        Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "Queue")
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            extras.statusBanner?.let { msg ->
                Surface(
                    color = animatedAccent.copy(alpha = 0.24f),
                    border = BorderStroke(1.dp, animatedAccent.copy(alpha = 0.60f)),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            // Main Hero: Swipeable Animated Album Art OR Synced Lyrics
            var swipeAccum by remember { mutableFloatStateOf(0f) }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pointerInput(track.ratingKey, extras.showLyrics) {
                        if (extras.showLyrics) return@pointerInput
                        detectHorizontalDragGestures(
                            onDragStart = { swipeAccum = 0f },
                            onHorizontalDrag = { _, dragAmount -> swipeAccum += dragAmount },
                            onDragEnd = {
                                if (swipeAccum < -110f) viewModel.skipNext()
                                else if (swipeAccum > 110f) viewModel.skipPrevious()
                                swipeAccum = 0f
                            }
                        )
                    },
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
                } else if (extras.visualizerStyle != VisualizerStyle.OFF) {
                    AudioVisualizerView(
                        style = extras.visualizerStyle,
                        accentColor = animatedAccent,
                        secondaryColor = animatedSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(24.dp))
                            .clickable { viewModel.cycleVisualizerStyle() }
                    )
                } else {
                    AnimatedAlbumArt(
                        staticArtworkUrl = track.thumbUrl,
                        motionHlsUrl = motionUrl,
                        enabled = prefs.animatedArtEnabled,
                        contentDescription = track.album,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(if (extras.motionArt.tallHlsUrl != null && prefs.animatedArtEnabled) 0.86f else 1f)
                            .clip(RoundedCornerShape(24.dp))
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Track Metadata, Star Rating & Audio Quality Pill
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${track.artist} — ${track.album}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.80f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    // Inline 5-Star Rating synced to Plex
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        for (star in 1..5) {
                            Icon(
                                imageVector = if (star <= extras.userStarRating) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                contentDescription = "$star stars",
                                tint = if (star <= extras.userStarRating) SonicaAmber else Color.White.copy(alpha = 0.4f),
                                modifier = Modifier
                                    .size(22.dp)
                                    .clickable { viewModel.rateCurrentTrack(star) }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                val techBadge = buildList {
                    playback.activeStreamBadge?.let { add(it) }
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
                        color = Color.White.copy(alpha = 0.13f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = techBadge,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.92f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Plexamp-style Waveform SeekBar
            val duration = playback.durationMs.coerceAtLeast(1L)
            val progress = (playback.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
            WaveformSeekBar(
                levels = extras.waveformLevels,
                progress = progress,
                accentColor = animatedAccent,
                onSeekFraction = { frac -> viewModel.seekTo((frac * duration).toLong()) }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(formatTime(playback.positionMs), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
                Text(formatTime(duration), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
            }

            Spacer(Modifier.height(6.dp))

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
                IconButton(onClick = viewModel::skipPrevious, modifier = Modifier.size(50.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(34.dp))
                }
                Surface(
                    onClick = viewModel::togglePlayPause,
                    shape = CircleShape,
                    color = Color.White,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = Color.Black,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
                IconButton(onClick = viewModel::skipNext, modifier = Modifier.size(50.dp)) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(34.dp))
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

            // Plexamp Action Bar: Lyrics, Visualizer, Guest DJ, EQ, Radio
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ActionPill(
                    icon = Icons.Rounded.Lyrics,
                    label = "Lyrics",
                    active = extras.showLyrics,
                    accent = animatedAccent,
                    onClick = viewModel::toggleLyrics
                )
                ActionPill(
                    icon = Icons.Rounded.GraphicEq,
                    label = "Viz",
                    active = extras.visualizerStyle != VisualizerStyle.OFF,
                    accent = animatedAccent,
                    onClick = viewModel::cycleVisualizerStyle
                )
                ActionPill(
                    icon = Icons.Rounded.Headphones,
                    label = if (prefs.guestDjMode == GuestDjMode.OFF) "DJ" else prefs.guestDjMode.label.removePrefix("DJ "),
                    active = prefs.guestDjMode != GuestDjMode.OFF,
                    accent = animatedAccent,
                    onClick = { viewModel.setShowGuestDj(true) }
                )
                ActionPill(
                    icon = Icons.Rounded.Equalizer,
                    label = "EQ",
                    active = prefs.eqEnabled,
                    accent = animatedAccent,
                    onClick = { viewModel.setShowEq(true) }
                )
                ActionPill(
                    icon = Icons.Rounded.AutoAwesome,
                    label = if (extras.isRadioLoading) "…" else "Radio",
                    active = extras.isRadioLoading,
                    accent = animatedAccent,
                    onClick = viewModel::startSonicRadio
                )
            }
        }
    }
    }

    if (extras.showEq) {
        EqualizerBottomSheet(
            prefs = prefs,
            onToggleEnabled = viewModel::setEqEnabled,
            onSelectPreset = viewModel::selectEqPreset,
            onPreampChange = viewModel::setEqPreamp,
            onBandGainChange = viewModel::setEqBandGain,
            onDismiss = { viewModel.setShowEq(false) }
        )
    }

    if (extras.showGuestDj) {
        ModalBottomSheet(onDismissRequest = { viewModel.setShowGuestDj(false) }) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text("Guest DJs", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Your chosen DJ is remembered automatically and shapes your queue using Sonic Analysis.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                itemsIndexed(GuestDjMode.entries, key = { _, m -> m.name }) { _, mode ->
                    val selected = prefs.guestDjMode == mode
                    Surface(
                        onClick = {
                            viewModel.setGuestDjMode(mode)
                            viewModel.setShowGuestDj(false)
                        },
                        color = if (selected) animatedAccent.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = mode.label,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) animatedAccent else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = mode.subtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (extras.showQueue) {
        ModalBottomSheet(onDismissRequest = { viewModel.setShowQueue(false) }) {
            val backTo = if (playback.currentIndex > 0) playback.queue.take(playback.currentIndex) else emptyList()
            val upNext = if (playback.currentIndex >= 0) playback.queue.drop(playback.currentIndex) else playback.queue

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (backTo.isNotEmpty()) {
                    item {
                        Text("Back To", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    itemsIndexed(backTo, key = { i, t -> "bt_${i}_${t.ratingKey}" }) { index, item ->
                        QueueRow(
                            title = item.title,
                            artist = item.artist,
                            thumbUrl = item.thumbUrl,
                            isCurrent = false,
                            accent = animatedAccent,
                            onClick = {
                                viewModel.jumpToQueueIndex(index)
                                viewModel.setShowQueue(false)
                            }
                        )
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Up Next (${upNext.size})",
                            style = MaterialTheme.typography.titleLarge
                        )
                        OutlinedButton(
                            onClick = {
                                playlistNameInput = "${track.artist} Mix"
                                showSavePlaylistDialog = true
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Save Playlist")
                        }
                    }
                }
                itemsIndexed(upNext, key = { i, t -> "un_${i}_${t.ratingKey}" }) { offset, item ->
                    val realIndex = (playback.currentIndex.coerceAtLeast(0)) + offset
                    QueueRow(
                        title = item.title,
                        artist = item.artist,
                        thumbUrl = item.thumbUrl,
                        isCurrent = offset == 0 && playback.currentIndex >= 0,
                        accent = animatedAccent,
                        onClick = {
                            viewModel.jumpToQueueIndex(realIndex)
                            viewModel.setShowQueue(false)
                        }
                    )
                }
            }
        }
    }
    if (extras.showTimerAndSpeed) {
        ModalBottomSheet(onDismissRequest = { viewModel.setShowTimerAndSpeed(false) }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Sleep Timer", style = MaterialTheme.typography.titleLarge)
                if (sleepTimer.isActive && sleepTimer.remainingSeconds > 0) {
                    val m = sleepTimer.remainingSeconds / 60
                    val s = sleepTimer.remainingSeconds % 60
                    Text(
                        text = String.format(Locale.US, "Pausing in %d:%02d (with gentle fade-out)", m, s),
                        color = animatedAccent,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SleepTimerOption.entries.take(3).forEach { opt ->
                        FilterChip(
                            selected = sleepTimer.activeOption == opt,
                            onClick = { viewModel.setSleepTimer(opt) },
                            label = { Text(opt.label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SleepTimerOption.entries.drop(3).forEach { opt ->
                        FilterChip(
                            selected = sleepTimer.activeOption == opt,
                            onClick = { viewModel.setSleepTimer(opt) },
                            label = { Text(opt.label) }
                        )
                    }
                }

                Text("Playback Speed", style = MaterialTheme.typography.titleLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                        FilterChip(
                            selected = prefs.playbackSpeed == spd,
                            onClick = { viewModel.setPlaybackSpeed(spd) },
                            label = { Text("${spd}x") }
                        )
                    }
                }
            }
        }
    }

    if (showSavePlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showSavePlaylistDialog = false },
            title = { Text("Save Queue as Plex Playlist") },
            text = {
                OutlinedTextField(
                    value = playlistNameInput,
                    onValueChange = { playlistNameInput = it },
                    label = { Text("Playlist name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.saveQueueAsPlexPlaylist(playlistNameInput)
                        showSavePlaylistDialog = false
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSavePlaylistDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (active) accent.copy(alpha = 0.26f) else Color.White.copy(alpha = 0.12f),
        border = BorderStroke(
            width = 1.dp,
            color = if (active) accent.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.16f)
        ),
        shape = RoundedCornerShape(999.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) accent else Color.White,
                modifier = Modifier.size(16.dp)
            )
            Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1)
        }
    }
}

@Composable
private fun QueueRow(
    title: String,
    artist: String,
    thumbUrl: String?,
    isCurrent: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isCurrent) accent.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AsyncImage(
            model = thumbUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(8.dp))
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (isCurrent) accent else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = artist,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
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
