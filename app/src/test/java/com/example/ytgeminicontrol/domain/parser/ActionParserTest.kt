package com.example.ytgeminicontrol.domain.parser

import com.example.ytgeminicontrol.domain.model.ClassificationSource
import com.example.ytgeminicontrol.domain.model.ContentCategory
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ActionParserTest {

    private lateinit var parser: ActionParser

    @Before
    fun setUp() {
        parser = ActionParser(
            Json {
                ignoreUnknownKeys = true
                isLenient = true
            }
        )
    }

    @Test
    fun `parses valid education json`() {
        val raw = """{"allow": true, "category": "EDUCATION", "reason": "Лекція з філософії стоїцизму"}"""
        val result = parser.parse(raw)

        assertTrue(result.allow)
        assertEquals(ContentCategory.EDUCATION, result.category)
        assertEquals("Лекція з філософії стоїцизму", result.reason)
        assertEquals(ClassificationSource.GEMINI_API, result.source)
    }

    @Test
    fun `parses markdown fenced shorts json`() {
        val raw = """
            ```json
            {"allow": false, "category": "SHORTS", "reason": "Короткий розважальний кліп"}
            ```
        """.trimIndent()
        val result = parser.parse(raw)

        assertFalse(result.allow)
        assertEquals(ContentCategory.SHORTS, result.category)
        assertEquals("Короткий розважальний кліп", result.reason)
        assertEquals(ClassificationSource.GEMINI_API, result.source)
    }

    @Test
    fun `extracts json wrapped with surrounding text`() {
        val raw = """Ось результат: {"allow": true, "category": "entertainment", "reason": "Ігровий стрім"} Дякую!"""
        val result = parser.parse(raw)

        assertTrue(result.allow)
        assertEquals(ContentCategory.ENTERTAINMENT, result.category)
        assertEquals("Ігровий стрім", result.reason)
    }

    @Test
    fun `returns safe fallback on malformed json`() {
        val result = parser.parse("{broken json")

        assertTrue(result.allow)
        assertEquals(ContentCategory.ENTERTAINMENT, result.category)
        assertEquals(ClassificationSource.FALLBACK, result.source)
    }

    @Test
    fun `returns safe fallback on empty response`() {
        val result = parser.parse("   ")

        assertTrue(result.allow)
        assertEquals(ContentCategory.ENTERTAINMENT, result.category)
        assertEquals(ClassificationSource.FALLBACK, result.source)
    }
}
