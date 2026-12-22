package com.example.ytgeminicontrol.ml

import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.io.StringReader
import java.nio.charset.StandardCharsets
import java.text.Normalizer

/**
 * Tokenized output ready to feed into an ONNX E5 model.
 */
data class EncodedSequence(
    val inputIds: LongArray,
    val attentionMask: LongArray,
    val tokenTypeIds: LongArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EncodedSequence) return false
        return inputIds.contentEquals(other.inputIds) &&
            attentionMask.contentEquals(other.attentionMask) &&
            tokenTypeIds.contentEquals(other.tokenTypeIds)
    }

    override fun hashCode(): Int {
        var result = inputIds.contentHashCode()
        result = 31 * result + attentionMask.contentHashCode()
        result = 31 * result + tokenTypeIds.contentHashCode()
        return result
    }
}

/**
 * Pure Kotlin SentencePiece Unigram tokenizer (Viterbi decoding) that parses HuggingFace
 * `tokenizer.json` without native dependencies or large in-memory JSON ASTs.
 */
class E5Tokenizer internal constructor(
    private val vocabToId: HashMap<String, Int>,
    private val scores: FloatArray,
    private val maxPieceLength: Int,
    private val unkScore: Float,
    val bosId: Int,
    val padId: Int,
    val eosId: Int,
    val unkId: Int
) {

    fun encode(text: String, maxLength: Int = LocalVideoClassifier.MAX_SEQ_LENGTH): EncodedSequence {
        val safeMaxLength = maxOf(maxLength, 2)
        val maxContentTokens = safeMaxLength - 2
        val normalized = normalizeForMetaspace(text)

        val contentIds = if (normalized.isEmpty()) {
            IntArray(0)
        } else {
            val decoded = viterbiEncode(normalized)
            if (decoded.size > maxContentTokens) {
                decoded.copyOf(maxContentTokens)
            } else {
                decoded
            }
        }

        val totalLen = contentIds.size + 2
        val inputIds = LongArray(totalLen)
        val attentionMask = LongArray(totalLen) { 1L }
        val tokenTypeIds = LongArray(totalLen)

        inputIds[0] = bosId.toLong()
        for (i in contentIds.indices) {
            inputIds[i + 1] = contentIds[i].toLong()
        }
        inputIds[totalLen - 1] = eosId.toLong()

        return EncodedSequence(
            inputIds = inputIds,
            attentionMask = attentionMask,
            tokenTypeIds = tokenTypeIds
        )
    }

    private fun normalizeForMetaspace(raw: String): String {
        val collapsed = WHITESPACE_REGEX.replace(Normalizer.normalize(raw, Normalizer.Form.NFKC).trim(), " ")
        if (collapsed.isEmpty()) return ""
        return METASPACE_PREFIX + collapsed.replace(' ', METASPACE_CHAR)
    }

    private fun viterbiEncode(input: String): IntArray {
        val n = input.length
        val bestScore = DoubleArray(n + 1) { Double.NEGATIVE_INFINITY }
        val bestStart = IntArray(n + 1) { -1 }
        val bestTokenId = IntArray(n + 1) { unkId }

        bestScore[0] = 0.0

        for (start in 0 until n) {
            val baseScore = bestScore[start]
            if (baseScore == Double.NEGATIVE_INFINITY) continue

            var matchedSingleCodePoint = false
            val charLen = if (Character.isHighSurrogate(input[start]) &&
                start + 1 < n &&
                Character.isLowSurrogate(input[start + 1])
            ) {
                2
            } else {
                1
            }

            val endLimit = minOf(n, start + maxPieceLength)
            for (end in (start + 1)..endLimit) {
                val piece = input.substring(start, end)
                val id = vocabToId[piece]
                if (id != null && !isSpecialTokenId(id)) {
                    val candidateScore = baseScore + scores[id].toDouble()
                    if (candidateScore > bestScore[end]) {
                        bestScore[end] = candidateScore
                        bestStart[end] = start
                        bestTokenId[end] = id
                    }
                    if (end == start + charLen) {
                        matchedSingleCodePoint = true
                    }
                }
            }

            // Unknown code-point fallback so Viterbi can always reach the end of input.
            if (!matchedSingleCodePoint) {
                val fallbackEnd = start + charLen
                val candidateScore = baseScore + unkScore.toDouble()
                if (candidateScore > bestScore[fallbackEnd]) {
                    bestScore[fallbackEnd] = candidateScore
                    bestStart[fallbackEnd] = start
                    bestTokenId[fallbackEnd] = unkId
                }
            }
        }

        val reversed = IntArray(n)
        var outCount = 0
        var pos = n
        while (pos > 0) {
            val prev = bestStart[pos]
            if (prev < 0) {
                return intArrayOf(unkId)
            }
            reversed[outCount++] = bestTokenId[pos]
            pos = prev
        }

        // Reverse and fuse consecutive UNK tokens (matches SentencePiece/HF Unigram behavior).
        val merged = IntArray(outCount)
        var mergedCount = 0
        var prevWasUnk = false
        for (i in (outCount - 1) downTo 0) {
            val id = reversed[i]
            val isUnk = id == unkId
            if (isUnk && prevWasUnk) continue
            merged[mergedCount++] = id
            prevWasUnk = isUnk
        }
        return if (mergedCount == merged.size) merged else merged.copyOf(mergedCount)
    }

    private fun isSpecialTokenId(id: Int): Boolean =
        id == bosId || id == padId || id == eosId || id == unkId

    companion object {
        private const val METASPACE_CHAR = '\u2581'
        private const val METASPACE_PREFIX = "\u2581"
        private const val DEFAULT_BOS_ID = 0
        private const val DEFAULT_PAD_ID = 1
        private const val DEFAULT_EOS_ID = 2
        private const val DEFAULT_UNK_ID = 3
        private const val UNK_PENALTY = 10.0f
        private const val MAX_PIECE_LENGTH_CAP = 64

        private val WHITESPACE_REGEX = Regex("\\s+")

        fun fromFile(file: File): E5Tokenizer? = try {
            file.inputStream().use { fromInputStream(it) }
        } catch (_: Exception) {
            null
        }

        fun fromInputStream(inputStream: InputStream): E5Tokenizer? = try {
            BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8), 64 * 1024).use {
                fromReader(it)
            }
        } catch (_: Exception) {
            null
        }

        fun fromJson(json: String): E5Tokenizer? = try {
            fromReader(StringReader(json))
        } catch (_: Exception) {
            null
        }

        fun fromReader(reader: Reader): E5Tokenizer? {
            return try {
            val parser = StreamingJsonReader(reader)
            if (parser.peek() != '{'.code) return null

            val vocabToId = HashMap<String, Int>(262_144)
            val scoreList = FloatArrayList(262_144)
            var minScore = Float.POSITIVE_INFINITY
            var maxPieceLen = 1

            var parsedUnkId: Int? = null
            var bosId: Int? = null
            var padId: Int? = null
            var eosId: Int? = null
            var unkIdFromTokens: Int? = null
            var sawModelVocab = false

            parser.readObject { rootKey ->
                when (rootKey) {
                    "added_tokens" -> {
                        if (parser.peek() == '['.code) {
                            parser.readArray {
                                if (parser.peek() == '{'.code) {
                                    var tokenId: Int? = null
                                    var content: String? = null
                                    parser.readObject { k ->
                                        when (k) {
                                            "id" -> tokenId = parser.readNumber()?.toInt()
                                            "content" -> content = parser.readString()
                                            else -> parser.skipValue()
                                        }
                                    }
                                    if (tokenId != null && content != null) {
                                        when (content) {
                                            "<s>" -> bosId = tokenId
                                            "<pad>" -> padId = tokenId
                                            "</s>" -> eosId = tokenId
                                            "<unk>" -> unkIdFromTokens = tokenId
                                        }
                                    }
                                } else {
                                    parser.skipValue()
                                }
                            }
                        } else {
                            parser.skipValue()
                        }
                    }

                    "model" -> {
                        if (parser.peek() == '{'.code) {
                            parser.readObject { modelKey ->
                                when (modelKey) {
                                    "unk_id" -> parsedUnkId = parser.readNumber()?.toInt()
                                    "vocab" -> {
                                        if (parser.peek() == '['.code) {
                                            sawModelVocab = true
                                            var idx = 0
                                            parser.readArray {
                                                if (parser.peek() == '['.code) {
                                                    var piece: String? = null
                                                    var score = 0f
                                                    var elemIdx = 0
                                                    parser.readArray {
                                                        when (elemIdx) {
                                                            0 -> piece = parser.readString()
                                                            1 -> score = parser.readNumber()?.toFloat() ?: 0f
                                                            else -> parser.skipValue()
                                                        }
                                                        elemIdx++
                                                    }
                                                    val p = piece
                                                    if (p != null) {
                                                        if (!vocabToId.containsKey(p)) {
                                                            vocabToId[p] = idx
                                                        }
                                                        if (score.isFinite() && score < minScore) {
                                                            minScore = score
                                                        }
                                                        if (p.length in 1..MAX_PIECE_LENGTH_CAP && p.length > maxPieceLen) {
                                                            maxPieceLen = p.length
                                                        }
                                                        when (p) {
                                                            "<s>" -> if (bosId == null) bosId = idx
                                                            "<pad>" -> if (padId == null) padId = idx
                                                            "</s>" -> if (eosId == null) eosId = idx
                                                            "<unk>" -> if (unkIdFromTokens == null) unkIdFromTokens = idx
                                                        }
                                                    }
                                                    scoreList.add(score)
                                                    idx++
                                                } else {
                                                    parser.skipValue()
                                                }
                                            }
                                        } else {
                                            parser.skipValue()
                                        }
                                    }

                                    else -> parser.skipValue()
                                }
                            }
                        } else {
                            parser.skipValue()
                        }
                    }

                    else -> parser.skipValue()
                }
            }

            if (!sawModelVocab || scoreList.size == 0 || vocabToId.isEmpty()) {
                return null
            }

            val resolvedBos = bosId ?: DEFAULT_BOS_ID
            val resolvedPad = padId ?: DEFAULT_PAD_ID
            val resolvedEos = eosId ?: DEFAULT_EOS_ID
            val resolvedUnk = parsedUnkId ?: unkIdFromTokens ?: DEFAULT_UNK_ID
            val resolvedMinScore = if (minScore.isFinite()) minScore else -20.0f

            E5Tokenizer(
                vocabToId = vocabToId,
                scores = scoreList.toArray(),
                maxPieceLength = maxPieceLen,
                unkScore = resolvedMinScore - UNK_PENALTY,
                bosId = resolvedBos,
                padId = resolvedPad,
                eosId = resolvedEos,
                unkId = resolvedUnk
            )
            } catch (_: Exception) {
                null
            }
        }
    }

    private class FloatArrayList(initialCapacity: Int) {
        private var data = FloatArray(maxOf(initialCapacity, 16))
        var size: Int = 0
            private set

        fun add(value: Float) {
            if (size == data.size) {
                data = data.copyOf(data.size + (data.size shr 1))
            }
            data[size++] = value
        }

        fun toArray(): FloatArray = data.copyOf(size)
    }

    /**
     * Minimal RFC 8259 streaming JSON reader that works identically on Android ART and JVM tests.
     */
    private class StreamingJsonReader(private val reader: Reader) {
        private val buffer = CharArray(16 * 1024)
        private var bufPos = 0
        private var bufLen = 0
        private var pushed = -2

        private fun nextChar(): Int {
            if (pushed != -2) {
                val c = pushed
                pushed = -2
                return c
            }
            if (bufPos >= bufLen) {
                bufLen = reader.read(buffer)
                bufPos = 0
                if (bufLen <= 0) return -1
            }
            return buffer[bufPos++].code
        }

        private fun unread(c: Int) {
            pushed = c
        }

        private fun skipWhitespace() {
            while (true) {
                val c = nextChar()
                if (c != ' '.code && c != '\n'.code && c != '\r'.code && c != '\t'.code) {
                    if (c != -1) unread(c)
                    return
                }
            }
        }

        fun peek(): Int {
            skipWhitespace()
            val c = nextChar()
            if (c != -1) unread(c)
            return c
        }

        private fun expect(expected: Char) {
            skipWhitespace()
            val c = nextChar()
            if (c != expected.code) {
                throw IllegalArgumentException("Expected '$expected' but got ${if (c == -1) "EOF" else "'${c.toChar()}'"}")
            }
        }

        fun readObject(onEntry: (key: String) -> Unit) {
            expect('{')
            if (peek() == '}'.code) {
                nextChar()
                return
            }
            while (true) {
                val key = readString() ?: throw IllegalArgumentException("Expected object key string")
                expect(':')
                onEntry(key)
                skipWhitespace()
                when (val sep = nextChar()) {
                    ','.code -> continue
                    '}'.code -> return
                    else -> throw IllegalArgumentException("Expected ',' or '}' in object, got $sep")
                }
            }
        }

        fun readArray(onElement: () -> Unit) {
            expect('[')
            if (peek() == ']'.code) {
                nextChar()
                return
            }
            while (true) {
                onElement()
                skipWhitespace()
                when (val sep = nextChar()) {
                    ','.code -> continue
                    ']'.code -> return
                    else -> throw IllegalArgumentException("Expected ',' or ']' in array, got $sep")
                }
            }
        }

        fun readString(): String? {
            skipWhitespace()
            val first = nextChar()
            if (first == 'n'.code) {
                consumeLiteral("ull")
                return null
            }
            if (first != '"'.code) {
                throw IllegalArgumentException("Expected string opening quote")
            }
            val sb = StringBuilder()
            while (true) {
                val c = nextChar()
                if (c == -1) throw IllegalArgumentException("Unterminated JSON string")
                if (c == '"'.code) return sb.toString()
                if (c == '\\'.code) {
                    val esc = nextChar()
                    when (esc) {
                        '"'.code -> sb.append('"')
                        '\\'.code -> sb.append('\\')
                        '/'.code -> sb.append('/')
                        'b'.code -> sb.append('\b')
                        'f'.code -> sb.append('\u000C')
                        'n'.code -> sb.append('\n')
                        'r'.code -> sb.append('\r')
                        't'.code -> sb.append('\t')
                        'u'.code -> {
                            var code = 0
                            repeat(4) {
                                val h = nextChar()
                                val digit = Character.digit(h, 16)
                                if (digit < 0) throw IllegalArgumentException("Invalid unicode escape")
                                code = (code shl 4) or digit
                            }
                            sb.append(code.toChar())
                        }
                        else -> throw IllegalArgumentException("Invalid escape sequence")
                    }
                } else {
                    sb.append(c.toChar())
                }
            }
        }

        fun readNumber(): Double? {
            skipWhitespace()
            val first = nextChar()
            if (first == 'n'.code) {
                consumeLiteral("ull")
                return null
            }
            if (first == -1) return null
            val sb = StringBuilder()
            sb.append(first.toChar())
            while (true) {
                val c = nextChar()
                if (c == -1) break
                val ch = c.toChar()
                if (ch in '0'..'9' || ch == '.' || ch == '-' || ch == '+' || ch == 'e' || ch == 'E') {
                    sb.append(ch)
                } else {
                    unread(c)
                    break
                }
            }
            return sb.toString().toDouble()
        }

        private fun consumeLiteral(rest: String) {
            for (expected in rest) {
                if (nextChar() != expected.code) {
                    throw IllegalArgumentException("Invalid JSON literal")
                }
            }
        }

        fun skipValue() {
            when (val c = peek()) {
                '{'.code -> readObject { skipValue() }
                '['.code -> readArray { skipValue() }
                '"'.code -> readString()
                't'.code -> {
                    nextChar()
                    consumeLiteral("rue")
                }
                'f'.code -> {
                    nextChar()
                    consumeLiteral("alse")
                }
                'n'.code -> {
                    nextChar()
                    consumeLiteral("ull")
                }
                '-'.code, in '0'.code..'9'.code -> readNumber()
                else -> throw IllegalArgumentException("Unexpected token while skipping value: $c")
            }
        }
    }
}
