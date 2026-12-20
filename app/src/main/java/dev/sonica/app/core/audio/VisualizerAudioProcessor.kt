package dev.sonica.app.core.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

data class VisualizerFrame(
    val spectrum: FloatArray = FloatArray(32),
    val waveform: FloatArray = FloatArray(64),
    val leftRms: Float = 0f,
    val rightRms: Float = 0f
)

object VisualizerBus {
    private val _frames = MutableStateFlow(VisualizerFrame())
    val frames: StateFlow<VisualizerFrame> = _frames.asStateFlow()

    @Volatile
    var active: Boolean = false

    fun publish(frame: VisualizerFrame) {
        _frames.value = frame
    }

    fun clear() {
        _frames.value = VisualizerFrame()
    }
}

/**
 * Pure Kotlin 256-point Radix-2 FFT for zero-permission audio visualization.
 */
object FastFft {
    const val SIZE = 256

    fun computeSpectrumBands(monoSamples: FloatArray, bandCount: Int = 32): FloatArray {
        val real = DoubleArray(SIZE)
        val imag = DoubleArray(SIZE)
        val n = minOf(monoSamples.size, SIZE)
        // Hann window
        for (i in 0 until n) {
            val w = 0.5 * (1.0 - cos(2.0 * PI * i / (SIZE - 1)))
            real[i] = monoSamples[i].toDouble() * w
        }

        // Bit-reversal permutation
        var j = 0
        for (i in 1 until SIZE) {
            var bit = SIZE shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }

        // Cooley-Tukey butterflies
        var len = 2
        while (len <= SIZE) {
            val ang = -2.0 * PI / len
            val wLenR = cos(ang)
            val wLenI = sin(ang)
            var i = 0
            while (i < SIZE) {
                var wR = 1.0
                var wI = 0.0
                for (k in 0 until len / 2) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val vR = real[i + k + len / 2] * wR - imag[i + k + len / 2] * wI
                    val vI = real[i + k + len / 2] * wI + imag[i + k + len / 2] * wR
                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[i + k + len / 2] = uR - vR
                    imag[i + k + len / 2] = uI - vI
                    val nextWR = wR * wLenR - wI * wLenI
                    wI = wR * wLenI + wI * wLenR
                    wR = nextWR
                }
                i += len
            }
            len = len shl 1
        }

        // Group half-spectrum (1..127) logarithmically into [bandCount] bars
        val bands = FloatArray(bandCount)
        val maxBin = SIZE / 2 - 1
        for (b in 0 until bandCount) {
            val startF = Math.pow(maxBin.toDouble(), b.toDouble() / bandCount).toInt().coerceIn(1, maxBin)
            val endF = Math.pow(maxBin.toDouble(), (b + 1).toDouble() / bandCount).toInt().coerceIn(startF, maxBin)
            var sum = 0.0
            var count = 0
            for (bin in startF..endF) {
                val mag = sqrt(real[bin] * real[bin] + imag[bin] * imag[bin]) / (SIZE / 2.0)
                sum += mag
                count++
            }
            val avg = if (count > 0) sum / count else 0.0
            val dbNorm = (ln(1.0 + avg * 24.0) / ln(25.0)).toFloat().coerceIn(0f, 1f)
            bands[b] = dbNorm
        }
        return bands
    }
}

/**
 * Pass-through Media3 AudioProcessor that taps PCM samples at ~30 FPS for reactive visualizers
 * without requiring RECORD_AUDIO permission.
 */
@OptIn(UnstableApi::class)
class VisualizerAudioProcessor : BaseAudioProcessor() {

    private val monoRing = FloatArray(FastFft.SIZE)
    private var ringIdx = 0
    private var lastPublishMs = 0L
    private var smoothedSpectrum = FloatArray(32)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        return when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> inputAudioFormat
            else -> AudioProcessor.AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val outputBuffer = replaceOutputBuffer(remaining)
        if (!VisualizerBus.active) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        val dup = inputBuffer.asReadOnlyBuffer()
        outputBuffer.put(inputBuffer)
        outputBuffer.flip()

        val now = System.currentTimeMillis()
        if (now - lastPublishMs < 33L) return
        lastPublishMs = now

        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        var leftSq = 0.0
        var rightSq = 0.0
        var frameCount = 0

        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                while (dup.remaining() >= 2 * channels && frameCount < FastFft.SIZE) {
                    val l = dup.short.toFloat() / 32768f
                    val r = if (channels >= 2) dup.short.toFloat() / 32768f else l
                    for (c in 2 until channels) {
                        if (dup.remaining() >= 2) dup.short
                    }
                    monoRing[ringIdx] = (l + r) * 0.5f
                    ringIdx = (ringIdx + 1) % FastFft.SIZE
                    leftSq += l * l
                    rightSq += r * r
                    frameCount++
                }
            }

            C.ENCODING_PCM_FLOAT -> {
                while (dup.remaining() >= 4 * channels && frameCount < FastFft.SIZE) {
                    val l = dup.float.coerceIn(-1f, 1f)
                    val r = if (channels >= 2) dup.float.coerceIn(-1f, 1f) else l
                    for (c in 2 until channels) {
                        if (dup.remaining() >= 4) dup.float
                    }
                    monoRing[ringIdx] = (l + r) * 0.5f
                    ringIdx = (ringIdx + 1) % FastFft.SIZE
                    leftSq += l * l
                    rightSq += r * r
                    frameCount++
                }
            }
        }

        if (frameCount == 0) return

        val rawSpectrum = FastFft.computeSpectrumBands(monoRing, 32)
        val nextSpectrum = FloatArray(32) { i ->
            val target = rawSpectrum[i]
            val prev = smoothedSpectrum[i]
            if (target > prev) target * 0.7f + prev * 0.3f else prev * 0.80f + target * 0.20f
        }
        smoothedSpectrum = nextSpectrum

        val waveform = FloatArray(64) { i ->
            monoRing[(i * 4) % FastFft.SIZE]
        }
        val leftRms = (sqrt(leftSq / frameCount).toFloat() * 1.8f).coerceIn(0f, 1f)
        val rightRms = (sqrt(rightSq / frameCount).toFloat() * 1.8f).coerceIn(0f, 1f)

        VisualizerBus.publish(
            VisualizerFrame(
                spectrum = nextSpectrum,
                waveform = waveform,
                leftRms = leftRms,
                rightRms = rightRms
            )
        )
    }

    override fun onFlush() {
        VisualizerBus.clear()
    }
}
