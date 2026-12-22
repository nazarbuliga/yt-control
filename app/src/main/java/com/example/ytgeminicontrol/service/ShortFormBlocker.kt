package com.example.ytgeminicontrol.service

import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import com.example.ytgeminicontrol.domain.model.AppSettings

enum class ShortFormPlatform {
    NONE,
    YOUTUBE_SHORTS,
    INSTAGRAM_REELS,
    TIKTOK
}

/**
 * Pure, unit-testable helper for detecting vertical short-form video platforms
 * (YouTube Shorts, Instagram Reels, TikTok) and Strict Mode protected Settings screens.
 */
object ShortFormBlocker {

    const val YOUTUBE_PACKAGE = "com.google.android.youtube"
    const val INSTAGRAM_PACKAGE = "com.instagram.android"
    const val SETTINGS_PACKAGE = "com.android.settings"
    const val OWN_PACKAGE = "com.example.ytgeminicontrol"
    const val DEFAULT_OWN_APP_LABEL = "FocusTube"

    val TIKTOK_PACKAGES: Set<String> = setOf(
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill"
    )

    val MONITORED_PACKAGES: Set<String> = TIKTOK_PACKAGES + setOf(
        YOUTUBE_PACKAGE,
        INSTAGRAM_PACKAGE,
        SETTINGS_PACKAGE
    )

    private val INSTAGRAM_REELS_VIEW_ID_MARKERS: List<String> = listOf(
        "clips_viewer",
        "clips_media",
        "reels_viewer",
        "clips_video_container",
        "reel_viewer_fragment",
        "clips_author",
        "clips_audio",
        "clips_caption",
        "clips_action_bar",
        "clips_player",
        "clips_tab_viewer"
    )

    private val INSTAGRAM_EXCLUDED_VIEW_ID_MARKERS: List<String> = listOf(
        "direct_inbox",
        "direct_thread",
        "message_list",
        "thread_list",
        "inbox_refreshable"
    )

    private val SETTINGS_APP_INFO_MARKERS: List<String> = listOf(
        "installedappdetail",
        "app info",
        "про додаток",
        "о приложении"
    )

    private val SETTINGS_ACCESSIBILITY_MARKERS: List<String> = listOf(
        "accessibility",
        "спеціальні можливості",
        "специальные возможности"
    )

    private const val MAX_NODES = 180
    private const val MAX_DEPTH = 14
    private const val MAX_CHILDREN_PER_NODE = 32
    private const val MAX_TEXT_LENGTH = 200

    fun isTikTokPackage(packageName: String?): Boolean =
        packageName != null && packageName in TIKTOK_PACKAGES

    fun isMonitoredPackage(packageName: String?): Boolean =
        packageName != null && packageName in MONITORED_PACKAGES

    fun detectPlatform(
        packageName: String?,
        snapshots: List<NodeSnapshot> = emptyList(),
        isYouTubeShorts: Boolean = false
    ): ShortFormPlatform = when {
        packageName == null -> ShortFormPlatform.NONE
        isTikTokPackage(packageName) -> ShortFormPlatform.TIKTOK
        packageName == YOUTUBE_PACKAGE && isYouTubeShorts -> ShortFormPlatform.YOUTUBE_SHORTS
        packageName == INSTAGRAM_PACKAGE && isInstagramReels(snapshots) -> ShortFormPlatform.INSTAGRAM_REELS
        else -> ShortFormPlatform.NONE
    }

    /**
     * Detects Instagram Reels strictly via Reels view IDs/markers so Home feed and DMs
     * are not falsely blocked.
     */
    fun isInstagramReels(snapshots: List<NodeSnapshot>): Boolean {
        if (snapshots.isEmpty()) return false
        var hasReelsViewId = false
        for (node in snapshots) {
            val id = node.viewId
            if (id.isEmpty()) continue
            if (INSTAGRAM_EXCLUDED_VIEW_ID_MARKERS.any { id.contains(it, ignoreCase = true) }) {
                return false
            }
            if (INSTAGRAM_REELS_VIEW_ID_MARKERS.any { id.contains(it, ignoreCase = true) }) {
                hasReelsViewId = true
            }
        }
        return hasReelsViewId
    }

