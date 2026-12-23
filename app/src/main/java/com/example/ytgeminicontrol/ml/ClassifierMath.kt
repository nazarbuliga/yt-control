package com.example.ytgeminicontrol.ml

import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Pure Kotlin math helpers for local E5 embedding pooling and logistic regression scoring.
 */
object ClassifierMath {

    private const val MIN_NORM = 1e-12

    /**
     * Computes attention-masked mean pooling over token hidden states and returns
     * the L2-normalized embedding vector.
     */
    fun meanPoolAndL2Normalize(
        hiddenStates: Array<FloatArray>,
        attentionMask: LongArray
    ): FloatArray {
        if (hiddenStates.isEmpty()) return FloatArray(0)
        val hiddenDim = hiddenStates[0].size
        if (hiddenDim == 0) return FloatArray(0)

        val seqLen = minOf(hiddenStates.size, attentionMask.size)
        val pooled = DoubleArray(hiddenDim)
        var maskSum = 0.0

        for (t in 0 until seqLen) {
            if (attentionMask[t] == 0L) continue
            val tokenVec = hiddenStates[t]
            val dims = minOf(hiddenDim, tokenVec.size)
            for (d in 0 until dims) {
                pooled[d] += tokenVec[d].toDouble()
            }
            maskSum += 1.0
        }

        if (maskSum == 0.0) {
            return FloatArray(hiddenDim)
        }

        var sumSquares = 0.0
        for (d in 0 until hiddenDim) {
            val meanVal = pooled[d] / maskSum
            pooled[d] = meanVal
            sumSquares += meanVal * meanVal
        }

        val norm = sqrt(sumSquares)
        val result = FloatArray(hiddenDim)
        if (norm > MIN_NORM) {
            for (d in 0 until hiddenDim) {
                result[d] = (pooled[d] / norm).toFloat()
            }
        }
        return result
    }

    /**
     * Computes `dot(embedding, weights) + bias` using double accumulation for precision.
     */
    fun dotProductPlusBias(
        embedding: FloatArray,
        weights: FloatArray,
        bias: Float
    ): Float {
        require(embedding.size == weights.size) {
            "Embedding dimension (${embedding.size}) does not match weights dimension (${weights.size})"
        }
        var sum = bias.toDouble()
        for (i in embedding.indices) {
            sum += embedding[i].toDouble() * weights[i].toDouble()
        }
        return sum.toFloat()
    }

    /**
     * Numerically stable logistic sigmoid function.
     */
    fun sigmoid(logit: Float): Float {
        if (logit.isNaN()) return Float.NaN
        val x = logit.toDouble()
        return if (x >= 0.0) {
            (1.0 / (1.0 + exp(-x))).toFloat()
        } else {
            val expX = exp(x)
            (expX / (1.0 + expX)).toFloat()
        }
    }

    /**
     * Maps a predicted allow-probability to a cascade decision.
     */
    fun evaluateProbability(
        probability: Float,
        thresholdAllow: Float = LocalVideoClassifier.DEFAULT_THRESHOLD_ALLOW,
        thresholdBlock: Float = LocalVideoClassifier.DEFAULT_THRESHOLD_BLOCK
    ): LocalMlDecision {
        if (probability.isNaN()) return LocalMlDecision.UNCERTAIN
        return when {
            probability >= thresholdAllow -> LocalMlDecision.ALLOW
            probability <= thresholdBlock -> LocalMlDecision.BLOCK
            else -> LocalMlDecision.UNCERTAIN
        }
    }
}
