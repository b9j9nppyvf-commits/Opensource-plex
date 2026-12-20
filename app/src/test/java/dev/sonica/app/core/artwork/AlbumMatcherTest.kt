package dev.sonica.app.core.artwork

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumMatcherTest {

    @Test
    fun normalize_stripsDeluxeAndRemasterSuffixes() {
        assertEquals(
            "random access memories",
            AlbumMatcher.normalize("Random Access Memories (10th Anniversary Edition)")
        )
        assertEquals(
            "ok computer",
            AlbumMatcher.normalize("OK Computer [2017 Remastered]")
        )
    }

    @Test
    fun scoreMatch_scoresMatchingAlbumHighAndDifferentAlbumLow() {
        val goodScore = AlbumMatcher.scoreMatch(
            targetArtist = "Daft Punk",
            targetAlbum = "Discovery (Remastered)",
            candidateArtist = "Daft Punk",
            candidateAlbum = "Discovery"
        )
        val badScore = AlbumMatcher.scoreMatch(
            targetArtist = "Daft Punk",
            targetAlbum = "Discovery",
            candidateArtist = "Radiohead",
            candidateAlbum = "Kid A"
        )

        assertTrue("Expected high score, got $goodScore", goodScore >= 0.90)
        assertTrue("Expected low score, got $badScore", badScore < 0.30)
    }
}
