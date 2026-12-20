package dev.sonica.app.core.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * Real-time Media3 AudioProcessor applying Plex EBU R128 loudness leveling with
 * click-free per-sample gain smoothing and hard-clip protection.
 */
@OptIn(UnstableApi::class)
class LoudnessAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var targetGain: Float = 1.0f

    private var currentGain: Float = 1.0f

    fun setTargetGain(linearGain: Float) {
        targetGain = linearGain.coerceIn(0.05f, 4.0f)
    }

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
        val target = targetGain

        // Fast path: unity gain and already settled
        if (abs(target - 1.0f) < 0.0005f && abs(currentGain - 1.0f) < 0.0005f) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        val smoothingStep = 0.002f
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                while (inputBuffer.remaining() >= 2) {
                    currentGain += (target - currentGain) * smoothingStep
                    val sample = inputBuffer.short.toFloat() * currentGain
                    val clamped = sample.coerceIn(Short.MIN_VALUE.toFloat(), Short.MAX_VALUE.toFloat())
                    outputBuffer.putShort(clamped.toInt().toShort())
                }
            }

            C.ENCODING_PCM_FLOAT -> {
                while (inputBuffer.remaining() >= 4) {
                    currentGain += (target - currentGain) * smoothingStep
                    val sample = (inputBuffer.float * currentGain).coerceIn(-1.0f, 1.0f)
                    outputBuffer.putFloat(sample)
                }
            }
        }

        outputBuffer.flip()
    }

    override fun onFlush() {
        currentGain = targetGain
    }
}
