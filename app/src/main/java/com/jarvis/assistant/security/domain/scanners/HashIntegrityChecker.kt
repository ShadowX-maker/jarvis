package com.jarvis.assistant.security.domain.scanners

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.security.MessageDigest

/**
 * Buffered off-main-thread SHA-256 and MD5 integrity hash checker.
 */
object HashIntegrityChecker {

    data class HashResult(
        val sha256: String,
        val md5: String,
        val matchesExpected: Boolean?
    )

    suspend fun hashUri(context: Context, uri: Uri, expectedHex: String? = null): Result<HashResult> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openInputStream(uri) ?: error("Cannot open file stream.")
            stream.use { compute(it, expectedHex) }
        }
    }

    fun compute(stream: InputStream, expectedHex: String? = null): HashResult {
        val sha = MessageDigest.getInstance("SHA-256")
        val md5 = MessageDigest.getInstance("MD5")
        val buf = ByteArray(8192)
        while (true) {
            val n = stream.read(buf)
            if (n <= 0) break
            sha.update(buf, 0, n)
            md5.update(buf, 0, n)
        }
        val shaHex = sha.digest().joinToString("") { "%02x".format(it) }
        val md5Hex = md5.digest().joinToString("") { "%02x".format(it) }
        val cleanExpected = expectedHex?.trim()?.lowercase()?.replace(":", "").orEmpty()
        val matched = if (cleanExpected.isNotEmpty()) {
            shaHex == cleanExpected || md5Hex == cleanExpected
        } else null
        return HashResult(shaHex, md5Hex, matched)
    }
}
