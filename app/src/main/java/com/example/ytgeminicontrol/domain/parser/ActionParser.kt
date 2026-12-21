package com.example.ytgeminicontrol.domain.parser

import com.example.ytgeminicontrol.domain.model.ClassificationSource
import com.example.ytgeminicontrol.domain.model.ContentCategory
import com.example.ytgeminicontrol.domain.model.ContentClassification
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
internal data class GeminiClassificationPayload(
    val allow: Boolean? = null,
    val category: String? = null,
    val reason: String? = null
)

@Singleton
class ActionParser @Inject constructor(
    private val json: Json
) {
    fun parse(rawResponse: String?): ContentClassification {
        if (rawResponse.isNullOrBlank()) {
            return fallback("Порожня відповідь від Gemini")
        }

        val candidateJson = extractJsonObject(rawResponse)
            ?: return fallback("Некоректний формат відповіді Gemini")

        return try {
            val payload = json.decodeFromString<GeminiClassificationPayload>(candidateJson)
            val category = ContentCategory.fromRaw(payload.category)
            val allow = payload.allow ?: (category == ContentCategory.EDUCATION)
            val reason = payload.reason
                ?.trim()
                ?.take(140)
                ?.ifBlank { null }
                ?: defaultReason(category)

            ContentClassification(
                allow = allow,
                category = category,
                reason = reason,
                source = ClassificationSource.GEMINI_API
            )
        } catch (_: Exception) {
            fallback("Помилка розбору JSON від Gemini")
        }
    }

    internal fun extractJsonObject(raw: String): String? {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start == -1 || end == -1 || end <= start) {
            return null
        }
        return cleaned.substring(start, end + 1)
    }

    private fun defaultReason(category: ContentCategory): String = when (category) {
        ContentCategory.EDUCATION -> "Освітній або розвивальний контент"
        ContentCategory.SHORTS -> "Коротке відео Shorts"
        ContentCategory.ENTERTAINMENT -> "Розважальний контент"
    }

    private fun fallback(reason: String): ContentClassification = ContentClassification(
        allow = true,
        category = ContentCategory.ENTERTAINMENT,
        reason = reason,
        source = ClassificationSource.FALLBACK
    )
}
