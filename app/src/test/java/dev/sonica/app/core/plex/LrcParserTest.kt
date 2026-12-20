package dev.sonica.app.core.plex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {

    @Test
    fun parse_parsesSyncedLrcAndFindsActiveLine() {
        val raw = """
            [ti:Sample Track]
            [00:12.50]First lyric line
            [00:25.00]Second lyric line
            [01:02.250]Chorus line
        """.trimIndent()

        val doc = LrcParser.parse(raw)
        assertTrue(doc.isSynced)
        assertEquals(3, doc.lines.size)
        assertEquals(12_500L, doc.lines[0].timestampMs)
        assertEquals("First lyric line", doc.lines[0].text)
        assertEquals(62_250L, doc.lines[2].timestampMs)

        assertEquals(-1, LrcParser.findActiveLineIndex(doc, 5_000L))
        assertEquals(0, LrcParser.findActiveLineIndex(doc, 12_500L))
        assertEquals(1, LrcParser.findActiveLineIndex(doc, 40_000L))
        assertEquals(2, LrcParser.findActiveLineIndex(doc, 70_000L))
    }

    @Test
    fun parse_fallsBackToPlainTextWhenNoTimestamps() {
        val raw = "Line one\nLine two\n\nLine three"
        val doc = LrcParser.parse(raw)
        assertFalse(doc.isSynced)
        assertEquals(3, doc.lines.size)
    }
}
