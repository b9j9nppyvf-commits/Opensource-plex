package dev.sonica.app.core.plex

import dev.sonica.app.core.plex.model.LyricLine
import dev.sonica.app.core.plex.model.LyricsDocument

object LrcParser {
    // Matches [mm:ss.xx], [mm:ss.xxx], or [mm:ss]
    private val TIMESTAMP_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun parse(rawContent: String, forcePlainText: Boolean = false): LyricsDocument {
        val rawLines = rawContent.lines()
        if (forcePlainText) {
            return LyricsDocument(
                isSynced = false,
                lines = rawLines.map { LyricLine(timestampMs = null, text = it.trim()) }
                    .filter { it.text.isNotEmpty() }
            )
        }

        val timedLines = mutableListOf<LyricLine>()
        for (line in rawLines) {
            val matches = TIMESTAMP_REGEX.findAll(line).toList()
            if (matches.isEmpty()) continue
            val lyricText = line.replace(TIMESTAMP_REGEX, "").trim()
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
                lines = rawLines.map { LyricLine(timestampMs = null, text = it.trim()) }
                    .filter { it.text.isNotEmpty() }
            )
        }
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
