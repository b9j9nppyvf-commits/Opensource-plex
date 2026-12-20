package dev.sonica.app.core.plex

import dev.sonica.app.core.plex.model.MusicTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioDiversifierTest {

    private fun track(id: String, artistId: String) = MusicTrack(
        ratingKey = id,
        title = "Track $id",
        artist = "Artist $artistId",
        album = "Album",
        albumRatingKey = "alb",
        artistRatingKey = artistId,
        trackNumber = 1,
        discNumber = 1,
        durationMs = 180_000L,
        year = 2024,
        thumbUrl = null,
        streamUrl = "https://example.com/$id",
        lyricsStreamKey = null,
        lyricsFormat = null,
        userRating = null
    )

    @Test
    fun diversifyAndShuffleByArtist_preventsBackToBackSameArtist() {
        val input = listOf(
            track("1", "A"), track("2", "A"), track("3", "A"),
            track("4", "B"), track("5", "B"), track("6", "B"),
            track("7", "C"), track("8", "C"), track("9", "C")
        )
        val result = PlexMediaClient.diversifyAndShuffleByArtist(input, seedArtistKey = "A", limit = 9)
        assertEquals(9, result.size)
        for (i in 1 until result.size) {
            assertTrue(
                "Back-to-back artist at index $i: ${result[i - 1].artistRatingKey} == ${result[i].artistRatingKey}",
                result[i - 1].artistRatingKey != result[i].artistRatingKey
            )
        }
    }
}
