package com.jarvis.assistant.media.gallery.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.jarvis.assistant.media.gallery.data.GalleryIndexEntity

/**
 * Bridges discovered gallery photos into share sheets, WhatsApp draft intent,
 * and Android 11+ recoverable 30-day Trash confirmation.
 */
object SmartPhotoActionBridge {

    fun openPhoto(context: Context, item: GalleryIndexEntity): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(item.uri), "image/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    fun sharePhoto(context: Context, uri: Uri, targetPackage: String? = null): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            targetPackage?.let { setPackage(it) }
        }
        val chooser = if (targetPackage == null) {
            Intent.createChooser(intent, "Share photo").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else intent
        context.startActivity(chooser)
        true
    }.getOrDefault(false)

    fun shareToWhatsApp(context: Context, item: GalleryIndexEntity): Boolean {
        val ok = sharePhoto(context, Uri.parse(item.uri), targetPackage = "com.whatsapp")
        return if (ok) true else sharePhoto(context, Uri.parse(item.uri))
    }

    /**
     * Build a recoverable 30-day Android Trash confirmation IntentSender (API 30+).
     */
    fun createTrashRequest(context: Context, items: List<GalleryIndexEntity>): android.content.IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || items.isEmpty()) return null
        val uris = items.map { Uri.parse(it.uri) }
        return runCatching {
            MediaStore.createTrashRequest(context.contentResolver, uris, true).intentSender
        }.getOrNull()
    }
}
