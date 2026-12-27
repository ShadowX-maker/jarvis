package com.jarvis.assistant.security.voiceid.ml

import android.content.Context
import com.jarvis.assistant.core.HttpClientPool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * Dynamic on-demand downloader for the quantized INT8 speaker embedding model
 * (`speaker_id_int8.onnx`). NEVER bundles large weights inside `src/main/assets/`.
 * Saves into `context.filesDir/models/speaker_id_int8.onnx` with size + SHA-256 verification.
 * Note: Build stays lean via `ndk { abiFilters += listOf("arm64-v8a") }` in `app/build.gradle.kts`.
 */
class VoiceModelManager(context: Context) {

    private val appContext = context.applicationContext
    private val modelsDir = File(appContext.filesDir, "models")
    private val modelFile = File(modelsDir, MODEL_FILENAME)

    sealed class DownloadState {
        data object NotDownloaded : DownloadState()
        data class Downloading(val progressPct: Int, val downloadedMb: Float, val totalMb: Float) : DownloadState()
        data class Ready(val sizeBytes: Long, val sha256Short: String) : DownloadState()
        data class Error(val message: String) : DownloadState()
    }

    private val _state = MutableStateFlow(inspectExisting())
    val state: StateFlow<DownloadState> = _state.asStateFlow()

    fun getModelFile(): File = modelFile

    fun isModelReady(): Boolean = modelFile.exists() && modelFile.length() >= MIN_VALID_BYTES

    private fun inspectExisting(): DownloadState {
        if (!isModelReady()) return DownloadState.NotDownloaded
        val hash = runCatching { sha256(modelFile).take(12) }.getOrDefault("local")
        return DownloadState.Ready(modelFile.length(), hash)
    }

    fun formatSizeMb(bytes: Long): String = String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)

    suspend fun downloadModel(
        url: String = DEFAULT_MODEL_URL,
        expectedSha256: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!url.startsWith("https://")) {
            val err = "Model URL must use HTTPS."
            _state.value = DownloadState.Error(err)
            return@withContext Result.failure(IllegalArgumentException(err))
        }
        modelsDir.mkdirs()
        val tempFile = File(modelsDir, "$MODEL_FILENAME.tmp")
        _state.value = DownloadState.Downloading(0, 0f, 0f)

        val req = Request.Builder().url(url).build()
        runCatching {
            HttpClientPool.researchClient.newBuilder()
                .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                .build()
                .newCall(req)
                .execute()
                .use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Download failed (HTTP ${resp.code}). Check URL or network.")
                    }
                    val body = resp.body ?: throw IllegalStateException("Empty download body.")
                    val total = body.contentLength().coerceAtLeast(1L)
                    var readTotal = 0L
                    val buf = ByteArray(16 * 1024)
                    body.byteStream().use { input ->
                        tempFile.outputStream().use { out ->
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                readTotal += n
                                val pct = ((readTotal * 100L) / total).toInt().coerceIn(0, 99)
                                _state.value = DownloadState.Downloading(
                                    progressPct = pct,
                                    downloadedMb = readTotal / 1_048_576f,
                                    totalMb = total / 1_048_576f
                                )
                            }
                        }
                    }
                }

            if (tempFile.length() < MIN_VALID_BYTES) {
                tempFile.delete()
                throw IllegalStateException("Downloaded file is too small to be a valid speaker model.")
            }

            val digest = sha256(tempFile)
            if (!expectedSha256.isNullOrBlank() && !digest.equals(expectedSha256.trim(), ignoreCase = true)) {
                tempFile.delete()
                throw SecurityException("Model SHA-256 integrity mismatch.")
            }

            if (modelFile.exists()) modelFile.delete()
            if (!tempFile.renameTo(modelFile)) {
                tempFile.copyTo(modelFile, overwrite = true)
                tempFile.delete()
            }
            _state.value = DownloadState.Ready(modelFile.length(), digest.take(12))
            modelFile
        }.onFailure { err ->
            runCatching { tempFile.delete() }
            _state.value = DownloadState.Error(err.message ?: "Model download failed.")
        }
    }

    fun deleteOfflineModel(): Boolean {
        val ok = runCatching {
            val tmp = File(modelsDir, "$MODEL_FILENAME.tmp")
            if (tmp.exists()) tmp.delete()
            if (modelFile.exists()) modelFile.delete() else true
        }.getOrDefault(false)
        _state.value = DownloadState.NotDownloaded
        return ok
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val MODEL_FILENAME = "speaker_id_int8.onnx"
        private const val MIN_VALID_BYTES = 256 * 1024L // 256 KB sanity floor
        const val DEFAULT_MODEL_URL =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/3dspeaker_speech_eres2net_base_sv_zh-cn_3dspeaker_16k.onnx"
    }
}
