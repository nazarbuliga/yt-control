package com.example.ytgeminicontrol.service

import com.example.ytgeminicontrol.domain.model.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortFormBlockerTest {

    @Test
    fun `detects TikTok packages`() {
        assertEquals(
            ShortFormPlatform.TIKTOK,
            ShortFormBlocker.detectPlatform("com.zhiliaoapp.musically")
        )
        assertEquals(
            ShortFormPlatform.TIKTOK,
            ShortFormBlocker.detectPlatform("com.ss.android.ugc.trill")
        )
        assertTrue(ShortFormBlocker.isTikTokPackage("com.zhiliaoapp.musically"))
        assertTrue(ShortFormBlocker.isTikTokPackage("com.ss.android.ugc.trill"))
        assertFalse(ShortFormBlocker.isTikTokPackage("com.google.android.youtube"))
    }

    @Test
    fun `detects YouTube Shorts only when flag is true`() {
        assertEquals(
            ShortFormPlatform.YOUTUBE_SHORTS,
            ShortFormBlocker.detectPlatform(
                packageName = ShortFormBlocker.YOUTUBE_PACKAGE,
                isYouTubeShorts = true
            )
        )
        assertEquals(
            ShortFormPlatform.NONE,
            ShortFormBlocker.detectPlatform(
                packageName = ShortFormBlocker.YOUTUBE_PACKAGE,
                isYouTubeShorts = false
            )
        )
    }

    @Test
    fun `detects Instagram Reels strictly via Reels view ids`() {
        val reelsMarkers = listOf(
            "clips_viewer_view_pager",
            "clips_media_info_overlay",
            "reels_viewer_container",
            "clips_video_container",
            "reel_viewer_fragment"
        )
        for (marker in reelsMarkers) {
            val snapshots = listOf(
                NodeSnapshot(
                    text = "",
                    contentDescription = "",
                    viewId = marker,
                    className = "FrameLayout",
                    depth = 2
                )
            )
            assertEquals(
                "Expected marker $marker to be detected as Instagram Reels",
                ShortFormPlatform.INSTAGRAM_REELS,
                ShortFormBlocker.detectPlatform(
                    packageName = ShortFormBlocker.INSTAGRAM_PACKAGE,
                    snapshots = snapshots
                )
            )
        }
    }

    @Test
    fun `does not block Instagram Home feed or DMs`() {
        val homeFeedSnapshots = listOf(
            NodeSnapshot(text = "Home", contentDescription = "Home", viewId = "feed_tab", className = "FrameLayout", depth = 2),
            NodeSnapshot(text = "Reels", contentDescription = "Reels", viewId = "clips_tab", className = "FrameLayout", depth = 2),
            NodeSnapshot(text = "Nice photo!", contentDescription = "", viewId = "row_feed_comment", className = "TextView", depth = 4)
        )
        assertEquals(
            ShortFormPlatform.NONE,
            ShortFormBlocker.detectPlatform(
                packageName = ShortFormBlocker.INSTAGRAM_PACKAGE,
                snapshots = homeFeedSnapshots
            )
        )

        val dmSnapshots = listOf(
            NodeSnapshot(text = "Messages", contentDescription = "", viewId = "direct_inbox_container", className = "RecyclerView", depth = 2),
            NodeSnapshot(text = "Sent a reel", contentDescription = "", viewId = "clips_media_preview", className = "View", depth = 4)
        )
        assertEquals(
            ShortFormPlatform.NONE,
            ShortFormBlocker.detectPlatform(
                packageName = ShortFormBlocker.INSTAGRAM_PACKAGE,
                snapshots = dmSnapshots
            )
        )
    }

    @Test
    fun `detects own app App Info screen across locales`() {
        val appInfoCases = listOf(
            listOf(
                NodeSnapshot(text = "App info", contentDescription = "", viewId = "", className = "TextView", depth = 1),
                NodeSnapshot(text = "FocusTube", contentDescription = "", viewId = "", className = "TextView", depth = 2)
            ),
            listOf(
                NodeSnapshot(text = "Про додаток", contentDescription = "", viewId = "", className = "TextView", depth = 1),
                NodeSnapshot(text = "FocusTube", contentDescription = "", viewId = "", className = "TextView", depth = 2)
            ),
            listOf(
                NodeSnapshot(text = "О приложении", contentDescription = "", viewId = "", className = "TextView", depth = 1),
                NodeSnapshot(text = "com.example.ytgeminicontrol", contentDescription = "", viewId = "", className = "TextView", depth = 2)
            ),
            listOf(
                NodeSnapshot(text = "", contentDescription = "", viewId = "installedappdetail_root", className = "FrameLayout", depth = 0),
                NodeSnapshot(text = "FocusTube", contentDescription = "", viewId = "entity_header_title", className = "TextView", depth = 3)
            )
        )

        for (snapshots in appInfoCases) {
            assertTrue(
                ShortFormBlocker.isOwnAppSettingsScreen(
                    packageName = ShortFormBlocker.SETTINGS_PACKAGE,
                    snapshots = snapshots
                )
            )
        }
    }

    @Test
    fun `detects own app Accessibility screen across locales`() {
        val accessibilityCases = listOf(
            listOf(
                NodeSnapshot(text = "Accessibility", contentDescription = "", viewId = "", className = "TextView", depth = 1),
                NodeSnapshot(text = "FocusTube", contentDescription = "", viewId = "", className = "TextView", depth = 3)
            ),
            listOf(
                NodeSnapshot(text = "Спеціальні можливості", contentDescription = "", viewId = "", className = "TextView", depth = 1),
                NodeSnapshot(text = "FocusTube", contentDescription = "", viewId = "", className = "TextView", depth = 3)
            ),
            listOf(
                NodeSnapshot(text = "Специальные возможности", contentDescription = "", viewId = "", className = "TextView", depth = 1),
                NodeSnapshot(text = "FocusTube", contentDescription = "", viewId = "", className = "TextView", depth = 3)
            )
        )

        for (snapshots in accessibilityCases) {
            assertTrue(
                ShortFormBlocker.isOwnAppSettingsScreen(
                    packageName = ShortFormBlocker.SETTINGS_PACKAGE,
                    snapshots = snapshots
                )
            )
        }
    }

    @Test
    fun `ignores other apps settings screens and non-settings packages`() {
        val otherAppInfo = listOf(
            NodeSnapshot(text = "App info", contentDescription = "", viewId = "", className = "TextView", depth = 1),
            NodeSnapshot(text = "Calculator", contentDescription = "", viewId = "", className = "TextView", depth = 2)
        )
        assertFalse(
            ShortFormBlocker.isOwnAppSettingsScreen(
                packageName = ShortFormBlocker.SETTINGS_PACKAGE,
                snapshots = otherAppInfo
            )
        )

        val ownOutsideSettings = listOf(
            NodeSnapshot(text = "App info", contentDescription = "", viewId = "", className = "TextView", depth = 1),
            NodeSnapshot(text = "FocusTube", contentDescription = "", viewId = "", className = "TextView", depth = 2)
        )
        assertFalse(
            ShortFormBlocker.isOwnAppSettingsScreen(
                packageName = "com.android.launcher",
                snapshots = ownOutsideSettings
            )
        )
    }

    @Test
    fun `shouldEnforceStrictMode requires pin, active lock, and expired bypass window`() {
        val now = 10_000L
        val lockedMain = AppSettings(
            isPinEnabled = true,
            limitLockedUntilMs = now + 60_000L
        )
        val lockedShortForm = AppSettings(
            isPinEnabled = true,
            shortFormLimitLockedUntilMs = now + 60_000L
        )
        val noPin = AppSettings(
            isPinEnabled = false,
            limitLockedUntilMs = now + 60_000L
        )
        val unlocked = AppSettings(
            isPinEnabled = true,
            limitLockedUntilMs = now - 1L,
            shortFormLimitLockedUntilMs = now - 1L
        )

        assertTrue(ShortFormBlocker.shouldEnforceStrictMode(lockedMain, nowMs = now, bypassUntilMs = 0L))
        assertTrue(ShortFormBlocker.shouldEnforceStrictMode(lockedShortForm, nowMs = now, bypassUntilMs = 0L))
        assertFalse(ShortFormBlocker.shouldEnforceStrictMode(lockedMain, nowMs = now, bypassUntilMs = now + 120_000L))
        assertFalse(ShortFormBlocker.shouldEnforceStrictMode(noPin, nowMs = now, bypassUntilMs = 0L))
        assertFalse(ShortFormBlocker.shouldEnforceStrictMode(unlocked, nowMs = now, bypassUntilMs = 0L))
    }

    @Test
    fun `classifyTikTokScreen separates For You feed from Inbox and DM shared videos`() {
        val feedSnapshots = listOf(
            NodeSnapshot(text = "Для тебе", contentDescription = "", viewId = "", className = "TextView", depth = 2),
            NodeSnapshot(text = "Вхідні", contentDescription = "", viewId = "", className = "TextView", depth = 2)
        )
        assertEquals(TikTokScreenMode.FEED, ShortFormBlocker.classifyTikTokScreen(feedSnapshots))

        val inboxSnapshots = listOf(
            NodeSnapshot(text = "Вхідні", contentDescription = "", viewId = "", className = "TextView", depth = 2),
            NodeSnapshot(text = "Системні сповіщення", contentDescription = "", viewId = "", className = "TextView", depth = 3)
        )
        assertEquals(TikTokScreenMode.INBOX_OR_CHAT, ShortFormBlocker.classifyTikTokScreen(inboxSnapshots))

        val profileSnapshots = listOf(
            NodeSnapshot(text = "Редагувати профіль", contentDescription = "", viewId = "", className = "Button", depth = 3),
            NodeSnapshot(text = "Поділитися профілем", contentDescription = "", viewId = "", className = "Button", depth = 3),
            NodeSnapshot(text = "Цікаве", contentDescription = "Цікаве", viewId = "q78", className = "TextView", depth = 4),
            NodeSnapshot(text = "Вхідні", contentDescription = "Вхідні", viewId = "q7b", className = "TextView", depth = 4)
        )
        assertEquals(TikTokScreenMode.PROFILE, ShortFormBlocker.classifyTikTokScreen(profileSnapshots))
        assertTrue(ShortFormBlocker.shouldAllowTikTokScreen(TikTokScreenMode.PROFILE, nowElapsedMs = 1_000L, dmSessionValidUntilMs = 0L))

        val selectedProfileWithOffscreenFeed = listOf(
            NodeSnapshot(text = "Для тебе", contentDescription = "", viewId = "", className = "TextView", depth = 3, isSelected = false),
            NodeSnapshot(text = "", contentDescription = "Головна", viewId = "q7a", className = "FrameLayout", depth = 4, isSelected = false),
            NodeSnapshot(text = "", contentDescription = "Вхідні", viewId = "q7b", className = "FrameLayout", depth = 4, isSelected = false),
            NodeSnapshot(text = "", contentDescription = "Профіль", viewId = "q7c", className = "FrameLayout", depth = 4, isSelected = true)
        )
        assertEquals(TikTokScreenMode.PROFILE, ShortFormBlocker.classifyTikTokScreen(selectedProfileWithOffscreenFeed))

        val dmVideoSnapshots = listOf(
            NodeSnapshot(text = "@friend", contentDescription = "", viewId = "title", className = "TextView", depth = 3),
            NodeSnapshot(text = "", contentDescription = "Назад", viewId = "back_btn", className = "ImageView", depth = 2)
        )
        assertEquals(TikTokScreenMode.SINGLE_VIDEO_OR_OTHER, ShortFormBlocker.classifyTikTokScreen(dmVideoSnapshots))

        // DM shared video allowed only when user came from Inbox/Chat, whereas Feed is always blocked
        assertTrue(ShortFormBlocker.shouldAllowTikTokScreen(TikTokScreenMode.INBOX_OR_CHAT, nowElapsedMs = 1_000L, dmSessionValidUntilMs = 0L))
        assertTrue(ShortFormBlocker.shouldAllowTikTokScreen(TikTokScreenMode.SINGLE_VIDEO_OR_OTHER, nowElapsedMs = 1_000L, dmSessionValidUntilMs = 60_000L, allowDmVideos = true))
        assertFalse(ShortFormBlocker.shouldAllowTikTokScreen(TikTokScreenMode.SINGLE_VIDEO_OR_OTHER, nowElapsedMs = 1_000L, dmSessionValidUntilMs = 60_000L, allowDmVideos = false))
        assertFalse(ShortFormBlocker.shouldAllowTikTokScreen(TikTokScreenMode.SINGLE_VIDEO_OR_OTHER, nowElapsedMs = 1_000L, dmSessionValidUntilMs = 0L))
        assertFalse(ShortFormBlocker.shouldAllowTikTokScreen(TikTokScreenMode.FEED, nowElapsedMs = 1_000L, dmSessionValidUntilMs = 60_000L))
    }
}
