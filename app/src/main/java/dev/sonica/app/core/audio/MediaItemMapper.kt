package dev.sonica.app.core.audio

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import dev.sonica.app.core.plex.RampParser
import dev.sonica.app.core.plex.model.MusicTrack
import dev.sonica.app.core.plex.model.TrackAudioProfile

object MediaItemMapper {
    const val EXTRA_RATING_KEY = "sonica.ratingKey"
    const val EXTRA_ALBUM_KEY = "sonica.albumKey"
    const val EXTRA_ARTIST_KEY = "sonica.artistKey"
    const val EXTRA_STREAM_URL = "sonica.streamUrl"
    const val EXTRA_THUMB_URL = "sonica.thumbUrl"
    const val EXTRA_LYRICS_KEY = "sonica.lyricsKey"
    const val EXTRA_LYRICS_FORMAT = "sonica.lyricsFormat"
    const val EXTRA_AUDIO_STREAM_ID = "sonica.audioStreamId"
    const val EXTRA_GAIN_DB = "sonica.gainDb"
    const val EXTRA_ALBUM_GAIN_DB = "sonica.albumGainDb"
    const val EXTRA_PEAK = "sonica.peak"
    const val EXTRA_ALBUM_PEAK = "sonica.albumPeak"
    const val EXTRA_LOUDNESS = "sonica.loudness"
    const val EXTRA_START_RAMP = "sonica.startRamp"
    const val EXTRA_END_RAMP = "sonica.endRamp"
    const val EXTRA_CODEC = "sonica.codec"
    const val EXTRA_BITRATE = "sonica.bitrate"
    const val EXTRA_SAMPLE_RATE = "sonica.sampleRate"
    const val EXTRA_BIT_DEPTH = "sonica.bitDepth"
    const val EXTRA_DURATION_MS = "sonica.durationMs"
    const val EXTRA_SONIC_DISTANCE = "sonica.sonicDistance"
    const val EXTRA_USER_RATING = "sonica.userRating"

    fun toMediaItem(track: MusicTrack, resolvedUri: String = track.streamUrl): MediaItem {
        val extras = Bundle().apply {
            putString(EXTRA_RATING_KEY, track.ratingKey)
            track.albumRatingKey?.let { putString(EXTRA_ALBUM_KEY, it) }
            track.artistRatingKey?.let { putString(EXTRA_ARTIST_KEY, it) }
            putString(EXTRA_STREAM_URL, track.streamUrl)
            track.thumbUrl?.let { putString(EXTRA_THUMB_URL, it) }
            track.lyricsStreamKey?.let { putString(EXTRA_LYRICS_KEY, it) }
            track.lyricsFormat?.let { putString(EXTRA_LYRICS_FORMAT, it) }
            putLong(EXTRA_DURATION_MS, track.durationMs)
            track.sonicDistance?.let { putDouble(EXTRA_SONIC_DISTANCE, it) }
            track.userRating?.let { putFloat(EXTRA_USER_RATING, it) }

            val p = track.audioProfile
            p.audioStreamId?.let { putLong(EXTRA_AUDIO_STREAM_ID, it) }
            p.gainDb?.let { putFloat(EXTRA_GAIN_DB, it) }
            p.albumGainDb?.let { putFloat(EXTRA_ALBUM_GAIN_DB, it) }
            p.peak?.let { putFloat(EXTRA_PEAK, it) }
            p.albumPeak?.let { putFloat(EXTRA_ALBUM_PEAK, it) }
            p.loudnessLufs?.let { putFloat(EXTRA_LOUDNESS, it) }
            if (p.startRamp.isNotEmpty()) {
                putString(EXTRA_START_RAMP, p.startRamp.joinToString(";") { "${it.db} ${it.seconds}" })
            }
            if (p.endRamp.isNotEmpty()) {
                putString(EXTRA_END_RAMP, p.endRamp.joinToString(";") { "${it.db} ${it.seconds}" })
            }
            p.codec?.let { putString(EXTRA_CODEC, it) }
            p.bitrateKbps?.let { putInt(EXTRA_BITRATE, it) }
            p.samplingRateHz?.let { putInt(EXTRA_SAMPLE_RATE, it) }
            p.bitDepth?.let { putInt(EXTRA_BIT_DEPTH, it) }
        }

        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setTrackNumber(track.trackNumber)
            .setDiscNumber(track.discNumber)
            .setReleaseYear(track.year)
            .setArtworkUri(track.thumbUrl?.let(Uri::parse))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setExtras(extras)
            .build()

        val builder = MediaItem.Builder()
            .setMediaId(track.ratingKey)
            .setUri(resolvedUri)
            .setMediaMetadata(metadata)

        if (resolvedUri.contains(".m3u8", ignoreCase = true)) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        return builder.build()
    }

