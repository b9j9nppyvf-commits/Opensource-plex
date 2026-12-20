package dev.sonica.app.feature.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sonica.app.core.audio.VisualizerBus
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class VisualizerStyle(val label: String) {
    OFF("Off"),
    SPECTRUM("Spectrum Bars"),
    OSCILLOSCOPE("Oscilloscope"),
    ORBITAL("Orbital Pulse"),
    VU_METERS("Analog VU")
}

@Composable
fun AudioVisualizerView(
    style: VisualizerStyle,
    accentColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier
) {
    DisposableEffect(style) {
        VisualizerBus.active = style != VisualizerStyle.OFF
        onDispose {
            VisualizerBus.active = false
        }
    }

    val frame by VisualizerBus.frames.collectAsStateWithLifecycle()

    Box(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.45f))
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(18.dp)) {
            when (style) {
                VisualizerStyle.OFF -> Unit

                VisualizerStyle.SPECTRUM -> {
                    val bands = frame.spectrum
                    val count = bands.size
                    val slot = size.width / count
                    val barW = (slot * 0.68f).coerceAtLeast(3f)
                    val brush = Brush.verticalGradient(
                        colors = listOf(Color.White, accentColor, secondaryColor.copy(alpha = 0.7f))
                    )
                    bands.forEachIndexed { idx, amp ->
                        val h = (amp.coerceIn(0.04f, 1f) * size.height * 0.88f)
                        val x = idx * slot + (slot - barW) / 2f
                        drawRoundRect(
                            brush = brush,
                            topLeft = Offset(x, size.height - h),
                            size = Size(barW, h),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }

                VisualizerStyle.OSCILLOSCOPE -> {
                    val wave = frame.waveform
                    if (wave.size >= 2) {
                        val path = Path()
                        val stepX = size.width / (wave.size - 1)
                        val midY = size.height / 2f
                        val scaleY = size.height * 0.42f
                        wave.forEachIndexed { idx, s ->
                            val x = idx * stepX
                            val y = midY - s * scaleY
                            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(
                            path = path,
                            color = accentColor.copy(alpha = 0.35f),
                            style = Stroke(width = 14f, cap = StrokeCap.Round)
                        )
                        drawPath(
                            path = path,
                            color = Color.White,
                            style = Stroke(width = 4.5f, cap = StrokeCap.Round)
                        )
                    }
                }

                VisualizerStyle.ORBITAL -> {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val baseR = minOf(size.width, size.height) * 0.24f
                    val bands = frame.spectrum
                    val bass = (bands.take(4).average().toFloat()).coerceIn(0f, 1f)
                    drawCircle(
                        color = accentColor.copy(alpha = 0.18f + bass * 0.28f),
                        radius = baseR * (1f + bass * 0.45f),
                        center = center
                    )
                    bands.forEachIndexed { idx, amp ->
                        val angle = (idx.toDouble() / bands.size) * 2.0 * PI
                        val innerR = baseR * (1f + bass * 0.2f)
                        val outerR = innerR + amp * baseR * 1.15f
                        val start = Offset(
                            center.x + (cos(angle) * innerR).toFloat(),
                            center.y + (sin(angle) * innerR).toFloat()
                        )
                        val end = Offset(
                            center.x + (cos(angle) * outerR).toFloat(),
                            center.y + (sin(angle) * outerR).toFloat()
                        )
                        drawLine(
                            color = if (amp > 0.6f) Color.White else accentColor,
                            start = start,
                            end = end,
                            strokeWidth = 6f,
                            cap = StrokeCap.Round
                        )
                    }
                }

                VisualizerStyle.VU_METERS -> {
                    val meterW = size.width * 0.44f
                    val meterH = size.height * 0.65f
                    val topY = (size.height - meterH) / 2f
                    listOf(
                        Offset(size.width * 0.03f, topY) to frame.leftRms,
                        Offset(size.width * 0.53f, topY) to frame.rightRms
                    ).forEach { (origin, rms) ->
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.08f),
                            topLeft = origin,
                            size = Size(meterW, meterH),
                            cornerRadius = CornerRadius(24f, 24f)
                        )
                        val pivot = Offset(origin.x + meterW / 2f, origin.y + meterH * 0.88f)
                        val needleLen = meterH * 0.68f
                        // Arc sweep from -55° to +55°
                        val angleDeg = -145.0 + rms.coerceIn(0f, 1f) * 110.0
                        val rad = Math.toRadians(angleDeg)
                        val tip = Offset(
                            pivot.x + (cos(rad) * needleLen).toFloat(),
                            pivot.y + (sin(rad) * needleLen).toFloat()
                        )
                        drawLine(
                            color = if (rms > 0.82f) Color(0xFFFF5252) else accentColor,
                            start = pivot,
                            end = tip,
                            strokeWidth = 6f,
                            cap = StrokeCap.Round
                        )
                        drawCircle(color = Color.White, radius = 10f, center = pivot)
                    }
                }
            }
        }

        Surface(
            color = Color.Black.copy(alpha = 0.45f),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp)
        ) {
            Text(
                text = "${style.label} • Tap to cycle",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.85f),
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }
}
