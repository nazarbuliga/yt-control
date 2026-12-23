package com.example.ytgeminicontrol.ml

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.Log
import com.example.ytgeminicontrol.domain.model.VideoInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.LongBuffer
import javax.inject.Inject
import javax.inject.Singleton

enum class LocalMlDecision {
    ALLOW,
    BLOCK,
    UNCERTAIN
}

data class LocalMlResult(
    val probability: Float,
    val decision: LocalMlDecision
)

/**
 * Deserialized logistic regression weights exported by `ml/train_classifier.py`.
 */
data class ClassifierWeights(
    val weights: FloatArray,
    val bias: Float,
    val thresholdAllow: Float,
    val thresholdBlock: Float,
    val embeddingDim: Int,
    val model: String?
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ClassifierWeights) return false
        return weights.contentEquals(other.weights) &&
            bias == other.bias &&
            thresholdAllow == other.thresholdAllow &&
            thresholdBlock == other.thresholdBlock &&
            embeddingDim == other.embeddingDim &&
            model == other.model
    }

    override fun hashCode(): Int {
        var result = weights.contentHashCode()
        result = 31 * result + bias.hashCode()
        result = 31 * result + thresholdAllow.hashCode()
        result = 31 * result + thresholdBlock.hashCode()
        result = 31 * result + embeddingDim
        result = 31 * result + (model?.hashCode() ?: 0)
        return result
    }

    @Serializable
    private data class WeightsDto(
        val weights: List<Float>,
        val bias: Float,
        @SerialName("threshold_allow") val thresholdAllow: Float = LocalVideoClassifier.DEFAULT_THRESHOLD_ALLOW,
        @SerialName("threshold_block") val thresholdBlock: Float = LocalVideoClassifier.DEFAULT_THRESHOLD_BLOCK,
        @SerialName("embedding_dim") val embeddingDim: Int? = null,
        val model: String? = null
    )

    companion object {
        private val jsonParser = Json {
            ignoreUnknownKeys = true
        }

        fun parse(rawJson: String): ClassifierWeights? {
            return try {
            val dto = jsonParser.decodeFromString(WeightsDto.serializer(), rawJson)
            if (dto.weights.isEmpty()) return null
            if (!dto.bias.isFinite()) return null
            if (dto.embeddingDim != null && dto.embeddingDim != dto.weights.size) return null
            if (!dto.thresholdAllow.isFinite() || !dto.thresholdBlock.isFinite()) return null
            if (dto.thresholdBlock !in 0f..1f || dto.thresholdAllow !in 0f..1f) return null
            if (dto.thresholdBlock >= dto.thresholdAllow) return null

            val weightsArray = FloatArray(dto.weights.size)
            for (i in dto.weights.indices) {
                val w = dto.weights[i]
                if (!w.isFinite()) return null
                weightsArray[i] = w
            }

            ClassifierWeights(
                weights = weightsArray,
                bias = dto.bias,
                thresholdAllow = dto.thresholdAllow,
                thresholdBlock = dto.thresholdBlock,
                embeddingDim = dto.embeddingDim ?: weightsArray.size,
                model = dto.model
            )
            } catch (_: Exception) {
                null
            }
        }
    }
}

/**
 * On-device multilingual E5-small + logistic regression classifier executed via ONNX Runtime.
 *
 * Looks up model artifacts in `context.filesDir` first (allowing hot updates without rebuilding
 * the APK) and falls back to `context.assets`. All failures return `null` safely without crashing.
 */
