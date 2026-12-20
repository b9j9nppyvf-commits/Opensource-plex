package dev.sonica.app.core.artwork

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class MotionArtworkUrls(
    val squareHlsUrl: String?,
    val tallHlsUrl: String?
) {
    val hasAny: Boolean get() = !squareHlsUrl.isNullOrBlank() || !tallHlsUrl.isNullOrBlank()
}

data class CachedMotionArtwork(
    val urls: MotionArtworkUrls,
    val fetchedAtMs: Long
)

class MotionArtworkCacheDb(context: Context) :
    SQLiteOpenHelper(context, "sonica_motion_art.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE motion_artwork (
                cache_key TEXT PRIMARY KEY,
                square_url TEXT,
                tall_url TEXT,
                fetched_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS motion_artwork")
        onCreate(db)
    }

    fun get(cacheKey: String): CachedMotionArtwork? {
        readableDatabase.query(
            "motion_artwork",
            arrayOf("square_url", "tall_url", "fetched_at_ms"),
            "cache_key = ?",
            arrayOf(cacheKey),
            null,
            null,
            null
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            val square = cursor.getString(0)
            val tall = cursor.getString(1)
            val fetchedAt = cursor.getLong(2)
            return CachedMotionArtwork(
                urls = MotionArtworkUrls(squareHlsUrl = square, tallHlsUrl = tall),
                fetchedAtMs = fetchedAt
            )
        }
    }

    fun put(cacheKey: String, urls: MotionArtworkUrls, fetchedAtMs: Long = System.currentTimeMillis()) {
        val values = ContentValues().apply {
            put("cache_key", cacheKey)
            put("square_url", urls.squareHlsUrl)
            put("tall_url", urls.tallHlsUrl)
            put("fetched_at_ms", fetchedAtMs)
        }
        writableDatabase.insertWithOnConflict(
            "motion_artwork",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }
}
