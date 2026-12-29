package com.jarvis.assistant.media.gallery.engine

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import android.provider.MediaStore
import com.jarvis.assistant.media.gallery.data.GalleryIndexDao
import com.jarvis.assistant.media.gallery.data.GalleryIndexEntity
import java.util.Locale
import kotlin.math.abs

/**
 * Incremental offline `MediaStore` photo indexer.
 * Computes lightweight pure-Kotlin `dHash` (64-bit hex), Laplacian-like blur score,
 * average brightness, EXIF coordinates, and semantic bucket/filename labels with zero ML Kit bloat.
 */
object LocalPhotoIndexer {

    private const val DEFAULT_BATCH_LIMIT = 120

    data class IndexStats(
        val scannedCount: Int,
        val totalIndexedCount: Int
    )

    /**
     * Pure-Kotlin 64-bit difference hash (dHash) over a 9x8 grayscale grid.
     * Directly unit-testable on the JVM without Android Bitmap dependencies.
     */
    fun computeDHashHex(gray9x8: IntArray): String {
        if (gray9x8.size < 72) return ""
        var bits = 0UL
        for (row in 0 until 8) {
            for (col in 0 until 8) {
                val left = gray9x8[row * 9 + col]
                val right = gray9x8[row * 9 + col + 1]
                bits = (bits shl 1) or (if (left > right) 1UL else 0UL)
            }
        }
        return bits.toString(16).padStart(16, '0')
    }

    /**
     * Hamming distance between two 16-char hex dHash strings.
     */
    fun hammingDistance(hashA: String, hashB: String): Int {
        if (hashA.length != 16 || hashB.length != 16) return Int.MAX_VALUE
        val a = hashA.toULongOrNull(16) ?: return Int.MAX_VALUE
        val b = hashB.toULongOrNull(16) ?: return Int.MAX_VALUE
        return (a xor b).countOneBits()
    }

