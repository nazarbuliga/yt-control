package com.example.ytgeminicontrol.data.gemini

import kotlinx.serialization.Serializable

@Serializable
data class GeminiRequest(
    val systemInstruction: GeminiContent? = null,
    val contents: List<GeminiContent>,
    val generationConfig: GeminiGenerationConfig = GeminiGenerationConfig()
)

@Serializable
data class GeminiContent(
    val role: String? = "user",
    val parts: List<GeminiPart>
)

@Serializable
data class GeminiPart(
    val text: String
)

@Serializable
data class GeminiGenerationConfig(
    val temperature: Double = 0.0,
    val maxOutputTokens: Int = 256,
    val responseMimeType: String = "application/json",
    val thinkingConfig: GeminiThinkingConfig? = GeminiThinkingConfig()
)

@Serializable
data class GeminiThinkingConfig(
    val thinkingBudget: Int = 0
)

@Serializable
data class GeminiResponse(
    val candidates: List<GeminiCandidate> = emptyList(),
    val error: GeminiApiError? = null
) {
    fun firstText(): String? =
        candidates.firstOrNull()
            ?.content
            ?.parts
            ?.firstOrNull { !it.text.isNullOrBlank() }
            ?.text
}

@Serializable
data class GeminiCandidate(
    val content: GeminiResponseContent? = null,
    val finishReason: String? = null
)

@Serializable
data class GeminiResponseContent(
    val parts: List<GeminiResponsePart> = emptyList(),
    val role: String? = null
)

@Serializable
data class GeminiResponsePart(
    val text: String? = null
)

@Serializable
data class GeminiApiError(
    val code: Int? = null,
    val message: String? = null,
    val status: String? = null
)
