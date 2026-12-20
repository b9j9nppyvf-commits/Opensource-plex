package dev.sonica.app.core.artwork

import java.text.Normalizer

/**
 * Normalizes and scores Plex artist/album metadata against iTunes catalog results
 * to reliably locate matching Apple Music animated album covers.
 */
object AlbumMatcher {

    private val EDITION_SUFFIX_REGEX = Regex(
        """[\(\[]\s*(?:\d{1,4}(?:st|nd|rd|th)?\s+)?(deluxe|super deluxe|remaster(?:ed)?|expanded|anniversary|bonus track|special edition|explicit|clean|standard|platinum|collector'?s|limited|mix)[^)\]]*[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9\s]""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    fun normalize(input: String): String {
        val noDiacritics = Normalizer.normalize(input, Normalizer.Form.NFD)
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
        return noDiacritics
            .replace(EDITION_SUFFIX_REGEX, " ")
            .lowercase()
            .replace("&", " and ")
            .replace(NON_ALNUM_REGEX, " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }

    fun scoreMatch(
        targetArtist: String,
        targetAlbum: String,
        candidateArtist: String,
        candidateAlbum: String
    ): Double {
        val normTargetArtist = normalize(targetArtist)
        val normTargetAlbum = normalize(targetAlbum)
        val normCandArtist = normalize(candidateArtist)
        val normCandAlbum = normalize(candidateAlbum)

        if (normTargetAlbum.isEmpty() || normCandAlbum.isEmpty()) return 0.0

        val albumScore = tokenSimilarity(normTargetAlbum, normCandAlbum)
        val artistScore = if (normTargetArtist.isEmpty() || normCandArtist.isEmpty()) {
            0.5
        } else {
            tokenSimilarity(normTargetArtist, normCandArtist)
        }

        // Exact normalized match boost
        val exactBonus = if (normTargetAlbum == normCandAlbum && normTargetArtist == normCandArtist) 0.15 else 0.0
        return (albumScore * 0.65 + artistScore * 0.35 + exactBonus).coerceIn(0.0, 1.0)
    }

    private fun tokenSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.contains(b) || b.contains(a)) return 0.88
        val tokensA = a.split(' ').filter { it.isNotBlank() }.toSet()
        val tokensB = b.split(' ').filter { it.isNotBlank() }.toSet()
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0.0
        val intersection = tokensA.intersect(tokensB).size.toDouble()
        val union = tokensA.union(tokensB).size.toDouble()
        return intersection / union
    }
}