    /**
     * Pure-Kotlin Laplacian-like edge energy blur score.
     * Higher score = sharper image; values `< 18f` indicate likely blurry/motion-blurred shots.
     */
    fun computeBlurScore(luma: IntArray, width: Int, height: Int): Float {
        if (width < 3 || height < 3 || luma.size < width * height) return 0f
        var sum = 0.0
        var count = 0
        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                val idx = y * width + x
                val lap = 4 * luma[idx] -
                    luma[idx - 1] - luma[idx + 1] -
                    luma[idx - width] - luma[idx + width]
                sum += abs(lap)
                count++
            }
        }
        return if (count > 0) (sum / count).toFloat() else 0f
    }

    /**
     * Run incremental delta sync (`DATE_ADDED > lastIndexedDateAddedSec`).
     */
    fun syncIncremental(context: Context, maxItems: Int = DEFAULT_BATCH_LIMIT): IndexStats {
        val dao = GalleryIndexDao.getInstance(context)
        val lastSec = dao.getLastIndexedDateAddedSec()
        val resolver = context.contentResolver
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT
        )
        val selection = if (lastSec > 0L) "${MediaStore.Images.Media.DATE_ADDED} > ?" else null
        val selectionArgs = if (lastSec > 0L) arrayOf(lastSec.toString()) else null
        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"

        val batch = mutableListOf<GalleryIndexEntity>()
        runCatching {
            resolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val bucketCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val takenCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                val addedCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                val wCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
                val hCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)

                while (c.moveToNext() && batch.size < maxItems) {
                    val mediaId = c.getLong(idCol)
                    val displayName = c.getString(nameCol) ?: "image_$mediaId.jpg"
                    val bucket = c.getString(bucketCol) ?: "Unknown"
                    val dateAdded = c.getLong(addedCol)
                    val dateTaken = c.getLong(takenCol).let { if (it > 0L) it else dateAdded * 1000L }
                    val size = c.getLong(sizeCol)
                    val width = c.getInt(wCol)
                    val height = c.getInt(hCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, mediaId)

                    val metrics = computeBitmapMetrics(context, uri)
                    val gps = readExifLatLong(context, uri)
                    val isScreenshot = isScreenshotItem(displayName, bucket)
                    val labels = inferLabelsFromMetadata(displayName, bucket, isScreenshot)

                    batch.add(
                        GalleryIndexEntity(
                            mediaId = mediaId,
                            uri = uri.toString(),
                            displayName = displayName,
                            bucketName = bucket,
                            dateTakenMs = dateTaken,
                            dateAddedSec = dateAdded,
                            sizeBytes = size,
                            width = width,
                            height = height,
                            ocrText = "",
                            labels = labels,
                            dHash = metrics.dHash,
                            blurScore = metrics.blurScore,
                            brightnessScore = metrics.brightness,
                            isScreenshot = isScreenshot,
                            hasSensitiveText = hasSensitiveFilenameHint(displayName),
                            latitude = gps?.first,
                            longitude = gps?.second
                        )
                    )
                }
            }
        }

        if (batch.isNotEmpty()) {
            dao.upsertAll(batch)
        }
        return IndexStats(scannedCount = batch.size, totalIndexedCount = dao.count())
    }

    private data class BitmapMetrics(
        val dHash: String = "",
        val blurScore: Float = 0f,
        val brightness: Float = 0f
    )

    private fun computeBitmapMetrics(context: Context, uri: Uri): BitmapMetrics {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sample = 1
            while (maxDim / sample > 128) sample *= 2

            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return BitmapMetrics()

            try {
                // 9x8 grayscale for dHash
                val small = Bitmap.createScaledBitmap(bmp, 9, 8, true)
                val gray9x8 = IntArray(72)
                var brightnessSum = 0.0
                for (y in 0 until 8) {
                    for (x in 0 until 9) {
                        val px = small.getPixel(x, y)
                        val luma = (((px shr 16) and 0xFF) * 30 + ((px shr 8) and 0xFF) * 59 + (px and 0xFF) * 11) / 100
                        gray9x8[y * 9 + x] = luma
                        brightnessSum += luma
                    }
                }
                if (small !== bmp) small.recycle()

                // 32x32 grayscale for edge sharpness / blur score
                val edgeBmp = Bitmap.createScaledBitmap(bmp, 32, 32, true)
                val luma32 = IntArray(32 * 32)
                for (y in 0 until 32) {
                    for (x in 0 until 32) {
                        val px = edgeBmp.getPixel(x, y)
                        luma32[y * 32 + x] = (((px shr 16) and 0xFF) * 30 + ((px shr 8) and 0xFF) * 59 + (px and 0xFF) * 11) / 100
                    }
                }
                if (edgeBmp !== bmp) edgeBmp.recycle()

                BitmapMetrics(
                    dHash = computeDHashHex(gray9x8),
                    blurScore = computeBlurScore(luma32, 32, 32),
                    brightness = (brightnessSum / 72.0).toFloat()
                )
            } finally {
                bmp.recycle()
            }
        }.getOrDefault(BitmapMetrics())
    }

    private fun readExifLatLong(context: Context, uri: Uri): Pair<Double, Double>? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val exif = ExifInterface(stream)
            val coords = FloatArray(2)
            if (exif.getLatLong(coords)) coords[0].toDouble() to coords[1].toDouble() else null
        }
    }.getOrNull()

    fun isScreenshotItem(displayName: String, bucketName: String): Boolean {
        val n = displayName.lowercase(Locale.ROOT)
        val b = bucketName.lowercase(Locale.ROOT)
        return b.contains("screenshot") || n.startsWith("screenshot") || n.contains("screen_shot")
    }

    private fun inferLabelsFromMetadata(displayName: String, bucket: String, isScreenshot: Boolean): String {
        val tokens = mutableSetOf<String>()
        val combined = "$displayName $bucket".lowercase(Locale.ROOT)
        if (isScreenshot) tokens.add("screenshot")
        if (combined.contains("whatsapp")) tokens.add("whatsapp")
        if (combined.contains("camera") || combined.contains("dcim") || combined.contains("img_")) tokens.add("camera")
        if (combined.contains("scan") || combined.contains("doc") || combined.contains("camscanner") || combined.contains("note")) {
            tokens.add("document")
        }
        if (combined.contains("bill") || combined.contains("receipt") || combined.contains("invoice") || combined.contains("pay")) {
            tokens.add("receipt")
        }
        if (combined.contains("selfie")) tokens.add("selfie")
        if (combined.contains("meme")) tokens.add("meme")
        if (combined.contains("whiteboard") || combined.contains("board")) tokens.add("notes")
        return tokens.joinToString(",")
    }

    private fun hasSensitiveFilenameHint(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return listOf("otp", "password", "passcode", "card", "bank", "aadhar", "pan_").any { lower.contains(it) }
    }
}
