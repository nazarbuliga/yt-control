package com.example.ytgeminicontrol.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeFinderTest {

    private val nodeFinder = NodeFinder()

    @Test
    fun `extracts regular video title and channel without relying on view ids`() {
        val snapshots = listOf(
            NodeSnapshot(text = "", contentDescription = "Pause video", viewId = "", className = "ImageView", depth = 2),
            NodeSnapshot(text = "How Transformers Work in Deep Learning", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "1.2M views · 2 weeks ago", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "3Blue1Brown", contentDescription = "Go to channel 3Blue1Brown", viewId = "", className = "TextView", depth = 5),
            NodeSnapshot(text = "Subscribe", contentDescription = "", viewId = "", className = "Button", depth = 5)
        )

        val info = nodeFinder.extractFromSnapshots(snapshots)
        assertNotNull(info)
        assertFalse(info!!.isShorts)
        assertEquals("How Transformers Work in Deep Learning", info.title)
        assertEquals("3Blue1Brown", info.channel)
    }

    @Test
    fun `detects shorts from text and content description signals`() {
        val snapshots = listOf(
            NodeSnapshot(text = "Remix", contentDescription = "Remix this Short", viewId = "", className = "Button", depth = 3),
            NodeSnapshot(text = "", contentDescription = "Like this video", viewId = "", className = "Button", depth = 3),
            NodeSnapshot(text = "", contentDescription = "View comments", viewId = "", className = "Button", depth = 3),
            NodeSnapshot(text = "@daily_memes", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "Wait until the end lol", contentDescription = "", viewId = "", className = "TextView", depth = 4)
        )

        val info = nodeFinder.extractFromSnapshots(snapshots)
        assertNotNull(info)
        assertTrue(info!!.isShorts)
        assertEquals("@daily_memes", info.channel)
        assertEquals("Wait until the end lol", info.title)
    }

    @Test
    fun `returns null on home feed without watch player cues`() {
        val snapshots = listOf(
            NodeSnapshot(text = "Home", contentDescription = "", viewId = "", className = "TextView", depth = 2),
            NodeSnapshot(text = "Subscriptions", contentDescription = "", viewId = "", className = "TextView", depth = 2),
            NodeSnapshot(text = "Some Recommended Video Title", contentDescription = "", viewId = "", className = "TextView", depth = 4)
        )

        val info = nodeFinder.extractFromSnapshots(snapshots)
        assertNull(info)
    }
}
