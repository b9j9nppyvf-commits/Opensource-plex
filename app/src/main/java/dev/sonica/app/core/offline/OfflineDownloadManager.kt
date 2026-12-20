package dev.sonica.app.core.offline

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import dev.sonica.app.core.plex.PlexTranscoder
import dev.sonica.app.core.plex.StreamQuality
import dev.sonica.app.core.plex.model.MusicTrack
import dev.sonica.app.core.plex.model.PlexServerConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

data class DownloadedTrackEntry(
    val ratingKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumRatingKey: String?,
    val thumbUrl: String?,
    val durationMs: Long,
    val localPath: String,
    val sizeBytes: Long
)

data class OfflineState(
    val downloadedTracks: Map<String, DownloadedTrackEntry> = emptyMap(),
    val activeDownloadKeys: Set<String> = emptySet(),
    val precachedKeys: Set<String> = emptySet()
) {
    val totalSizeMb: Float
        get() = downloadedTracks.values.sumOf { it.sizeBytes } / (1024f * 1024f)
}

class OfflineDownloadManager(
    context: Context,
    private val httpClient: OkHttpClient
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val offlineDir = File(appContext.filesDir, "offline_audio").apply { mkdirs() }
    private val precacheDir = File(appContext.cacheDir, "precache_audio").apply { mkdirs() }

    private val db = DownloadDbHelper(appContext)

    private val _state = MutableStateFlow(OfflineState())
    val state: StateFlow<OfflineState> = _state.asStateFlow()

    init {
        scope.launch {
            reloadFromDb()
        }
    }

    private fun reloadFromDb() {
        val entries = db.getAll().filter { File(it.localPath).exists() }
        val precached = precacheDir.listFiles()?.map { it.nameWithoutExtension }?.toSet().orEmpty()
        _state.value = OfflineState(
            downloadedTracks = entries.associateBy { it.ratingKey },
            activeDownloadKeys = _state.value.activeDownloadKeys,
            precachedKeys = precached
        )
    }

    /**
     * Returns a local `file://` URI if [ratingKey] is permanently downloaded or pre-cached.
     */
    fun resolveLocalUri(ratingKey: String): String? {
        val permanent = _state.value.downloadedTracks[ratingKey]?.localPath
        if (permanent != null && File(permanent).exists()) {
            return Uri.fromFile(File(permanent)).toString()
        }
        val cached = File(precacheDir, "$ratingKey.audio")
        if (cached.exists() && cached.length() > 1024L) {
            return Uri.fromFile(cached).toString()
        }
        return null
    }

    fun isDownloaded(ratingKey: String): Boolean = ratingKey in _state.value.downloadedTracks

    fun downloadAlbum(
        server: PlexServerConfig,
        clientIdentifier: String,
        tracks: List<MusicTrack>,
        quality: StreamQuality
    ) {
        tracks.forEach { track ->
            downloadTrack(server, clientIdentifier, track, quality)
        }
    }

    fun downloadTrack(
        server: PlexServerConfig,
        clientIdentifier: String,
        track: MusicTrack,
        quality: StreamQuality
    ) {
        if (isDownloaded(track.ratingKey) || track.ratingKey in _state.value.activeDownloadKeys) return
        scope.launch {
            _state.update { it.copy(activeDownloadKeys = it.activeDownloadKeys + track.ratingKey) }
            runCatching {
                val url = PlexTranscoder.buildDownloadUrl(server, clientIdentifier, track, quality)
                val targetFile = File(offlineDir, "${track.ratingKey}.audio")
                val tmpFile = File(offlineDir, "${track.ratingKey}.tmp")
                downloadFile(url, tmpFile)
                tmpFile.renameTo(targetFile)

                val entry = DownloadedTrackEntry(
                    ratingKey = track.ratingKey,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    albumRatingKey = track.albumRatingKey,
                    thumbUrl = track.thumbUrl,
                    durationMs = track.durationMs,
                    localPath = targetFile.absolutePath,
                    sizeBytes = targetFile.length()
                )
                db.put(entry)
                _state.update {
                    it.copy(
                        downloadedTracks = it.downloadedTracks + (track.ratingKey to entry),
                        activeDownloadKeys = it.activeDownloadKeys - track.ratingKey
                    )
                }
            }.onFailure {
                _state.update { it.copy(activeDownloadKeys = it.activeDownloadKeys - track.ratingKey) }
            }
        }
    }

    fun removeDownload(ratingKey: String) {
        scope.launch {
            _state.value.downloadedTracks[ratingKey]?.localPath?.let { File(it).delete() }
            db.delete(ratingKey)
            _state.update { it.copy(downloadedTracks = it.downloadedTracks - ratingKey) }
        }
    }

    fun clearAllDownloads() {
        scope.launch {
            offlineDir.listFiles()?.forEach { it.delete() }
            precacheDir.listFiles()?.forEach { it.delete() }
            db.clearAll()
            _state.value = OfflineState()
        }
    }

    /**
     * Plexamp-style smart queue pre-caching: quietly caches the next [count] tracks
     * in the queue so playback never stutters on flaky networks.
     */
    fun precacheUpcoming(
        server: PlexServerConfig,
        clientIdentifier: String,
        queue: List<MusicTrack>,
        currentIndex: Int,
        count: Int,
        quality: StreamQuality
    ) {
        if (count <= 0 || queue.isEmpty()) return
        val upcoming = queue.drop((currentIndex + 1).coerceAtLeast(0)).take(count)
        scope.launch {
            // Cap precache folder to 15 most recent files
            val existingFiles = precacheDir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
            if (existingFiles.size > 15) {
                existingFiles.drop(15).forEach { it.delete() }
            }

            for (track in upcoming) {
                if (resolveLocalUri(track.ratingKey) != null) continue
                runCatching {
                    val url = PlexTranscoder.buildDownloadUrl(server, clientIdentifier, track, quality)
                    val target = File(precacheDir, "${track.ratingKey}.audio")
                    val tmp = File(precacheDir, "${track.ratingKey}.tmp")
                    downloadFile(url, tmp)
                    tmp.renameTo(target)
                    _state.update { it.copy(precachedKeys = it.precachedKeys + track.ratingKey) }
                }
            }
        }
    }

    private suspend fun downloadFile(url: String, destination: File) = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).get().build()
        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) error("Download failed (${res.code})")
            val body = res.body ?: error("Empty download body")
            body.byteStream().use { input ->
                destination.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            }
        }
    }

    private class DownloadDbHelper(context: Context) :
        SQLiteOpenHelper(context, "sonica_downloads.db", null, 1) {

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE downloads (
                    rating_key TEXT PRIMARY KEY,
                    title TEXT NOT NULL,
                    artist TEXT NOT NULL,
                    album TEXT NOT NULL,
                    album_rating_key TEXT,
                    thumb_url TEXT,
                    duration_ms INTEGER NOT NULL,
                    local_path TEXT NOT NULL,
                    size_bytes INTEGER NOT NULL
                )
                """.trimIndent()
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            db.execSQL("DROP TABLE IF EXISTS downloads")
            onCreate(db)
        }

        fun getAll(): List<DownloadedTrackEntry> {
            val list = mutableListOf<DownloadedTrackEntry>()
            readableDatabase.query("downloads", null, null, null, null, null, null).use { c ->
                while (c.moveToNext()) {
                    list += DownloadedTrackEntry(
                        ratingKey = c.getString(0),
                        title = c.getString(1),
                        artist = c.getString(2),
                        album = c.getString(3),
                        albumRatingKey = c.getString(4),
                        thumbUrl = c.getString(5),
                        durationMs = c.getLong(6),
                        localPath = c.getString(7),
                        sizeBytes = c.getLong(8)
                    )
                }
            }
            return list
        }

        fun put(entry: DownloadedTrackEntry) {
            val cv = ContentValues().apply {
                put("rating_key", entry.ratingKey)
                put("title", entry.title)
                put("artist", entry.artist)
                put("album", entry.album)
                put("album_rating_key", entry.albumRatingKey)
                put("thumb_url", entry.thumbUrl)
                put("duration_ms", entry.durationMs)
                put("local_path", entry.localPath)
                put("size_bytes", entry.sizeBytes)
            }
            writableDatabase.insertWithOnConflict("downloads", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }

        fun delete(ratingKey: String) {
            writableDatabase.delete("downloads", "rating_key = ?", arrayOf(ratingKey))
        }

        fun clearAll() {
            writableDatabase.delete("downloads", null, null)
        }
    }
}
