package com.jarvis.assistant.security.domain.scanners

import android.content.Context
import android.media.ExifInterface
import android.net.Uri
import java.io.File

/**
 * Strips GPS, device make/model, and capture timestamp EXIF metadata into a clean cache copy.
 * Uses built-in android.media.ExifInterface (zero extra Gradle dependencies).
 */
object ExifScrubber {

    private val STRIP_TAGS = listOf(
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP,
        ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_SOFTWARE
    )

    fun scrubToCleanCacheFile(context: Context, imageUri: Uri): Result<File> = runCatching {
        val outFile = File(context.cacheDir, "scrubbed_${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(imageUri)?.use { input ->
            outFile.outputStream().use { output -> input.copyTo(output) }
        } ?: error("Could not read image URI.")

        val exif = ExifInterface(outFile.absolutePath)
        for (tag in STRIP_TAGS) {
            exif.setAttribute(tag, null)
        }
        exif.saveAttributes()
        outFile
    }
}
