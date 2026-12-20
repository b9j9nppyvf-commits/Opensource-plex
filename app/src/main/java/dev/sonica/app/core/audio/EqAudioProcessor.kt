package dev.sonica.app.core.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

data class EqPreset(
    val name: String,
    val preampDb: Float,
    val bandGainsDb: List<Float>
)

object EqPresets {
    val BAND_FREQUENCIES_HZ = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
    val BAND_LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    val ALL = listOf(
        EqPreset("Flat", 0f, listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
        EqPreset("Harman Target", -2f, listOf(3.5f, 3.0f, 1.5f, 0f, -0.5f, 0f, 1.5f, 2.5f, 1.5f, 0.5f)),
        EqPreset("Bass Boost", -3f, listOf(5.0f, 4.5f, 3.0f, 1.0f, 0f, 0f, 0f, 0f, 0.5f, 0.5f)),
        EqPreset("Vocal Clarity", -1.5f, listOf(-1.0f, -0.5f, 0f, 1.0f, 2.5f, 3.0f, 2.5f, 1.0f, 0f, 0f)),
        EqPreset("Warm & Rich", -2f, listOf(2.5f, 2.5f, 2.0f, 1.0f, 0.5f, 0f, -0.5f, -1.0f, -1.5f, -1.5f)),
        EqPreset("Electronic", -3f, listOf(4.5f, 4.0f, 1.5f, -1.0f, -1.5f, 0.5f, 2.0f, 3.0f, 3.5f, 2.5f)),
        EqPreset("Rock", -2.5f, listOf(3.0f, 2.5f, 1.0f, -1.0f, -0.5f, 1.0f, 2.5f, 3.0f, 2.5f, 1.5f)),
        EqPreset("Acoustic", -1.5f, listOf(1.5f, 1.5f, 1.0f, 0.5f, 1.0f, 1.5f, 2.0f, 2.0f, 1.5f, 1.0f)),
        EqPreset("Late Night", -2f, listOf(3.0f, 2.5f, 1.0f, 0f, 0f, 0.5f, 0.5f, 1.0f, 2.0f, 2.0f))
    )
}

/**
 * Standard Audio EQ Cookbook peaking biquad filter (Direct Form II Transposed).
 */
class BiquadFilter {
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0

    private var z1 = 0.0
    private var z2 = 0.0

    fun configurePeaking(sampleRate: Int, frequencyHz: Double, gainDb: Double, q: Double = 1.41) {
        if (sampleRate <= 0 || frequencyHz >= sampleRate * 0.49) {
            b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
            return
        }
        val a = 10.0.pow(gainDb / 40.0)
        val omega = 2.0 * PI * frequencyHz / sampleRate.toDouble()
        val sinW = sin(omega)
        val cosW = cos(omega)
        val alpha = sinW / (2.0 * q)

        val a0 = 1.0 + alpha / a
        b0 = (1.0 + alpha * a) / a0
        b1 = (-2.0 * cosW) / a0
        b2 = (1.0 - alpha * a) / a0
        a1 = (-2.0 * cosW) / a0
        a2 = (1.0 - alpha / a) / a0
    }

    fun process(sample: Double): Double {
        val out = b0 * sample + z1
        z1 = b1 * sample - a1 * out + z2
        z2 = b2 * sample - a2 * out
        return out
    }

    fun reset() {
        z1 = 0.0
        z2 = 0.0
    }
}

/**
 * Real-time 10-band peaking biquad EQ + Preamp Media3 AudioProcessor.
 */
@OptIn(UnstableApi::class)
class EqAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var enabled: Boolean = false

    @Volatile
    private var preampLinear: Double = 1.0

    @Volatile
    private var bandGainsDb: FloatArray = FloatArray(10)

    @Volatile
    private var filtersDirty: Boolean = true

    private var channelFilters: Array<Array<BiquadFilter>> = emptyArray()

    fun updateSettings(enabled: Boolean, preampDb: Float, bandGains: List<Float>) {
        this.enabled = enabled
        this.preampLinear = 10.0.pow(preampDb.coerceIn(-12f, 12f) / 20.0)
        val arr = FloatArray(10) { idx -> bandGains.getOrElse(idx) { 0f }.coerceIn(-12f, 12f) }
        this.bandGainsDb = arr
        this.filtersDirty = true
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        return when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> {
                channelFilters = Array(inputAudioFormat.channelCount) {
                    Array(10) { BiquadFilter() }
                }
                filtersDirty = true
                inputAudioFormat
            }

            else -> AudioProcessor.AudioFormat.NOT_SET
        }
    }

    private fun refreshCoefficientsIfNeeded() {
        if (!filtersDirty) return
        val sr = inputAudioFormat.sampleRate
        val gains = bandGainsDb
        for (ch in channelFilters) {
            for (b in 0 until 10) {
                ch[b].configurePeaking(sr, EqPresets.BAND_FREQUENCIES_HZ[b].toDouble(), gains[b].toDouble())
            }
        }
        filtersDirty = false
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val outputBuffer = replaceOutputBuffer(remaining)
        if (!enabled || channelFilters.isEmpty()) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        refreshCoefficientsIfNeeded()
        val channels = inputAudioFormat.channelCount
        val preamp = preampLinear

        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                var ch = 0
                while (inputBuffer.remaining() >= 2) {
                    var s = (inputBuffer.short.toDouble() / 32768.0) * preamp
                    val filters = channelFilters[ch]
                    for (b in 0 until 10) {
                        s = filters[b].process(s)
                    }
                    val outShort = (s.coerceIn(-1.0, 1.0) * 32767.0).toInt().toShort()
                    outputBuffer.putShort(outShort)
                    ch = (ch + 1) % channels
                }
            }

            C.ENCODING_PCM_FLOAT -> {
                var ch = 0
                while (inputBuffer.remaining() >= 4) {
                    var s = inputBuffer.float.toDouble() * preamp
                    val filters = channelFilters[ch]
                    for (b in 0 until 10) {
                        s = filters[b].process(s)
                    }
                    outputBuffer.putFloat(s.coerceIn(-1.0, 1.0).toFloat())
                    ch = (ch + 1) % channels
                }
            }
        }

        outputBuffer.flip()
    }

    override fun onFlush() {
        for (ch in channelFilters) {
            for (f in ch) f.reset()
        }
    }
}
