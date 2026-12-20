package dev.sonica.app.core.plex

import dev.sonica.app.core.plex.model.LyricLine
import dev.sonica.app.core.plex.model.LyricsDocument
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

object LrcParser {
    // Matches [mm:ss.xx], [mm:ss.xxx], or [mm:ss]
    private val TIMESTAMP_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")
    // Matches enhanced-LRC inline word timestamps like <00:12.34>
    private val INLINE_WORD_TIMESTAMP_REGEX = Regex("""<\d{1,2}:\d{2}(?:[.:]\d{1,3})?>""")
    // Matches LRC metadata tags like [ar:Artist], [ti:Title], [al:Album], [by:Author], [offset:0]
    private val LRC_METADATA_TAG_REGEX = Regex("""^\[[a-zA-Z]+:.*]$""")

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(rawContent: String, forcePlainText: Boolean = false): LyricsDocument {
        val trimmed = rawContent.trim()
        if (trimmed.isEmpty()) {
            return LyricsDocument(isSynced = false, lines = emptyList())
        }

        // 1. Plex JSON MediaContainer lyrics (returned when Accept: application/json is sent)
        if (trimmed.startsWith("{")) {
            parsePlexJson(trimmed)?.let { return it }
        }

        // 2. Plex XML MediaContainer lyrics
        if (trimmed.startsWith("<")) {
            parsePlexXml(trimmed)?.let { return it }
        }

        // 3. Plain text / LRC
        val rawLines = trimmed.lines()
        if (forcePlainText) {
            return LyricsDocument(
                isSynced = false,
                lines = rawLines
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && !LRC_METADATA_TAG_REGEX.matches(it) }
                    .map { LyricLine(timestampMs = null, text = it) }
            )
        }

        val timedLines = mutableListOf<LyricLine>()
        for (line in rawLines) {
            val cleanLine = line.trim()
            if (cleanLine.isEmpty()) continue
            val matches = TIMESTAMP_REGEX.findAll(cleanLine).toList()
            if (matches.isEmpty()) continue

            val lyricText = cleanLine
                .replace(TIMESTAMP_REGEX, "")
                .replace(INLINE_WORD_TIMESTAMP_REGEX, "")
                .replace(Regex("""\s+"""), " ")
                .trim()

            for (match in matches) {
                val minutes = match.groupValues[1].toLongOrNull() ?: continue
                val seconds = match.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = match.groupValues[3]
                val millis = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val totalMs = minutes * 60_000L + seconds * 1_000L + millis
                timedLines.add(LyricLine(timestampMs = totalMs, text = lyricText))
            }
        }

