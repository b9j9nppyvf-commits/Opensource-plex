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
            [00:12.50]First <00:12.80>lyric line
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
    fun parse_parsesPlexJsonMediaContainerLyrics() {
        val raw = """
            {
              "MediaContainer": {
                "size": 1,
                "Lyrics": [
                  {
                    "timed": true,
                    "Line": [
                      { "startOffset": 15200, "Span": [{ "text": "Hello" }, { "text": "world" }] },
                      { "startOffset": 21000, "Span": [{ "text": "Second line" }] }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val doc = LrcParser.parse(raw)
        assertTrue(doc.isSynced)
        assertEquals(2, doc.lines.size)
        assertEquals(15_200L, doc.lines[0].timestampMs)
        assertEquals("Hello world", doc.lines[0].text)
        assertEquals(21_000L, doc.lines[1].timestampMs)
        assertEquals("Second line", doc.lines[1].text)
    }

    @Test
    fun parse_parsesPlexXmlLyrics() {
        val raw = """
            <MediaContainer size="1">
              <Lyrics timed="1">
                <Line startOffset="8500"><Span text="We&apos;re up all night" /></Line>
                <Line startOffset="12000"><Span text="To get lucky" /></Line>
              </Lyrics>
            </MediaContainer>
        """.trimIndent()

        val doc = LrcParser.parse(raw)
        assertTrue(doc.isSynced)
        assertEquals(2, doc.lines.size)
        assertEquals(8_500L, doc.lines[0].timestampMs)
        assertEquals("We're up all night", doc.lines[0].text)
    }

    @Test
    fun parse_fallsBackToPlainTextWhenNoTimestamps() {
        val raw = "Line one\nLine two\n\nLine three"
        val doc = LrcParser.parse(raw)
        assertFalse(doc.isSynced)
        assertEquals(3, doc.lines.size)
    }
}
