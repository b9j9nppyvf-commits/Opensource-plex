package dev.sonica.app.feature.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.sin

/**
 * Plexamp-style interactive audio waveform scrubber powered by Plex `/library/streams/{id}/levels`.
 * Falls back to a subtle synthetic envelope if a track has not yet been loudness-analyzed.
 */
@Composable
fun WaveformSeekBar(
    levels: List<Float>,
    progress: Float,
    accentColor: Color,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val bars = remember(levels) {
        if (levels.isNotEmpty()) {
            levels
        } else {
            List(72) { i ->
                val wave = 0.35f + 0.25f * sin(i * 0.45f) + 0.15f * sin(i * 1.1f)
                wave.coerceIn(0.18f, 0.85f)
            }
        }
    }

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress) }
    val activeProgress = if (isDragging) dragFraction else progress.coerceIn(0f, 1f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onSeekFraction(frac)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        dragFraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        onSeekFraction(dragFraction)
                        isDragging = false
                    },
                    onDragCancel = {
                        isDragging = false
                    }
                )
            }
    ) {
        val count = bars.size
        if (count == 0) return@Canvas
        val slotWidth = size.width / count
        val barWidth = (slotWidth * 0.62f).coerceAtLeast(2f)
        val centerY = size.height / 2f
        val maxHalfHeight = size.height * 0.46f

        bars.forEachIndexed { idx, amp ->
            val barFraction = (idx + 0.5f) / count
            val halfH = (amp.coerceIn(0.10f, 1f) * maxHalfHeight).coerceAtLeast(3f)
            val x = idx * slotWidth + (slotWidth - barWidth) / 2f
            val played = barFraction <= activeProgress
            val color = if (played) accentColor else Color.White.copy(alpha = 0.26f)

            drawRoundRect(
                color = color,
                topLeft = Offset(x, centerY - halfH),
                size = Size(barWidth, halfH * 2f),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}
