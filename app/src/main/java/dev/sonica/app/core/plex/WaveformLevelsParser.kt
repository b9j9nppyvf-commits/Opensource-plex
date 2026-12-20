package dev.sonica.app.core.plex

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.math.abs

/**
 * Parses Plex `/library/streams/{id}/levels` JSON or `/library/streams/{id}/loudness` text
 * into normalized bar amplitudes (`0.10f..1.0f`) for Plexamp's waveform seekbar.
 */
object WaveformLevelsParser {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(raw: String, targetBars: Int = 80): List<Float> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()

        val rawValues: List<Float> = if (trimmed.startsWith("{")) {
            parseJsonLevels(trimmed)
        } else {
            parsePlainTextLoudness(trimmed)
        }

        if (rawValues.isEmpty()) return emptyList()

        val normalized = normalizeValues(rawValues)
        return resample(normalized, targetBars)
    }

    private fun parseJsonLevels(raw: String): List<Float> {
        return runCatching {
            val root = json.parseToJsonElement(raw).jsonObject
            val container = root["MediaContainer"]?.jsonObject ?: root
            val levels = container["Level"] as? JsonArray ?: return emptyList()
            levels.mapNotNull { elem ->
                when (elem) {
                    is JsonObject -> elem["v"]?.let { (it as? JsonPrimitive)?.floatOrNull }
                        ?: elem["value"]?.let { (it as? JsonPrimitive)?.floatOrNull }
                        ?: elem["db"]?.let { (it as? JsonPrimitive)?.floatOrNull }
                    is JsonPrimitive -> elem.floatOrNull
                    else -> null
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parsePlainTextLoudness(raw: String): List<Float> {
        return raw.split(Regex("""[\s,;]+"""))
            .mapNotNull { it.toFloatOrNull() }
    }

    private fun normalizeValues(values: List<Float>): List<Float> {
        val allNegativeOrZero = values.all { it <= 0.5f }
        if (allNegativeOrZero) {
            // dB values typically in -60..0 dB
            val minDb = (values.minOrNull() ?: -50f).coerceAtLeast(-60f)
            val maxDb = (values.maxOrNull() ?: -6f).coerceAtMost(0f)
            val span = (maxDb - minDb).takeIf { it > 1f } ?: 40f
            return values.map { db ->
                val norm = ((db - minDb) / span).coerceIn(0f, 1f)
                0.10f + norm * 0.90f
            }
        }
        val maxVal = values.maxOfOrNull { abs(it) }?.takeIf { it > 0.0001f } ?: 1f
        return values.map { v ->
            val norm = (abs(v) / maxVal).coerceIn(0f, 1f)
            0.10f + norm * 0.90f
        }
    }

    private fun resample(values: List<Float>, targetCount: Int): List<Float> {
        if (targetCount <= 0) return emptyList()
        if (values.size == targetCount) return values
        if (values.size < targetCount) {
            return List(targetCount) { idx ->
                val pos = idx.toFloat() * (values.size - 1) / (targetCount - 1).coerceAtLeast(1)
                values[pos.toInt().coerceIn(values.indices)]
            }
        }
        val bucketSize = values.size.toFloat() / targetCount
        return List(targetCount) { i ->
            val start = (i * bucketSize).toInt().coerceIn(0, values.lastIndex)
            val end = ((i + 1) * bucketSize).toInt().coerceIn(start + 1, values.size)
            var sum = 0f
            for (j in start until end) sum += values[j]
            (sum / (end - start)).coerceIn(0.10f, 1.0f)
        }
    }
}