        return if (timedLines.isNotEmpty()) {
            LyricsDocument(
                isSynced = true,
                lines = timedLines.sortedBy { it.timestampMs ?: Long.MAX_VALUE }
            )
        } else {
            LyricsDocument(
                isSynced = false,
                lines = rawLines
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && !LRC_METADATA_TAG_REGEX.matches(it) }
                    .map { LyricLine(timestampMs = null, text = it) }
            )
        }
    }

    /**
     * Parses Plex's native JSON lyrics payload:
     * {
     *   "MediaContainer": {
     *     "Lyrics": [
     *       {
     *         "timed": true,
     *         "Line": [
     *           { "startOffset": 12340, "Span": [{ "text": "Hello world" }] }
     *         ]
     *       }
     *     ]
     *   }
     * }
     */
    private fun parsePlexJson(raw: String): LyricsDocument? {
        return runCatching {
            val root = json.parseToJsonElement(raw).jsonObject
            val container = root["MediaContainer"]?.jsonObject ?: root

            val lineObjects = mutableListOf<JsonObject>()

            // Standard Plex format: MediaContainer.Lyrics[].Line[]
            container["Lyrics"]?.let { lyricsElem ->
                for (lyricsObj in lyricsElem.asObjectList()) {
                    lyricsObj["Line"]?.let { lineElem ->
                        lineObjects += lineElem.asObjectList()
                    }
                }
            }

            // Alternate Plex format: MediaContainer.Line[] or MediaContainer.Mixed[].Line
            if (lineObjects.isEmpty()) {
                container["Line"]?.let { lineObjects += it.asObjectList() }
                container["Mixed"]?.let { mixedElem ->
                    for (m in mixedElem.asObjectList()) {
                        m["Line"]?.let { lineObjects += it.asObjectList() }
                    }
                }
            }

            if (lineObjects.isEmpty()) return null

            val parsedLines = mutableListOf<LyricLine>()
            var hasAnyTimestamp = false

            for (lineObj in lineObjects) {
                val startOffset = lineObj["startOffset"]?.jsonPrimitive?.longOrNull
                if (startOffset != null) hasAnyTimestamp = true

                val spansText = lineObj["Span"]?.asObjectList()
                    ?.mapNotNull { span -> span["text"]?.jsonPrimitive?.contentOrNull }
                    ?.joinToString(" ")
                    ?.replace(Regex("""\s+"""), " ")
                    ?.trim()

                val directText = lineObj["text"]?.jsonPrimitive?.contentOrNull?.trim()
                val text = (spansText ?: directText).orEmpty()

                if (text.isNotEmpty() || startOffset != null) {
                    parsedLines += LyricLine(timestampMs = startOffset, text = text)
                }
            }

            if (parsedLines.isEmpty()) return null

            LyricsDocument(
                isSynced = hasAnyTimestamp,
                lines = if (hasAnyTimestamp) {
                    parsedLines.sortedBy { it.timestampMs ?: Long.MAX_VALUE }
                } else {
                    parsedLines.filter { it.text.isNotEmpty() }
                }
            )
        }.getOrNull()
    }

    /**
     * Parses Plex's XML lyrics payload (<Line startOffset="..."><Span text="..."/></Line>).
     */
    private fun parsePlexXml(raw: String): LyricsDocument? {
        val lineBlockRegex = Regex("""<Line\b([^>]*)>(.*?)</Line>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val startOffsetRegex = Regex("""startOffset="(\d+)"""")
        val spanTextRegex = Regex("""<Span\b[^>]*\btext="([^"]*)"""")

        val matches = lineBlockRegex.findAll(raw).toList()
        if (matches.isEmpty()) return null

        val lines = mutableListOf<LyricLine>()
        var hasTimestamps = false

        for (match in matches) {
            val attrs = match.groupValues[1]
            val body = match.groupValues[2]
            val startOffset = startOffsetRegex.find(attrs)?.groupValues?.getOrNull(1)?.toLongOrNull()
            if (startOffset != null) hasTimestamps = true

            val text = spanTextRegex.findAll(body)
                .map { decodeXmlEntities(it.groupValues[1]) }
                .joinToString(" ")
                .replace(Regex("""\s+"""), " ")
                .trim()

            if (text.isNotEmpty() || startOffset != null) {
                lines += LyricLine(timestampMs = startOffset, text = text)
            }
        }

        if (lines.isEmpty()) return null
        return LyricsDocument(
            isSynced = hasTimestamps,
            lines = if (hasTimestamps) lines.sortedBy { it.timestampMs ?: Long.MAX_VALUE } else lines
        )
    }

    private fun decodeXmlEntities(input: String): String {
        return input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
    }

    private fun JsonElement.asObjectList(): List<JsonObject> = when (this) {
        is JsonArray -> mapNotNull { it as? JsonObject }
        is JsonObject -> listOf(this)
        else -> emptyList()
    }

    /**
     * Returns the index of the active lyric line for [positionMs], or -1 if before the first line.
     */
    fun findActiveLineIndex(document: LyricsDocument, positionMs: Long): Int {
        if (!document.isSynced || document.lines.isEmpty()) return -1
        var low = 0
        var high = document.lines.lastIndex
        var result = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val ts = document.lines[mid].timestampMs ?: Long.MAX_VALUE
            if (ts <= positionMs) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }
}
