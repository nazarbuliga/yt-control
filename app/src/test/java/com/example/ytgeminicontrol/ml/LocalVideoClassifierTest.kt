package com.example.ytgeminicontrol.ml

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class LocalVideoClassifierTest {

    @Test
    fun `meanPoolAndL2Normalize averages only unmasked tokens and normalizes to unit length`() {
        val hiddenStates = arrayOf(
            floatArrayOf(1f, 3f, 0f),
            floatArrayOf(3f, 1f, 0f),
            floatArrayOf(100f, -100f, 50f) // masked out
        )
        val attentionMask = longArrayOf(1L, 1L, 0L)

        val pooled = ClassifierMath.meanPoolAndL2Normalize(hiddenStates, attentionMask)
        // Masked mean is [2, 2, 0]; L2 norm is sqrt(8) -> [1/sqrt(2), 1/sqrt(2), 0]
        val expected = (1.0 / sqrt(2.0)).toFloat()
        assertArrayEquals(floatArrayOf(expected, expected, 0f), pooled, 1e-5f)

        val norm = sqrt(pooled.sumOf { (it * it).toDouble() }).toFloat()
        assertEquals(1f, norm, 1e-5f)
    }

    @Test
    fun `meanPoolAndL2Normalize returns zero vector when all tokens are masked`() {
        val hiddenStates = arrayOf(
            floatArrayOf(2f, 4f),
            floatArrayOf(6f, 8f)
        )
        val attentionMask = longArrayOf(0L, 0L)

        val pooled = ClassifierMath.meanPoolAndL2Normalize(hiddenStates, attentionMask)
        assertArrayEquals(floatArrayOf(0f, 0f), pooled, 1e-6f)
    }

    @Test
    fun `meanPoolAndL2Normalize returns empty array for empty hidden states`() {
        val pooled = ClassifierMath.meanPoolAndL2Normalize(emptyArray(), longArrayOf())
        assertEquals(0, pooled.size)
    }

    @Test
    fun `dotProductPlusBias computes weighted sum accurately`() {
        val embedding = floatArrayOf(0.5f, -0.5f, 1.0f)
        val weights = floatArrayOf(2.0f, 4.0f, -1.5f)
        val bias = 0.25f

        val logit = ClassifierMath.dotProductPlusBias(embedding, weights, bias)
        // 0.5*2 + (-0.5)*4 + 1*(-1.5) + 0.25 = 1 - 2 - 1.5 + 0.25 = -2.25
        assertEquals(-2.25f, logit, 1e-6f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `dotProductPlusBias throws when vector dimensions mismatch`() {
        ClassifierMath.dotProductPlusBias(floatArrayOf(1f, 2f), floatArrayOf(1f), 0f)
    }

    @Test
    fun `sigmoid handles zero positive negative and extreme logits without NaN`() {
        assertEquals(0.5f, ClassifierMath.sigmoid(0f), 1e-6f)
        assertEquals(0.7310586f, ClassifierMath.sigmoid(1f), 1e-5f)
        assertEquals(0.26894143f, ClassifierMath.sigmoid(-1f), 1e-5f)
        assertEquals(1f, ClassifierMath.sigmoid(1000f), 1e-6f)
        assertEquals(0f, ClassifierMath.sigmoid(-1000f), 1e-6f)
        assertTrue(ClassifierMath.sigmoid(Float.NaN).isNaN())
    }

    @Test
    fun `evaluateProbability respects allow block boundaries and uncertain band`() {
        assertEquals(LocalMlDecision.ALLOW, ClassifierMath.evaluateProbability(0.80f))
        assertEquals(LocalMlDecision.ALLOW, ClassifierMath.evaluateProbability(0.95f))
        assertEquals(LocalMlDecision.BLOCK, ClassifierMath.evaluateProbability(0.20f))
        assertEquals(LocalMlDecision.BLOCK, ClassifierMath.evaluateProbability(0.05f))
        assertEquals(LocalMlDecision.UNCERTAIN, ClassifierMath.evaluateProbability(0.7999f))
        assertEquals(LocalMlDecision.UNCERTAIN, ClassifierMath.evaluateProbability(0.50f))
        assertEquals(LocalMlDecision.UNCERTAIN, ClassifierMath.evaluateProbability(0.2001f))
        assertEquals(LocalMlDecision.UNCERTAIN, ClassifierMath.evaluateProbability(Float.NaN))
    }

    @Test
    fun `evaluateProbability supports custom thresholds`() {
        assertEquals(
            LocalMlDecision.ALLOW,
            ClassifierMath.evaluateProbability(0.70f, thresholdAllow = 0.70f, thresholdBlock = 0.30f)
        )
        assertEquals(
            LocalMlDecision.BLOCK,
            ClassifierMath.evaluateProbability(0.30f, thresholdAllow = 0.70f, thresholdBlock = 0.30f)
        )
        assertEquals(
            LocalMlDecision.UNCERTAIN,
            ClassifierMath.evaluateProbability(0.50f, thresholdAllow = 0.70f, thresholdBlock = 0.30f)
        )
    }

    @Test
    fun `ClassifierWeights parses valid snake_case json from trainer`() {
        val raw = """
            {
              "weights": [0.1, -0.2, 0.3],
              "bias": -0.05,
              "threshold_allow": 0.85,
              "threshold_block": 0.15,
              "embedding_dim": 3,
              "model": "intfloat/multilingual-e5-small"
            }
        """.trimIndent()

        val parsed = ClassifierWeights.parse(raw)
        assertNotNull(parsed)
        assertArrayEquals(floatArrayOf(0.1f, -0.2f, 0.3f), parsed!!.weights, 1e-6f)
        assertEquals(-0.05f, parsed.bias, 1e-6f)
        assertEquals(0.85f, parsed.thresholdAllow, 1e-6f)
        assertEquals(0.15f, parsed.thresholdBlock, 1e-6f)
        assertEquals(3, parsed.embeddingDim)
        assertEquals("intfloat/multilingual-e5-small", parsed.model)
    }

    @Test
    fun `ClassifierWeights applies default thresholds when omitted`() {
        val raw = """{"weights": [1.0, -1.0], "bias": 0.0}"""
        val parsed = ClassifierWeights.parse(raw)
        assertNotNull(parsed)
        assertEquals(LocalVideoClassifier.DEFAULT_THRESHOLD_ALLOW, parsed!!.thresholdAllow, 1e-6f)
        assertEquals(LocalVideoClassifier.DEFAULT_THRESHOLD_BLOCK, parsed.thresholdBlock, 1e-6f)
        assertEquals(2, parsed.embeddingDim)
    }

    @Test
    fun `ClassifierWeights returns null for invalid payloads`() {
        assertNull(ClassifierWeights.parse("not json"))
        assertNull(ClassifierWeights.parse("""{"weights": [], "bias": 0.0}"""))
        assertNull(
            ClassifierWeights.parse("""{"weights": [0.1, 0.2], "bias": 0.0, "embedding_dim": 3}""")
        )
        assertNull(
            ClassifierWeights.parse("""{"weights": [0.1, 0.2], "bias": 0.0, "threshold_allow": 0.2, "threshold_block": 0.8}""")
        )
    }

    @Test
    fun `E5Tokenizer parses unigram vocab encodes with bos eos and respects maxLength`() {
        val tokenizerJson = """
            {
              "added_tokens": [
                {"id": 0, "content": "<s>"},
                {"id": 1, "content": "<pad>"},
                {"id": 2, "content": "</s>"},
                {"id": 3, "content": "<unk>"}
              ],
              "model": {
                "type": "Unigram",
                "unk_id": 3,
                "vocab": [
                  ["<s>", 0.0],
                  ["<pad>", 0.0],
                  ["</s>", 0.0],
                  ["<unk>", 0.0],
                  ["\u2581passage", -1.0],
                  [":", -1.2],
                  ["\u2581math", -0.5],
                  ["\u2581", -3.0],
                  ["m", -4.0],
                  ["a", -4.0],
                  ["t", -4.0],
                  ["h", -4.0],
                  ["|", -1.5]
                ]
              }
            }
        """.trimIndent()

        val tokenizer = E5Tokenizer.fromJson(tokenizerJson)
        assertNotNull(tokenizer)

        val encoded = tokenizer!!.encode("passage: math | zzz")
        // Expected tokens: <s>, ▁passage, :, ▁math, ▁, |, ▁, <unk>(fused zzz), </s>
        assertArrayEquals(longArrayOf(0L, 4L, 5L, 6L, 7L, 12L, 7L, 3L, 2L), encoded.inputIds)
        assertEquals(encoded.inputIds.size, encoded.attentionMask.size)
        assertTrue(encoded.attentionMask.all { it == 1L })
        assertTrue(encoded.tokenTypeIds.all { it == 0L })

        val truncated = tokenizer.encode("passage: math | zzz", maxLength = 5)
        assertEquals(5, truncated.inputIds.size)
        assertEquals(0L, truncated.inputIds.first())
        assertEquals(2L, truncated.inputIds.last())
    }

    @Test
    fun `E5Tokenizer returns null for invalid json`() {
        assertNull(E5Tokenizer.fromJson("corrupted"))
        assertNull(E5Tokenizer.fromJson("""{"model": {}}"""))
        assertNull(E5Tokenizer.fromJson("""{"model": {"vocab": []}}"""))
    }
}
