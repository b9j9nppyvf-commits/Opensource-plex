package dev.sonica.app.feature.sonic

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.sonica.app.core.plex.model.MusicTrack
import dev.sonica.app.ui.theme.SonicaAmber
import dev.sonica.app.ui.theme.SonicaSurface
import dev.sonica.app.ui.theme.SonicaSurfaceVariant
import java.util.Locale

@Composable
fun SonicLabScreen(
    viewModel: SonicLabViewModel,
    currentTrack: MusicTrack?
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = SonicaAmber)
                Text("Sonic Lab", style = MaterialTheme.typography.headlineMedium)
            }
            Text(
                text = "Powered by Plex Pass Sonic Analysis",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            val modes = listOf(
                SonicLabMode.ADVENTURE to "Adventure",
                SonicLabMode.MIX_BUILDER to "Mix Builder",
                SonicLabMode.SIMILAR to "Similar"
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                modes.forEachIndexed { idx, (mode, label) ->
                    SegmentedButton(
                        selected = state.mode == mode,
                        onClick = { viewModel.setMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size)
                    ) {
                        Text(label, maxLines = 1)
                    }
                }
            }
        }

        state.error?.let { err ->
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(err, modifier = Modifier.padding(14.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }

        when (state.mode) {
            SonicLabMode.ADVENTURE -> {
                item {
                    TrackSearchAdder(
                        query = state.searchQuery,
                        placeholder = "Add waypoint track (2 to 5 stops)…",
                        results = state.searchResults,
                        onQueryChange = viewModel::updateSearchQuery,
                        onPickTrack = viewModel::addWaypoint
                    )
                }

                if (state.adventureWaypoints.isNotEmpty()) {
                    item {
                        Text("Waypoints (${state.adventureWaypoints.size}/5)", style = MaterialTheme.typography.titleMedium)
                    }
                    itemsIndexed(state.adventureWaypoints, key = { _, t -> "wp_${t.ratingKey}" }) { index, track ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SonicaSurface),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    color = SonicaAmber,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                )
                                AsyncImage(
                                    model = track.thumbUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        track.artist,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                                IconButton(onClick = { viewModel.removeWaypoint(track.ratingKey) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove")
                                }
                            }
                        }
                    }
                }

                item {
                    Button(
                        onClick = viewModel::buildSonicAdventure,
                        enabled = state.adventureWaypoints.size >= 2 && !state.isLoading,
                        colors = ButtonDefaults.buttonColors(containerColor = SonicaAmber),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (state.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Compute Sonic Adventure", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (state.adventureResult.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Adventure Path (${state.adventureResult.size} tracks)",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Button(onClick = { viewModel.playTracks(state.adventureResult, 0) }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Text("Play All")
                            }
                        }
                    }
                    itemsIndexed(state.adventureResult, key = { i, t -> "adv_${i}_${t.ratingKey}" }) { idx, track ->
                        SonicTrackRow(track = track, onClick = { viewModel.playTracks(state.adventureResult, idx) })
                    }
                }
            }

            SonicLabMode.MIX_BUILDER -> {
                item {
                    TrackSearchAdder(
                        query = state.searchQuery,
                        placeholder = "Add seed track for Sonic Mix…",
                        results = state.searchResults,
                        onQueryChange = viewModel::updateSearchQuery,
                        onPickTrack = viewModel::addMixSeed
                    )
                }

                if (state.mixSeeds.isNotEmpty()) {
                    item {
                        Text("Mix Seeds (${state.mixSeeds.size}/6)", style = MaterialTheme.typography.titleMedium)
                    }
                    itemsIndexed(state.mixSeeds, key = { _, t -> "seed_${t.ratingKey}" }) { _, track ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SonicaSurface),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AsyncImage(
                                    model = track.thumbUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        track.artist,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { viewModel.removeMixSeed(track.ratingKey) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove")
                                }
                            }
                        }
                    }
                }

                item {
                    Button(
                        onClick = viewModel::buildMix,
                        enabled = state.mixSeeds.isNotEmpty() && !state.isLoading,
                        colors = ButtonDefaults.buttonColors(containerColor = SonicaAmber),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (state.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Generate Sonic Mix", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (state.mixResult.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Generated Mix (${state.mixResult.size} tracks)", style = MaterialTheme.typography.titleMedium)
                            Button(onClick = { viewModel.playTracks(state.mixResult, 0) }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Text("Play Mix")
                            }
                        }
                    }
                    itemsIndexed(state.mixResult, key = { i, t -> "mix_${i}_${t.ratingKey}" }) { idx, track ->
                        SonicTrackRow(track = track, onClick = { viewModel.playTracks(state.mixResult, idx) })
                    }
                }
            }

            SonicLabMode.SIMILAR -> {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SonicaSurface),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = state.similarSeed?.let { "Sonically similar to: ${it.title} — ${it.artist}" }
                                    ?: currentTrack?.let { "Tap to explore tracks similar to ${it.title}" }
                                    ?: "Play a track or search below to find sonically similar tracks",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Sonic Distance Threshold: ${String.format(Locale.US, "%.2f", state.maxDistance)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Slider(
                                value = state.maxDistance,
                                onValueChange = viewModel::updateMaxDistance,
                                valueRange = 0.15f..0.55f
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = state.excludeSameArtist,
                                    onClick = viewModel::toggleExcludeSameArtist,
                                    label = { Text("Exclude Same Artist") }
                                )
                                if (currentTrack != null) {
                                    FilterChip(
                                        selected = state.similarSeed?.ratingKey == currentTrack.ratingKey,
                                        onClick = { viewModel.loadSimilarTo(currentTrack) },
                                        label = { Text("Use Now Playing") }
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.isLoading) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(color = SonicaAmber)
                        }
                    }
                } else {
                    itemsIndexed(state.similarTracks, key = { i, t -> "sim_${i}_${t.ratingKey}" }) { idx, track ->
                        SonicTrackRow(track = track, onClick = { viewModel.playTracks(state.similarTracks, idx) })
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackSearchAdder(
    query: String,
    placeholder: String,
    results: List<MusicTrack>,
    onQueryChange: (String) -> Unit,
    onPickTrack: (MusicTrack) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text(placeholder) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        results.take(6).forEach { track ->
            Card(
                colors = CardDefaults.cardColors(containerColor = SonicaSurfaceVariant),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPickTrack(track) }
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AsyncImage(
                        model = track.thumbUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${track.artist} • ${track.album}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(Icons.Rounded.Add, contentDescription = "Add", tint = SonicaAmber)
                }
            }
        }
    }
}

@Composable
private fun SonicTrackRow(
    track: MusicTrack,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SonicaSurface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AsyncImage(
                model = track.thumbUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${track.artist} • ${track.album}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            track.sonicDistance?.let { dist ->
                val similarityPct = ((1.0 - dist.coerceIn(0.0, 1.0)) * 100).toInt()
                Text(
                    text = "$similarityPct%",
                    style = MaterialTheme.typography.labelMedium,
                    color = SonicaAmber,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