    fun fromMediaItem(item: MediaItem): MusicTrack {
        val meta = item.mediaMetadata
        val extras = meta.extras ?: Bundle.EMPTY
        val profile = TrackAudioProfile(
            audioStreamId = if (extras.containsKey(EXTRA_AUDIO_STREAM_ID)) extras.getLong(EXTRA_AUDIO_STREAM_ID) else null,
            gainDb = if (extras.containsKey(EXTRA_GAIN_DB)) extras.getFloat(EXTRA_GAIN_DB) else null,
            albumGainDb = if (extras.containsKey(EXTRA_ALBUM_GAIN_DB)) extras.getFloat(EXTRA_ALBUM_GAIN_DB) else null,
            peak = if (extras.containsKey(EXTRA_PEAK)) extras.getFloat(EXTRA_PEAK) else null,
            albumPeak = if (extras.containsKey(EXTRA_ALBUM_PEAK)) extras.getFloat(EXTRA_ALBUM_PEAK) else null,
            loudnessLufs = if (extras.containsKey(EXTRA_LOUDNESS)) extras.getFloat(EXTRA_LOUDNESS) else null,
            startRamp = RampParser.parse(extras.getString(EXTRA_START_RAMP)),
            endRamp = RampParser.parse(extras.getString(EXTRA_END_RAMP)),
            codec = extras.getString(EXTRA_CODEC),
            bitrateKbps = if (extras.containsKey(EXTRA_BITRATE)) extras.getInt(EXTRA_BITRATE) else null,
            samplingRateHz = if (extras.containsKey(EXTRA_SAMPLE_RATE)) extras.getInt(EXTRA_SAMPLE_RATE) else null,
            bitDepth = if (extras.containsKey(EXTRA_BIT_DEPTH)) extras.getInt(EXTRA_BIT_DEPTH) else null
        )

        return MusicTrack(
            ratingKey = extras.getString(EXTRA_RATING_KEY) ?: item.mediaId,
            title = meta.title?.toString().orEmpty(),
            artist = meta.artist?.toString().orEmpty(),
            album = meta.albumTitle?.toString().orEmpty(),
            albumRatingKey = extras.getString(EXTRA_ALBUM_KEY),
            artistRatingKey = extras.getString(EXTRA_ARTIST_KEY),
            trackNumber = meta.trackNumber ?: 0,
            discNumber = meta.discNumber ?: 1,
            durationMs = extras.getLong(EXTRA_DURATION_MS, 0L),
            year = meta.releaseYear,
            thumbUrl = extras.getString(EXTRA_THUMB_URL) ?: meta.artworkUri?.toString(),
            streamUrl = extras.getString(EXTRA_STREAM_URL) ?: item.localConfiguration?.uri?.toString().orEmpty(),
            lyricsStreamKey = extras.getString(EXTRA_LYRICS_KEY),
            lyricsFormat = extras.getString(EXTRA_LYRICS_FORMAT),
            userRating = if (extras.containsKey(EXTRA_USER_RATING)) extras.getFloat(EXTRA_USER_RATING) else null,
            sonicDistance = if (extras.containsKey(EXTRA_SONIC_DISTANCE)) extras.getDouble(EXTRA_SONIC_DISTANCE) else null,
            audioProfile = profile
        )
    }
}
