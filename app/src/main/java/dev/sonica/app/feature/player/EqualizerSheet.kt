package dev.sonica.app.feature.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.sonica.app.core.audio.EqPreset
import dev.sonica.app.core.audio.EqPresets
import dev.sonica.app.core.data.PlaybackPreferences
import dev.sonica.app.ui.theme.SonicaAmber
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerBottomSheet(
    prefs: PlaybackPreferences,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectPreset: (EqPreset) -> Unit,
    onPreampChange: (Float) -> Unit,
    onBandGainChange: (Int, Float) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("10-Band Equalizer", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Preset: ${prefs.eqPresetName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = SonicaAmber
                        )
                    }
                    Switch(checked = prefs.eqEnabled, onCheckedChange = onToggleEnabled)
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(EqPresets.ALL, key = { it.name }) { preset ->
                        FilterChip(
                            selected = prefs.eqPresetName == preset.name,
                            onClick = { onSelectPreset(preset) },
                            label = { Text(preset.name) }
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Preamp",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(52.dp)
                    )
                    Slider(
                        value = prefs.eqPreampDb,
                        onValueChange = onPreampChange,
                        valueRange = -12f..12f,
                        enabled = prefs.eqEnabled,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = String.format(Locale.US, "%+.1f dB", prefs.eqPreampDb),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.width(58.dp)
                    )
                }
            }

            items(10) { bandIndex ->
                val gain = prefs.eqBandGainsDb.getOrElse(bandIndex) { 0f }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "${EqPresets.BAND_LABELS[bandIndex]}Hz",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(52.dp)
                    )
                    Slider(
                        value = gain,
                        onValueChange = { onBandGainChange(bandIndex, it) },
                        valueRange = -12f..12f,
                        enabled = prefs.eqEnabled,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = String.format(Locale.US, "%+.1f", gain),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.width(44.dp)
                    )
                }
            }

            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}
