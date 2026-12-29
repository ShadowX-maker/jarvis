package com.jarvis.assistant.media.gallery.agi

import android.content.Context
import android.content.Intent
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.gson.JsonObject
import com.jarvis.assistant.security.domain.scanners.ExifScrubber
import java.io.File

/**
 * EXIF forensics inspector + 1-tap `Strip Metadata & Share` reusing `ExifScrubber`.
 */
object MediaForensicsLens {

    data class ExifReport(
        val uri: String,
        val cameraMake: String?,
        val cameraModel: String?,
        val dateTime: String?,
        val softwareEditor: String?,
        val width: Int,
        val height: Int,
        val latitude: Double?,
        val longitude: Double?,
        val likelyEdited: Boolean,
        val hasGpsLeak: Boolean
    ) {
        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("uri", uri)
            cameraMake?.let { addProperty("camera_make", it) }
            cameraModel?.let { addProperty("camera_model", it) }
            dateTime?.let { addProperty("date_time", it) }
            softwareEditor?.let { addProperty("software_editor", it) }
            addProperty("width", width)
            addProperty("height", height)
            addProperty("likely_edited", likelyEdited)
            addProperty("has_gps_leak", hasGpsLeak)
            if (latitude != null && longitude != null) {
                addProperty("latitude", latitude)
                addProperty("longitude", longitude)
            }
        }
    }

    private val EDITOR_HINTS = listOf(
        "photoshop", "snapseed", "lightroom", "canva", "picsart", "gimp", "pixlr", "capcut", "inshot"
    )

    fun inspect(context: Context, imageUri: Uri): ExifReport {
        return runCatching {
            context.contentResolver.openInputStream(imageUri)?.use { stream ->
                val exif = ExifInterface(stream)
                val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.takeIf { it.isNotBlank() }
                val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.takeIf { it.isNotBlank() }
                val dt = exif.getAttribute(ExifInterface.TAG_DATETIME)?.takeIf { it.isNotBlank() }
                val software = exif.getAttribute(ExifInterface.TAG_SOFTWARE)?.takeIf { it.isNotBlank() }
                val w = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
                val h = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
                val coords = FloatArray(2)
                val hasGps = exif.getLatLong(coords)
                val edited = software != null && EDITOR_HINTS.any { software.lowercase().contains(it) }

                ExifReport(
                    uri = imageUri.toString(),
                    cameraMake = make,
                    cameraModel = model,
                    dateTime = dt,
                    softwareEditor = software,
                    width = w,
                    height = h,
                    latitude = if (hasGps) coords[0].toDouble() else null,
                    longitude = if (hasGps) coords[1].toDouble() else null,
                    likelyEdited = edited,
                    hasGpsLeak = hasGps
                )
            } ?: emptyReport(imageUri)
        }.getOrElse { emptyReport(imageUri) }
    }

    /**
     * Reuses `ExifScrubber` to strip GPS/device/software metadata into a clean cache JPEG
     * and opens the Android share sheet via FileProvider.
     */
    fun stripMetadataAndShare(context: Context, imageUri: Uri): Result<File> {
        val result = ExifScrubber.scrubToCleanCacheFile(context, imageUri)
        result.onSuccess { cleanFile ->
            runCatching {
                val shareUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    cleanFile
                )
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, shareUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(
                    Intent.createChooser(intent, "Share clean photo (EXIF stripped)")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        return result
    }

    private fun emptyReport(uri: Uri) = ExifReport(
        uri = uri.toString(),
        cameraMake = null,
        cameraModel = null,
        dateTime = null,
        softwareEditor = null,
        width = 0,
        height = 0,
        latitude = null,
        longitude = null,
        likelyEdited = false,
        hasGpsLeak = false
    )
}