@Singleton
class LocalVideoClassifier @Inject constructor(
    @ApplicationContext private val context: Context
) {

    private data class ArtifactSignature(
        val model: String,
        val tokenizer: String,
        val weights: String
    )

    private class LoadedRuntime(
        val signature: ArtifactSignature,
        val env: OrtEnvironment,
        val session: OrtSession,
        val tokenizer: E5Tokenizer,
        val weights: ClassifierWeights,
        val acceptsTokenTypeIds: Boolean
    )

    private val mutex = Mutex()

    @Volatile
    private var runtime: LoadedRuntime? = null
    private var lastFailedSignature: ArtifactSignature? = null

    /**
     * Safely checks whether all 3 required ML files are present in `filesDir` or `assets`.
     */
    fun isModelAvailable(): Boolean = try {
        val assetNames = runCatching { context.assets.list("")?.toSet().orEmpty() }.getOrDefault(emptySet())
        REQUIRED_FILES.all { fileName ->
            isAvailableInFilesDir(fileName) || assetNames.contains(fileName)
        }
    } catch (_: Exception) {
        false
    }

    /**
     * Classifies a video on [Dispatchers.Default]. Returns `null` if artifacts are missing or
     * if initialization/inference fails.
     */
    suspend fun classify(video: VideoInfo): LocalMlResult? = withContext(Dispatchers.Default) {
        try {
            val loaded = ensureInitialized() ?: return@withContext null
            val formattedText = "passage: ${video.title.trim()} | ${video.channel.trim()}"
            val encoded = loaded.tokenizer.encode(formattedText, MAX_SEQ_LENGTH)
            val seqLen = encoded.inputIds.size.toLong()
            val shape = longArrayOf(1L, seqLen)

            val inputs = HashMap<String, OnnxTensor>(3)
            try {
                inputs[INPUT_IDS] = OnnxTensor.createTensor(loaded.env, LongBuffer.wrap(encoded.inputIds), shape)
                inputs[ATTENTION_MASK] = OnnxTensor.createTensor(loaded.env, LongBuffer.wrap(encoded.attentionMask), shape)
                if (loaded.acceptsTokenTypeIds) {
                    inputs[TOKEN_TYPE_IDS] = OnnxTensor.createTensor(loaded.env, LongBuffer.wrap(encoded.tokenTypeIds), shape)
                }

                loaded.session.run(inputs).use { result ->
                    val hiddenStates = extractHiddenStates(result) ?: run {
                        Log.w(TAG, "Unexpected ONNX output format for $MODEL_FILE")
                        return@withContext null
                    }

                    val embedding = ClassifierMath.meanPoolAndL2Normalize(
                        hiddenStates = hiddenStates,
                        attentionMask = encoded.attentionMask
                    )
                    if (embedding.size != loaded.weights.weights.size) {
                        Log.w(
                            TAG,
                            "Embedding dim (${embedding.size}) != weights dim (${loaded.weights.weights.size})"
                        )
                        return@withContext null
                    }

                    val logit = ClassifierMath.dotProductPlusBias(
                        embedding = embedding,
                        weights = loaded.weights.weights,
                        bias = loaded.weights.bias
                    )
                    val probability = ClassifierMath.sigmoid(logit)
                    val decision = ClassifierMath.evaluateProbability(
                        probability = probability,
                        thresholdAllow = loaded.weights.thresholdAllow,
                        thresholdBlock = loaded.weights.thresholdBlock
                    )
                    LocalMlResult(probability = probability, decision = decision)
                }
            } finally {
                inputs.values.forEach { tensor ->
                    runCatching { tensor.close() }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: UnsatisfiedLinkError) {
            Log.w(TAG, "ONNX Runtime native library failed to load: ${e.message}")
            null
        } catch (e: Exception) {
            Log.w(TAG, "Local ML inference failed: ${e.message}")
            null
        }
    }

    /**
     * Convenience wrapper returning only the predicted allow-probability, or `null` on failure.
     */
    suspend fun predictProbability(video: VideoInfo): Float? = classify(video)?.probability

    /**
     * Clears cached runtime state so newly downloaded model/weights files are picked up immediately.
     */
    suspend fun resetRuntime() = mutex.withLock {
        runtime?.let { closeQuietly(it) }
        runtime = null
        lastFailedSignature = null
    }

    private suspend fun ensureInitialized(): LoadedRuntime? = mutex.withLock {
        val assetNames = runCatching { context.assets.list("")?.toSet().orEmpty() }.getOrDefault(emptySet())
        val sig = resolveSignature(assetNames) ?: run {
            runtime?.let { closeQuietly(it) }
            runtime = null
            lastFailedSignature = null
            return@withLock null
        }

        val current = runtime
        if (current != null && current.signature == sig) {
            return@withLock current
        }

        if (lastFailedSignature == sig) {
            return@withLock null
        }

        current?.let { closeQuietly(it) }
        runtime = null

        var createdSession: OrtSession? = null
        try {
            val weightsJson = readTextArtifact(WEIGHTS_FILE) ?: run {
                Log.w(TAG, "Missing $WEIGHTS_FILE")
                lastFailedSignature = sig
                return@withLock null
            }
            val parsedWeights = ClassifierWeights.parse(weightsJson) ?: run {
                Log.w(TAG, "Invalid $WEIGHTS_FILE format")
                lastFailedSignature = sig
                return@withLock null
            }

            val tokenizer = loadTokenizer() ?: run {
                Log.w(TAG, "Failed to parse $TOKENIZER_FILE")
                lastFailedSignature = sig
                return@withLock null
            }

            val modelFile = resolveModelFileForSession() ?: run {
                Log.w(TAG, "Missing $MODEL_FILE")
                lastFailedSignature = sig
                return@withLock null
            }

            val env = OrtEnvironment.getEnvironment()
            val sessionOptions = OrtSession.SessionOptions().apply {
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                setIntraOpNumThreads(2)
            }
            createdSession = sessionOptions.use { opts ->
                env.createSession(modelFile.absolutePath, opts)
            }

            val acceptsTokenTypeIds = createdSession.inputNames.contains(TOKEN_TYPE_IDS)
            val loaded = LoadedRuntime(
                signature = sig,
                env = env,
                session = createdSession,
                tokenizer = tokenizer,
                weights = parsedWeights,
                acceptsTokenTypeIds = acceptsTokenTypeIds
            )
            runtime = loaded
            lastFailedSignature = null
            loaded
        } catch (ce: CancellationException) {
            runCatching { createdSession?.close() }
            throw ce
        } catch (e: UnsatisfiedLinkError) {
            runCatching { createdSession?.close() }
            Log.w(TAG, "Failed to initialize ONNX Runtime native library: ${e.message}")
            lastFailedSignature = sig
            null
        } catch (e: Exception) {
            runCatching { createdSession?.close() }
            Log.w(TAG, "Failed to initialize local ML classifier: ${e.message}")
            lastFailedSignature = sig
            null
        }
    }

    private fun closeQuietly(loaded: LoadedRuntime) {
        runCatching { loaded.session.close() }
    }

    private fun isAvailableInFilesDir(fileName: String): Boolean {
        val file = File(context.filesDir, fileName)
        return file.isFile && file.length() > 0L
    }

    private fun resolveSignature(assetNames: Set<String>): ArtifactSignature? {
        val modelSig = singleArtifactSignature(MODEL_FILE, assetNames) ?: return null
        val tokenizerSig = singleArtifactSignature(TOKENIZER_FILE, assetNames) ?: return null
        val weightsSig = singleArtifactSignature(WEIGHTS_FILE, assetNames) ?: return null
        return ArtifactSignature(modelSig, tokenizerSig, weightsSig)
    }

    private fun singleArtifactSignature(fileName: String, assetNames: Set<String>): String? {
        val file = File(context.filesDir, fileName)
        if (file.isFile && file.length() > 0L) {
            return "file:${file.length()}:${file.lastModified()}"
        }
        return if (assetNames.contains(fileName)) "asset:$fileName" else null
    }

    private fun readTextArtifact(fileName: String): String? {
        val file = File(context.filesDir, fileName)
        if (file.isFile && file.length() > 0L) {
            return file.readText(Charsets.UTF_8)
        }
        return try {
            context.assets.open(fileName).bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            null
        }
    }

    private fun loadTokenizer(): E5Tokenizer? {
        val file = File(context.filesDir, TOKENIZER_FILE)
        if (file.isFile && file.length() > 0L) {
            return E5Tokenizer.fromFile(file)
        }
        return try {
            context.assets.open(TOKENIZER_FILE).use { E5Tokenizer.fromInputStream(it) }
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveModelFileForSession(): File? {
        val filesDirModel = File(context.filesDir, MODEL_FILE)
        if (filesDirModel.isFile && filesDirModel.length() > 0L) {
            return filesDirModel
        }

        val cacheDir = File(context.cacheDir, MODEL_CACHE_SUBDIR)
        if (!cacheDir.exists() && !cacheDir.mkdirs()) {
            return null
        }
        val cachedModel = File(cacheDir, MODEL_FILE)
        val stampFile = File(cacheDir, ASSET_STAMP_FILE)
        val appUpdateStamp = getAppUpdateStamp()

        if (cachedModel.isFile && cachedModel.length() > 0L &&
            stampFile.isFile && runCatching { stampFile.readText() }.getOrNull() == appUpdateStamp
        ) {
            return cachedModel
        }

        val tempFile = File(cacheDir, "$MODEL_FILE.tmp")
        return try {
            context.assets.open(MODEL_FILE).use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
            if (cachedModel.exists()) cachedModel.delete()
            if (!tempFile.renameTo(cachedModel)) {
                tempFile.copyTo(cachedModel, overwrite = true)
                tempFile.delete()
            }
            runCatching { stampFile.writeText(appUpdateStamp) }
            cachedModel
        } catch (e: Exception) {
            tempFile.delete()
            Log.w(TAG, "Failed to extract $MODEL_FILE from assets: ${e.message}")
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun getAppUpdateStamp(): String = runCatching {
        val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        pkgInfo.lastUpdateTime.toString()
    }.getOrDefault("unknown")

    @Suppress("UNCHECKED_CAST")
    private fun extractHiddenStates(result: OrtSession.Result): Array<FloatArray>? {
        val onnxValue = result.get(OUTPUT_LAST_HIDDEN_STATE).orElse(null)
            ?: if (result.size() > 0) result.get(0) else null
            ?: return null

        val raw = onnxValue.value ?: return null
        if (raw !is Array<*> || raw.isEmpty()) return null
        val firstBatch = raw[0] ?: return null
        if (firstBatch !is Array<*>) return null
        return firstBatch as? Array<FloatArray>
    }

    companion object {
        private const val TAG = "LocalVideoClassifier"
        private const val MODEL_CACHE_SUBDIR = "ml_cache"
        private const val ASSET_STAMP_FILE = "model_asset_stamp.txt"
        private const val INPUT_IDS = "input_ids"
        private const val ATTENTION_MASK = "attention_mask"
        private const val TOKEN_TYPE_IDS = "token_type_ids"
        private const val OUTPUT_LAST_HIDDEN_STATE = "last_hidden_state"

        const val MODEL_FILE = "model_quantized.onnx"
        const val TOKENIZER_FILE = "tokenizer.json"
        const val WEIGHTS_FILE = "classifier_weights.json"
        const val DEFAULT_THRESHOLD_ALLOW = 0.80f
        const val DEFAULT_THRESHOLD_BLOCK = 0.20f
        const val MAX_SEQ_LENGTH = 128

        private val REQUIRED_FILES = listOf(MODEL_FILE, TOKENIZER_FILE, WEIGHTS_FILE)
    }
}
