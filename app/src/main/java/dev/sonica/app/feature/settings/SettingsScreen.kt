package dev.sonica.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sonica.app.AppContainer
import dev.sonica.app.core.data.LoudnessMode
import dev.sonica.app.core.data.PlaybackPreferences
import dev.sonica.app.core.data.UserSession
import dev.sonica.app.ui.theme.SonicaAmber
import dev.sonica.app.ui.theme.SonicaSurface
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    container: AppContainer,
    onSignedOut: () -> Unit
) {
    val session by container.sessionStore.sessionFlow.collectAsStateWithLifecycle(initialValue = UserSession())
    val prefs by container.sessionStore.playbackPreferencesFlow.collectAsStateWithLifecycle(initialValue = PlaybackPreferences())
    val scope = rememberCoroutineScope()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SonicaSurface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Plex Account & Server", style = MaterialTheme.typography.titleMedium, color = SonicaAmber)
                    Text("User: ${session.username ?: "—"} (Plex Pass Active)")
                    Text(
                        text = "Server: ${session.server?.name ?: "—"} (${session.server?.sectionTitle ?: "Music"})",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SonicaSurface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Audio Engine", style = MaterialTheme.typography.titleMedium, color = SonicaAmber)

                    Text("Loudness Leveling (EBU R128)", style = MaterialTheme.typography.bodyMedium)
                    val modes = listOf(
                        LoudnessMode.TRACK to "Track",
                        LoudnessMode.ALBUM to "Album",
                        LoudnessMode.OFF to "Off"
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        modes.forEachIndexed { idx, (mode, label) ->
                            SegmentedButton(
                                selected = prefs.loudnessMode == mode,
                                onClick = {
                                    scope.launch {
                                        container.sessionStore.updatePlaybackPreferences { it.copy(loudnessMode = mode) }
                                    }
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size)
                            ) {
                                Text(label)
                            }
                        }
                    }

                    SettingToggleRow(
                        title = "Sweet Fades",
                        subtitle = "Smart ramp-matched transitions between non-consecutive tracks (consecutive album tracks stay gapless)",
                        checked = prefs.sweetFadesEnabled,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                container.sessionStore.updatePlaybackPreferences { it.copy(sweetFadesEnabled = enabled) }
                            }
                        }
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SonicaSurface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Animated Album Art", style = MaterialTheme.typography.titleMedium, color = SonicaAmber)

                    SettingToggleRow(
                        title = "Apple Music Motion Covers",
                        subtitle = "Auto-fetch and cache looping animated artwork for Now Playing and album headers",
                        checked = prefs.animatedArtEnabled,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                container.sessionStore.updatePlaybackPreferences { it.copy(animatedArtEnabled = enabled) }
                            }
                        }
                    )

                    SettingToggleRow(
                        title = "Wi-Fi Only Motion Art",
                        subtitle = "Only resolve and stream animated album covers on Wi-Fi",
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

        item {
            Spacer(Modifier.height(6.dp))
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
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
