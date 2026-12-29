package com.jarvis.assistant.media.gallery.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Native SQLite index store for Smart Gallery Brain (zero Room dependency).
 */
class GalleryIndexDao private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS gallery_index (
                media_id INTEGER PRIMARY KEY,
                uri TEXT NOT NULL,
                display_name TEXT NOT NULL,
                bucket_name TEXT NOT NULL,
                date_taken_ms INTEGER NOT NULL,
                date_added_sec INTEGER NOT NULL,
                size_bytes INTEGER NOT NULL,
                width INTEGER NOT NULL,
                height INTEGER NOT NULL,
                ocr_text TEXT NOT NULL DEFAULT '',
                labels TEXT NOT NULL DEFAULT '',
                d_hash TEXT NOT NULL DEFAULT '',
                blur_score REAL NOT NULL DEFAULT 0,
                brightness_score REAL NOT NULL DEFAULT 0,
                is_screenshot INTEGER NOT NULL DEFAULT 0,
                has_sensitive_text INTEGER NOT NULL DEFAULT 0,
                latitude REAL,
                longitude REAL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_gallery_date_taken ON gallery_index(date_taken_ms DESC)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_gallery_bucket ON gallery_index(bucket_name)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS gallery_index")
        onCreate(db)
    }

    fun upsertAll(entries: List<GalleryIndexEntity>) {
        if (entries.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (e in entries) {
                val cv = ContentValues().apply {
                    put("media_id", e.mediaId)
                    put("uri", e.uri)
                    put("display_name", e.displayName)
                    put("bucket_name", e.bucketName)
                    put("date_taken_ms", e.dateTakenMs)
                    put("date_added_sec", e.dateAddedSec)
                    put("size_bytes", e.sizeBytes)
                    put("width", e.width)
                    put("height", e.height)
                    put("ocr_text", e.ocrText)
                    put("labels", e.labels)
                    put("d_hash", e.dHash)
                    put("blur_score", e.blurScore)
                    put("brightness_score", e.brightnessScore)
                    put("is_screenshot", if (e.isScreenshot) 1 else 0)
                    put("has_sensitive_text", if (e.hasSensitiveText) 1 else 0)
                    if (e.latitude != null) put("latitude", e.latitude) else putNull("latitude")
                    if (e.longitude != null) put("longitude", e.longitude) else putNull("longitude")
                }
                db.insertWithOnConflict("gallery_index", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getLastIndexedDateAddedSec(): Long = runCatching {
        readableDatabase.rawQuery("SELECT MAX(date_added_sec) FROM gallery_index", null).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
        }
    }.getOrDefault(0L)

    fun count(): Int = runCatching {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM gallery_index", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }.getOrDefault(0)

    fun getRecent(limit: Int = 250): List<GalleryIndexEntity> = query(
        "SELECT * FROM gallery_index ORDER BY date_taken_ms DESC LIMIT ?",
        arrayOf(limit.toString())
    )

    fun getScreenshots(limit: Int = 150): List<GalleryIndexEntity> = query(
        "SELECT * FROM gallery_index WHERE is_screenshot = 1 ORDER BY date_taken_ms DESC LIMIT ?",
        arrayOf(limit.toString())
    )

    fun getSensitive(limit: Int = 100): List<GalleryIndexEntity> = query(
        "SELECT * FROM gallery_index WHERE has_sensitive_text = 1 ORDER BY date_taken_ms DESC LIMIT ?",
        arrayOf(limit.toString())
    )

    fun findByNameOrId(queryText: String): GalleryIndexEntity? {
        val trimmed = queryText.trim()
        if (trimmed.isEmpty()) return null
        val asId = trimmed.toLongOrNull()
        if (asId != null) {
            return query("SELECT * FROM gallery_index WHERE media_id = ? LIMIT 1", arrayOf(asId.toString())).firstOrNull()
        }
        val like = "%$trimmed%"
        return query(
            "SELECT * FROM gallery_index WHERE display_name LIKE ? OR ocr_text LIKE ? OR labels LIKE ? ORDER BY date_taken_ms DESC LIMIT 1",
            arrayOf(like, like, like)
        ).firstOrNull()
    }

    fun deleteByMediaId(mediaId: Long) {
        runCatching {
            writableDatabase.delete("gallery_index", "media_id = ?", arrayOf(mediaId.toString()))
        }
    }

    private fun query(sql: String, args: Array<String>? = null): List<GalleryIndexEntity> {
        val out = mutableListOf<GalleryIndexEntity>()
        runCatching {
            readableDatabase.rawQuery(sql, args).use { c ->
                while (c.moveToNext()) out.add(readCursor(c))
            }
        }
        return out
    }

    private fun readCursor(c: Cursor): GalleryIndexEntity = GalleryIndexEntity(
        mediaId = c.getLong(c.getColumnIndexOrThrow("media_id")),
        uri = c.getString(c.getColumnIndexOrThrow("uri")),
        displayName = c.getString(c.getColumnIndexOrThrow("display_name")),
        bucketName = c.getString(c.getColumnIndexOrThrow("bucket_name")),
        dateTakenMs = c.getLong(c.getColumnIndexOrThrow("date_taken_ms")),
        dateAddedSec = c.getLong(c.getColumnIndexOrThrow("date_added_sec")),
        sizeBytes = c.getLong(c.getColumnIndexOrThrow("size_bytes")),
        width = c.getInt(c.getColumnIndexOrThrow("width")),
        height = c.getInt(c.getColumnIndexOrThrow("height")),
        ocrText = c.getString(c.getColumnIndexOrThrow("ocr_text")),
        labels = c.getString(c.getColumnIndexOrThrow("labels")),
        dHash = c.getString(c.getColumnIndexOrThrow("d_hash")),
        blurScore = c.getFloat(c.getColumnIndexOrThrow("blur_score")),
        brightnessScore = c.getFloat(c.getColumnIndexOrThrow("brightness_score")),
        isScreenshot = c.getInt(c.getColumnIndexOrThrow("is_screenshot")) == 1,
        hasSensitiveText = c.getInt(c.getColumnIndexOrThrow("has_sensitive_text")) == 1,
        latitude = if (c.isNull(c.getColumnIndexOrThrow("latitude"))) null else c.getDouble(c.getColumnIndexOrThrow("latitude")),
        longitude = if (c.isNull(c.getColumnIndexOrThrow("longitude"))) null else c.getDouble(c.getColumnIndexOrThrow("longitude"))
    )

    companion object {
        private const val DB_NAME = "friday_gallery_index.db"
        private const val DB_VERSION = 1

        @Volatile
        private var instance: GalleryIndexDao? = null

        fun getInstance(context: Context): GalleryIndexDao =
            instance ?: synchronized(this) {
                instance ?: GalleryIndexDao(context.applicationContext).also { instance = it }
            }
    }
}
