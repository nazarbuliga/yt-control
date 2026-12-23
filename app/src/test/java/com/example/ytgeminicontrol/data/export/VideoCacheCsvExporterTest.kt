package com.example.ytgeminicontrol.data.export

import com.example.ytgeminicontrol.data.local.VideoCacheEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoCacheCsvExporterTest {

    @Test
    fun `empty list outputs only header`() {
        val csv = VideoCacheCsvExporter.toCsv(emptyList())
        assertEquals("title,channel,allow,category", csv)
    }

    @Test
    fun `exports standard rows cleanly`() {
        val rows = listOf(
            VideoCacheEntity(
                cacheKey = "k1",
                title = "Linear Algebra Lecture",
                channel = "3Blue1Brown",
                allow = true,
                category = "EDUCATION",
                reason = "Math lesson",
                cachedAtMs = 1L
            ),
            VideoCacheEntity(
                cacheKey = "k2",
                title = "Funny Cats",
                channel = "CatClips",
                allow = false,
                category = "ENTERTAINMENT",
                reason = "Entertainment",
                cachedAtMs = 2L
            )
        )

        val expected = listOf(
            "title,channel,allow,category",
            "Linear Algebra Lecture,3Blue1Brown,true,EDUCATION",
            "Funny Cats,CatClips,false,ENTERTAINMENT"
        ).joinToString("\n")

        assertEquals(expected, VideoCacheCsvExporter.toCsv(rows))
    }

    @Test
    fun `quotes fields containing commas and double quotes`() {
        val rows = listOf(
            VideoCacheEntity(
                cacheKey = "k1",
                title = "Rust, \"Zero-Cost\" Abstractions",
                channel = "Dev, Inc.",
                allow = true,
                category = "EDUCATION",
                reason = "",
                cachedAtMs = 1L
            )
        )

        val expected = listOf(
            "title,channel,allow,category",
            "\"Rust, \"\"Zero-Cost\"\" Abstractions\",\"Dev, Inc.\",true,EDUCATION"
        ).joinToString("\n")

        assertEquals(expected, VideoCacheCsvExporter.toCsv(rows))
    }

    @Test
    fun `quotes fields containing embedded newlines`() {
        val rows = listOf(
            VideoCacheEntity(
                cacheKey = "k1",
                title = "Line 1\nLine 2",
                channel = "Channel\r\nName",
                allow = true,
                category = "EDUCATION",
                reason = "",
                cachedAtMs = 1L
            )
        )

        val expected = "title,channel,allow,category\n\"Line 1\nLine 2\",\"Channel\r\nName\",true,EDUCATION"
        assertEquals(expected, VideoCacheCsvExporter.toCsv(rows))
    }

    @Test
    fun `neutralizes leading formula injection characters`() {
        val rows = listOf(
            VideoCacheEntity(
                cacheKey = "k1",
                title = "=SUM(A1:A2)",
                channel = "@handle",
                allow = false,
                category = "ENTERTAINMENT",
                reason = "",
                cachedAtMs = 1L
            ),
            VideoCacheEntity(
                cacheKey = "k2",
                title = "+cmd|calc",
                channel = "-10% off",
                allow = false,
                category = "ENTERTAINMENT",
                reason = "",
                cachedAtMs = 2L
            )
        )

        val expected = listOf(
            "title,channel,allow,category",
            "'=SUM(A1:A2),'@handle,false,ENTERTAINMENT",
            "'+cmd|calc,'-10% off,false,ENTERTAINMENT"
        ).joinToString("\n")

        assertEquals(expected, VideoCacheCsvExporter.toCsv(rows))
    }
}
