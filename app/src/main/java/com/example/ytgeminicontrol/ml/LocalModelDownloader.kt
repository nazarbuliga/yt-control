package com.example.ytgeminicontrol.ml

import android.content.Context
import android.util.Log
import com.example.ytgeminicontrol.data.local.DataStorePreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ModelDownloadState {
    data object Idle : ModelDownloadState
    data class Downloading(
        val progressPercent: Int,
        val downloadedMb: Float,
        val totalMb: Float
    ) : ModelDownloadState
    data object Success : ModelDownloadState
    data class Error(val message: String) : ModelDownloadState
}

/**
 * Downloads the quantized ONNX model, tokenizer, and classifier weights into `context.filesDir`
 * so the app stays lightweight on GitHub / Play Store while enabling instant offline filtering.
 */
@Singleton
class LocalModelDownloader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val localVideoClassifier: LocalVideoClassifier,
    private val preferences: DataStorePreferences
) {
    private val _state = MutableStateFlow<ModelDownloadState>(ModelDownloadState.Idle)
    val state: StateFlow<ModelDownloadState> = _state.asStateFlow()

    private data class ArtifactSpec(
        val fileName: String,
        val fallbackBytes: Long
    )

    suspend fun downloadAll(): Boolean = withContext(Dispatchers.IO) {
        if (_state.value is ModelDownloadState.Downloading) return@withContext false

        val specs = listOf(
            ArtifactSpec(LocalVideoClassifier.MODEL_FILE, FALLBACK_MODEL_BYTES),
            ArtifactSpec(LocalVideoClassifier.TOKENIZER_FILE, FALLBACK_TOKENIZER_BYTES),
            ArtifactSpec(LocalVideoClassifier.WEIGHTS_FILE, FALLBACK_WEIGHTS_BYTES)
        )
        val estimatedTotal = specs.sumOf { it.fallbackBytes }
        var completedBytes = 0L

        _state.value = ModelDownloadState.Downloading(
            progressPercent = 0,
            downloadedMb = 0f,
            totalMb = estimatedTotal / BYTES_PER_MB
        )

        return@withContext try {
            for (spec in specs) {
                val url = "$RELEASE_BASE_URL/${spec.fileName}"
                val downloaded = downloadFile(
                    url = url,
                    targetFile = File(context.filesDir, spec.fileName),
                    completedBefore = completedBytes,
                    estimatedTotal = estimatedTotal
                )
                completedBytes += downloaded
            }

            localVideoClassifier.resetRuntime()
            preferences.setUseLocalMlClassifier(true)
            _state.value = ModelDownloadState.Success
            true
        } catch (ce: CancellationException) {
            _state.value = ModelDownloadState.Idle
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Model download failed", e)
            _state.value = ModelDownloadState.Error(e.message ?: "Download failed")
            false
        }
    }

    suspend fun updateWeightsOnly(): Boolean = withContext(Dispatchers.IO) {
        if (_state.value is ModelDownloadState.Downloading) return@withContext false

        _state.value = ModelDownloadState.Downloading(
            progressPercent = 10,
            downloadedMb = 0f,
            totalMb = FALLBACK_WEIGHTS_BYTES / BYTES_PER_MB
        )

        return@withContext try {
            downloadFile(
                url = "$RELEASE_BASE_URL/${LocalVideoClassifier.WEIGHTS_FILE}",
                targetFile = File(context.filesDir, LocalVideoClassifier.WEIGHTS_FILE),
                completedBefore = 0L,
                estimatedTotal = FALLBACK_WEIGHTS_BYTES
            )
            localVideoClassifier.resetRuntime()
            _state.value = ModelDownloadState.Success
            true
        } catch (ce: CancellationException) {
            _state.value = ModelDownloadState.Idle
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Weights update failed", e)
            _state.value = ModelDownloadState.Error(e.message ?: "Update failed")
            false
        }
    }

    fun resetState() {
        if (_state.value !is ModelDownloadState.Downloading) {
            _state.value = ModelDownloadState.Idle
        }
    }

    private fun downloadFile(
        url: String,
        targetFile: File,
        completedBefore: Long,
        estimatedTotal: Long
    ): Long {
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
        val request = Request.Builder().url(url).get().build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} for ${targetFile.name}")
            }
            val body = response.body ?: throw IOException("Empty response body for ${targetFile.name}")
            val contentLen = body.contentLength()
            val effectiveTotal = if (contentLen > 0L && completedBefore == 0L && estimatedTotal <= FALLBACK_WEIGHTS_BYTES) {
                contentLen
            } else {
                estimatedTotal
            }

            var fileBytes = 0L
            var lastEmitAt = 0L
            body.byteStream().use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        fileBytes += read

                        val now = System.currentTimeMillis()
                        if (now - lastEmitAt >= 120L) {
                            lastEmitAt = now
                            val totalRead = completedBefore + fileBytes
                            val pct = ((totalRead * 100L) / effectiveTotal.coerceAtLeast(1L))
                                .toInt()
                                .coerceIn(0, 99)
                            _state.value = ModelDownloadState.Downloading(
                                progressPercent = pct,
                                downloadedMb = totalRead / BYTES_PER_MB,
                                totalMb = effectiveTotal / BYTES_PER_MB
                            )
                        }
                    }
                    output.flush()
                }
            }

            if (fileBytes <= 0L) {
                tempFile.delete()
                throw IOException("Downloaded empty file for ${targetFile.name}")
            }

            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            return fileBytes
        }
    }

    companion object {
        private const val TAG = "LocalModelDownloader"
        private const val BYTES_PER_MB = 1024f * 1024f
        private const val DEFAULT_BUFFER_SIZE = 32 * 1024

        const val RELEASE_BASE_URL = "https://github.com/nazarbuliga/yt-control/releases/download/ml-v1"
        private const val FALLBACK_MODEL_BYTES = 118_086_324L
        private const val FALLBACK_TOKENIZER_BYTES = 17_082_800L
        private const val FALLBACK_WEIGHTS_BYTES = 10_240L
    }
}
