package dev.sonica.app.feature.settings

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sonica.app.AppContainer
import dev.sonica.app.core.data.AppTheme
import dev.sonica.app.core.data.GuestDjMode
import dev.sonica.app.core.data.LoudnessMode
import dev.sonica.app.core.data.PlaybackPreferences
import dev.sonica.app.core.data.UserSession
import dev.sonica.app.core.plex.StreamQuality
import dev.sonica.app.feature.player.EqualizerBottomSheet
import dev.sonica.app.ui.theme.SonicaAmber
import dev.sonica.app.ui.theme.SonicaSurface
import kotlinx.coroutines.launch
import java.util.Locale

private enum class ActivePicker {
    NONE, WIFI_QUALITY, CELLULAR_QUALITY, DOWNLOAD_QUALITY, PRECACHE, LOUDNESS, GUEST_DJ, EQUALIZER, THEME, LISTENBRAINZ
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    container: AppContainer,
    onSignedOut: () -> Unit
) {
    val session by container.sessionStore.sessionFlow.collectAsStateWithLifecycle(initialValue = UserSession())
    val prefs by container.sessionStore.playbackPreferencesFlow.collectAsStateWithLifecycle(initialValue = PlaybackPreferences())
    val offline by container.offlineDownloadManager.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var activePicker by remember { mutableStateOf(ActivePicker.NONE) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
        }

        // Account & Server
        item {
            SettingsGroup(title = "Account & Server") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(Icons.Rounded.Dns, contentDescription = null, tint = SonicaAmber)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = session.server?.name ?: "No Server",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "${session.username ?: "Plex User"} • ${session.server?.sectionTitle ?: "Music"} • Plex Pass",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                SettingsDivider()
                SettingsValueRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "ListenBrainz Scrobbling",
                    value = if (prefs.listenBrainzToken.isNotBlank()) "Connected" else "Off (Tap to add user token)",
                    onClick = { activePicker = ActivePicker.LISTENBRAINZ }
                )
            }
        }

        // Playback & Music Quality
        item {
            SettingsGroup(title = "Music Quality & Caching") {
                SettingsValueRow(
                    icon = Icons.Rounded.Wifi,
                    title = "Wi-Fi Streaming",
                    value = prefs.wifiQuality.label,
                    onClick = { activePicker = ActivePicker.WIFI_QUALITY }
                )
                SettingsDivider()
                SettingsValueRow(
                    icon = Icons.Rounded.SignalCellularAlt,
                    title = "Cellular Streaming",
                    value = prefs.cellularQuality.label,
                    onClick = { activePicker = ActivePicker.CELLULAR_QUALITY }
                )
                SettingsDivider()
                SettingsValueRow(
                    icon = Icons.Rounded.CloudDownload,
                    title = "Offline Downloads",
                    value = prefs.downloadQuality.label,
                    onClick = { activePicker = ActivePicker.DOWNLOAD_QUALITY }
                )
                SettingsDivider()
                SettingsValueRow(
                    icon = Icons.Rounded.HighQuality,
                    title = "Queue Pre-caching",
                    value = if (prefs.precacheTrackCount == 0) "Off" else "Next ${prefs.precacheTrackCount} tracks",
                    onClick = { activePicker = ActivePicker.PRECACHE }
                )
            }
        }

        // Audio Engine & Guest DJs
        item {
            SettingsGroup(title = "Audio & Guest DJs") {
                SettingsValueRow(
                    icon = Icons.Rounded.Headphones,
                    title = "Guest DJ",
                    value = prefs.guestDjMode.label,
                    onClick = { activePicker = ActivePicker.GUEST_DJ }
                )
                SettingsDivider()
                SettingsValueRow(
                    icon = Icons.Rounded.Equalizer,
                    title = "10-Band Equalizer",
                    value = if (prefs.eqEnabled) "On (${prefs.eqPresetName})" else "Off",
                    onClick = { activePicker = ActivePicker.EQUALIZER }
                )
                SettingsDivider()
                SettingsValueRow(
                    icon = Icons.Rounded.GraphicEq,
                    title = "Loudness Leveling",
                    value = when (prefs.loudnessMode) {
                        LoudnessMode.TRACK -> "Track (EBU R128)"
                        LoudnessMode.ALBUM -> "Album (EBU R128)"
                        LoudnessMode.OFF -> "Off"
                    },
                    onClick = { activePicker = ActivePicker.LOUDNESS }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "Sweet Fades",
                    subtitle = "Smart transitions between non-consecutive tracks",
                    checked = prefs.sweetFadesEnabled,
                    onCheckedChange = { enabled ->
                        scope.launch {
                            container.sessionStore.updatePlaybackPreferences { it.copy(sweetFadesEnabled = enabled) }
                        }
                    }
                )
            }
        }

        // Appearance & Artwork
        item {
            SettingsGroup(title = "Appearance & Artwork") {
                SettingsValueRow(
                    icon = Icons.Rounded.Palette,
                    title = "Theme",
                    value = prefs.appTheme.label,
                    onClick = { activePicker = ActivePicker.THEME }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.Movie,
                    title = "Animated Album Art",
                    subtitle = "Looping Apple Music motion covers",
                    checked = prefs.animatedArtEnabled,
                    onCheckedChange = { enabled ->
                        scope.launch {
                            container.sessionStore.updatePlaybackPreferences { it.copy(animatedArtEnabled = enabled) }
                        }
                    }
                )
                if (prefs.animatedArtEnabled) {
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Wifi,
                        title = "Wi-Fi Only Motion Art",
                        subtitle = "Save cellular data for animated covers",
                        checked = prefs.animatedArtWifiOnly,
                        onCheckedChange = { wifiOnly ->
                            scope.launch {
                                container.sessionStore.updatePlaybackPreferences { it.copy(animatedArtWifiOnly = wifiOnly) }
                            }
                        }
                    )
                }
            }
        }

        // Storage
        item {
            SettingsGroup(title = "Storage") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Downloads & Pre-cache", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${offline.downloadedTracks.size} downloaded (${String.format(Locale.US, "%.1f", offline.totalSizeMb)} MB) • ${offline.precachedKeys.size} cached",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (offline.downloadedTracks.isNotEmpty() || offline.precachedKeys.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { container.offlineDownloadManager.clearAllDownloads() },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Clear")
                        }
                    }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        container.sessionStore.signOut()
                        onSignedOut()
                    }
                },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF8A80)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Sign Out of Plex")
            }
        }
    }

    // --- Modal Pickers ---

    when (activePicker) {
        ActivePicker.WIFI_QUALITY -> QualityPickerSheet(
            title = "Wi-Fi Streaming Quality",
            selected = prefs.wifiQuality,
            onSelect = { q ->
                scope.launch {
                    container.sessionStore.updatePlaybackPreferences { it.copy(wifiQuality = q) }
                    container.playbackController.reloadQualityForCurrentQueue()
                }
                activePicker = ActivePicker.NONE
            },
            onDismiss = { activePicker = ActivePicker.NONE }
        )

        ActivePicker.CELLULAR_QUALITY -> QualityPickerSheet(
            title = "Cellular Streaming Quality",
            selected = prefs.cellularQuality,
            onSelect = { q ->
                scope.launch {
                    container.sessionStore.updatePlaybackPreferences { it.copy(cellularQuality = q) }
                    container.playbackController.reloadQualityForCurrentQueue()
                }
                activePicker = ActivePicker.NONE
            },
            onDismiss = { activePicker = ActivePicker.NONE }
        )

        ActivePicker.DOWNLOAD_QUALITY -> QualityPickerSheet(
            title = "Offline Download Quality",
            selected = prefs.downloadQuality,
            onSelect = { q ->
                scope.launch { container.sessionStore.updatePlaybackPreferences { it.copy(downloadQuality = q) } }
                activePicker = ActivePicker.NONE
            },
            onDismiss = { activePicker = ActivePicker.NONE }
        )

        ActivePicker.PRECACHE -> OptionPickerSheet(
            title = "Queue Pre-caching",
            options = listOf(0, 2, 3, 5, 10).map { c ->
                Triple(c, if (c == 0) "Off" else "Next $c tracks", if (c == 0) "Stream tracks on demand" else "Pre-buffer upcoming tracks silently")
            },
            selected = prefs.precacheTrackCount,
            onSelect = { c ->
                scope.launch { container.sessionStore.updatePlaybackPreferences { it.copy(precacheTrackCount = c) } }
                activePicker = ActivePicker.NONE
            },
            onDismiss = { activePicker = ActivePicker.NONE }
        )

        ActivePicker.LOUDNESS -> OptionPickerSheet(
            title = "Loudness Leveling",
            options = listOf(
                Triple(LoudnessMode.TRACK, "Track", "Consistent volume per track (best for mixes & radio)"),
                Triple(LoudnessMode.ALBUM, "Album", "Preserves relative album dynamics"),
                Triple(LoudnessMode.OFF, "Off", "Play unmodified audio levels")
            ),
            selected = prefs.loudnessMode,
            onSelect = { m ->
                scope.launch { container.sessionStore.updatePlaybackPreferences { it.copy(loudnessMode = m) } }
                activePicker = ActivePicker.NONE
            },
            onDismiss = { activePicker = ActivePicker.NONE }
        )

        ActivePicker.GUEST_DJ -> OptionPickerSheet(
            title = "Guest DJ",
            options = GuestDjMode.entries.map { Triple(it, it.label, it.subtitle) },
            selected = prefs.guestDjMode,
            onSelect = { dj ->
                scope.launch { container.sessionStore.updatePlaybackPreferences { it.copy(guestDjMode = dj) } }
                activePicker = ActivePicker.NONE
            },
            onDismiss = { activePicker = ActivePicker.NONE }
        )

        ActivePicker.EQUALIZER -> EqualizerBottomSheet(
            prefs = prefs,
            onToggleEnabled = { enabled ->
                scope.launch { container.sessionStore.updatePlaybackPreferences { it.copy(eqEnabled = enabled) } }
            },
            onSelectPreset = { preset ->
                scope.launch {
                    container.sessionStore.updatePlaybackPreferences {
                        it.copy(
                            eqEnabled = true,
                            eqPresetName = preset.name,
                            eqPreampDb = preset.preampDb,
                            eqBandGainsDb = preset.bandGainsDb
                        )
                    }
                }
            },
            onPreampChange = { db ->
                scope.launch {
                    container.sessionStore.updatePlaybackPreferences { it.copy(eqPreampDb = db, eqPresetName = "Custom") }
                }
            },
            onBandGainChange = { idx, db ->
                scope.launch {
                    container.sessionStore.updatePlaybackPreferences { p ->
                        val updated = p.eqBandGainsDb.toMutableList()
                        if (idx in updated.indices) updated[idx] = db
                        p.copy(eqBandGainsDb = updated, eqPresetName = "Custom")
                    }
                }
            },
            onDismiss = { activePicker = ActivePicker.NONE }
        )

        ActivePicker.THEME -> OptionPickerSheet(
            title = "App Theme",
            options = AppTheme.entries.map { Triple(it, it.label, it.subtitle) },
            selected = prefs.appTheme,
            onSelect = { theme ->
                scope.launch { container.sessionStore.updatePlaybackPreferences { it.copy(appTheme = theme) } }
                activePicker = ActivePicker.NONE
            },
            onDismiss = { activePicker = ActivePicker.NONE }
        )

        ActivePicker.LISTENBRAINZ -> {
            var tokenInput by remember(prefs.listenBrainzToken) { mutableStateOf(prefs.listenBrainzToken) }
            AlertDialog(
                onDismissRequest = { activePicker = ActivePicker.NONE },
                title = { Text("ListenBrainz Scrobbling") },
                text = {
                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = { tokenInput = it },
                        label = { Text("ListenBrainz User Token") },
                        placeholder = { Text("Paste token from listenbrainz.org/settings") },
                        singleLine = true
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            scope.launch {
                                container.sessionStore.updatePlaybackPreferences {
                                    it.copy(listenBrainzToken = tokenInput.trim())
                                }
                            }
                            activePicker = ActivePicker.NONE
                        }
                    ) {
                        Text("Save")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { activePicker = ActivePicker.NONE }) {
                        Text("Cancel")
                    }
                }
            )
        }

        ActivePicker.NONE -> Unit
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        color = Color.White.copy(alpha = 0.06f),
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

@Composable
private fun SettingsValueRow(
    icon: ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(value, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QualityPickerSheet(
    title: String,
    selected: StreamQuality,
    onSelect: (StreamQuality) -> Unit,
    onDismiss: () -> Unit
) {
    OptionPickerSheet(
        title = title,
        options = StreamQuality.entries.map { q ->
            val sub = when (q) {
                StreamQuality.MAXIMUM -> "Bit-perfect direct play (FLAC/ALAC/Original)"
                else -> "Plex Universal Transcoder (${q.codec?.uppercase()} ${q.bitrateKbps} kbps)"
            }
            Triple(q, q.label, sub)
        },
        selected = selected,
        onSelect = onSelect,
        onDismiss = onDismiss
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> OptionPickerSheet(
    title: String,
    options: List<Triple<T, String, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
            }
            items(options) { (value, label, subtitle) ->
                val isSelected = value == selected
                Surface(
                    onClick = { onSelect(value) },
                    color = if (isSelected) SonicaAmber.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = label,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) SonicaAmber else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isSelected) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = SonicaAmber)
                        }
                    }
                }
            }
        }
    }
}