    /**
     * Detects whether the user is viewing this app's App Info or Accessibility Settings screen.
     */
    fun isOwnAppSettingsScreen(
        packageName: String?,
        snapshots: List<NodeSnapshot>,
        ownAppLabel: String = DEFAULT_OWN_APP_LABEL,
        ownPackageName: String = OWN_PACKAGE
    ): Boolean {
        if (packageName != SETTINGS_PACKAGE || snapshots.isEmpty()) return false

        var mentionsOwnApp = false
        var isProtectedPage = false

        for (node in snapshots) {
            val id = node.viewId
            val text = node.text
            val desc = node.contentDescription

            if (!mentionsOwnApp) {
                if ((ownAppLabel.isNotBlank() && (
                        text.contains(ownAppLabel, ignoreCase = true) ||
                            desc.contains(ownAppLabel, ignoreCase = true)
                        )
                    ) ||
                    (ownPackageName.isNotBlank() && (
                        text.contains(ownPackageName, ignoreCase = true) ||
                            desc.contains(ownPackageName, ignoreCase = true)
                        )
                    )
                ) {
                    mentionsOwnApp = true
                }
            }

            if (!isProtectedPage) {
                isProtectedPage = SETTINGS_APP_INFO_MARKERS.any { marker ->
                    id.contains(marker, ignoreCase = true) ||
                        text.contains(marker, ignoreCase = true) ||
                        desc.contains(marker, ignoreCase = true)
                } || SETTINGS_ACCESSIBILITY_MARKERS.any { marker ->
                    id.contains(marker, ignoreCase = true) ||
                        text.contains(marker, ignoreCase = true) ||
                        desc.contains(marker, ignoreCase = true)
                }
            }

            if (mentionsOwnApp && isProtectedPage) {
                return true
            }
        }
        return false
    }

    fun shouldEnforceStrictMode(
        settings: AppSettings,
        nowMs: Long,
        bypassUntilMs: Long
    ): Boolean {
        if (!settings.isPinEnabled) return false
        if (nowMs < bypassUntilMs) return false
        return settings.isLimitLocked(nowMs) || settings.isShortFormLimitLocked(nowMs)
    }

    /**
     * Safely collects a bounded BFS snapshot of visible accessibility nodes.
     * Does not recycle [rootNode]; recycles all fetched child nodes on API < 34.
     */
    fun collectSnapshots(rootNode: AccessibilityNodeInfo?): List<NodeSnapshot> {
        if (rootNode == null) return emptyList()
        val result = ArrayList<NodeSnapshot>(48)
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>(48)
        queue.addLast(rootNode to 0)
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val (node, depth) = queue.removeFirst()
            val isRoot = (node === rootNode)
            visited++

            val visible = runCatching { node.isVisibleToUser }.getOrDefault(true)
            if (visible) {
                val text = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                val viewId = node.viewIdResourceName?.substringAfterLast('/').orEmpty()
                val className = node.className?.toString()?.substringAfterLast('.').orEmpty()

                if (text.isNotEmpty() || desc.isNotEmpty() || viewId.isNotEmpty()) {
                    result.add(
                        NodeSnapshot(
                            text = text.take(MAX_TEXT_LENGTH),
                            contentDescription = desc.take(MAX_TEXT_LENGTH),
                            viewId = viewId,
                            className = className,
                            depth = depth
                        )
                    )
                }

                if (depth < MAX_DEPTH) {
                    val childCount = node.childCount.coerceAtMost(MAX_CHILDREN_PER_NODE)
                    for (i in 0 until childCount) {
                        val child = node.getChild(i) ?: continue
                        if (visited + queue.size < MAX_NODES) {
                            queue.addLast(child to (depth + 1))
                        } else {
                            safeRecycle(child)
                        }
                    }
                }
            }

            if (!isRoot) {
                safeRecycle(node)
            }
        }

        while (queue.isNotEmpty()) {
            val (remaining, _) = queue.removeFirst()
            if (remaining !== rootNode) {
                safeRecycle(remaining)
            }
        }

        return result
    }

    @Suppress("DEPRECATION")
    private fun safeRecycle(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { node.recycle() }
        }
    }
}
