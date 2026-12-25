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

enum class TikTokScreenMode {
    FEED,
    INBOX_OR_CHAT,
    PROFILE,
    SINGLE_VIDEO_OR_OTHER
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

    val PROTECTED_SETTINGS_PACKAGES: Set<String> = setOf(
        SETTINGS_PACKAGE,
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller"
    )

    val TIKTOK_PACKAGES: Set<String> = setOf(
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill"
    )

    val MONITORED_PACKAGES: Set<String> = TIKTOK_PACKAGES + PROTECTED_SETTINGS_PACKAGES + setOf(
        YOUTUBE_PACKAGE,
        INSTAGRAM_PACKAGE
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

    private val SPECIAL_ACCESS_SECTION_MARKERS: List<String> = listOf(
        "accessibility",
        "спеціальні можливості",
        "специальные возможности",
        "notification access",
        "доступ до сповіщень",
        "доступ к уведомлениям",
        "display over other apps",
        "поверх інших додатків",
        "поверх других приложений",
        "see all apps",
        "app management",
        "all apps",
        "special app access",
        "переглянути всі додатки",
        "усі додатки",
        "керування додатками",
        "спеціальний доступ",
        "показать все приложения",
        "все приложения",
        "управление приложениями",
        "специальный доступ"
    )

    private val TIKTOK_FEED_MARKERS: List<String> = listOf(
        "для тебе",
        "for you",
        "рекомендации",
        "слідкування",
        "following",
        "подписки",
        "спільнота"
    )

    private val TIKTOK_INBOX_CHAT_MARKERS: List<String> = listOf(
        "вхідні",
        "inbox",
        "входящие",
        "надіслати повідомлення",
        "напишіть повідомлення",
        "повідомлення...",
        "повідомлення…",
        "send a message",
        "message...",
        "message…",
        "отправить сообщение",
        "написать сообщение",
        "сообщение...",
        "сообщение…",
        "активність і нові підписники",
        "системні сповіщення",
        "system notifications",
        "direct_chat",
        "im_chat",
        "chat_input",
        "message_input",
        "dm_chat"
    )

    private val TIKTOK_PROFILE_MARKERS: List<String> = listOf(
        "редагувати профіль",
        "edit profile",
        "редактировать профиль",
        "поділитися профілем",
        "share profile",
        "поделиться профилем",
        "налаштування та конфіденційність",
        "settings and privacy",
        "настройки и конфиденциальность",
        "tiktok studio",
        "додати друзів",
        "add friends",
        "добавить друзей"
    )

    private val TIKTOK_TAB_PROFILE = setOf("профіль", "profile", "профиль")
    private val TIKTOK_TAB_INBOX = setOf("вхідні", "inbox", "входящие")
    private val TIKTOK_TAB_FEED = setOf("головна", "home", "главная", "цікаве", "explore", "интересное")

    private const val MAX_NODES = 180
    private const val MAX_DEPTH = 14
    private const val MAX_CHILDREN_PER_NODE = 32
    private const val MAX_TEXT_LENGTH = 200

    fun classifyTikTokScreen(snapshots: List<NodeSnapshot>): TikTokScreenMode {
        if (snapshots.isEmpty()) return TikTokScreenMode.FEED
        classifyTikTokSelectedTab(snapshots)?.let { return it }
        if (isTikTokFeedScreen(snapshots)) return TikTokScreenMode.FEED
        if (isTikTokProfileScreen(snapshots)) return TikTokScreenMode.PROFILE
        if (isTikTokInboxOrChat(snapshots)) return TikTokScreenMode.INBOX_OR_CHAT
        return TikTokScreenMode.SINGLE_VIDEO_OR_OTHER
    }

    private fun classifyTikTokSelectedTab(snapshots: List<NodeSnapshot>): TikTokScreenMode? {
        for (node in snapshots) {
            if (!node.isSelected) continue
            val text = node.text.lowercase()
            val desc = node.contentDescription.lowercase()
            if (text in TIKTOK_TAB_PROFILE || desc in TIKTOK_TAB_PROFILE) {
                return TikTokScreenMode.PROFILE
            }
            if (text in TIKTOK_TAB_INBOX || desc in TIKTOK_TAB_INBOX) {
                return TikTokScreenMode.INBOX_OR_CHAT
            }
            if (text in TIKTOK_TAB_FEED || desc in TIKTOK_TAB_FEED) {
                return TikTokScreenMode.FEED
            }
        }
        return null
    }

    fun isTikTokProfileScreen(snapshots: List<NodeSnapshot>): Boolean {
        for (node in snapshots) {
            val id = node.viewId
            val text = node.text
            val desc = node.contentDescription
            if (TIKTOK_PROFILE_MARKERS.any { m ->
                    id.contains(m, ignoreCase = true) ||
                        text.contains(m, ignoreCase = true) ||
                        desc.contains(m, ignoreCase = true)
                }
            ) {
                return true
            }
        }
        return false
    }

    fun isTikTokFeedScreen(snapshots: List<NodeSnapshot>): Boolean {
        for (node in snapshots) {
            val text = node.text
            val desc = node.contentDescription
            if (TIKTOK_FEED_MARKERS.any { m ->
                    text.equals(m, ignoreCase = true) || desc.equals(m, ignoreCase = true)
                }
            ) {
                return true
            }
        }
        return false
    }

    fun isTikTokInboxOrChat(snapshots: List<NodeSnapshot>): Boolean {
        for (node in snapshots) {
            val id = node.viewId
            val text = node.text
            val desc = node.contentDescription
            if (TIKTOK_INBOX_CHAT_MARKERS.any { m ->
                    id.contains(m, ignoreCase = true) ||
                        text.contains(m, ignoreCase = true) ||
                        desc.contains(m, ignoreCase = true)
                }
            ) {
                return true
            }
        }
        return false
    }

    fun shouldAllowTikTokScreen(
        mode: TikTokScreenMode,
        nowElapsedMs: Long,
        dmSessionValidUntilMs: Long,
        allowDmVideos: Boolean = true
    ): Boolean = when (mode) {
        TikTokScreenMode.INBOX_OR_CHAT,
        TikTokScreenMode.PROFILE -> true
        TikTokScreenMode.SINGLE_VIDEO_OR_OTHER -> allowDmVideos && nowElapsedMs < dmSessionValidUntilMs
        TikTokScreenMode.FEED -> false
    }

    /**
     * Finds a visible tab/button matching [labels] (exact, case-insensitive) or [viewIdHints]
     * and dispatches `ACTION_CLICK` on it (or its nearest clickable ancestor).
     */
    fun clickMatchingTab(
        rootNode: AccessibilityNodeInfo?,
        labels: List<String>,
        viewIdHints: List<String> = emptyList()
    ): Boolean {
        if (rootNode == null) return false
        val nodeQueue = ArrayDeque<AccessibilityNodeInfo>(48)
        val depthQueue = ArrayDeque<Int>(48)
        nodeQueue.addLast(rootNode)
        depthQueue.addLast(0)
        var visited = 0
        var targetNode: AccessibilityNodeInfo? = null

        while (nodeQueue.isNotEmpty() && visited < MAX_NODES) {
            val node = nodeQueue.removeFirst()
            val depth = depthQueue.removeFirst()
            val isRoot = (node === rootNode)
            visited++

            val visible = runCatching { node.isVisibleToUser }.getOrDefault(true)
            if (visible) {
                val rawText = node.text
                val text = if (rawText.isNullOrEmpty()) "" else rawText.toString().trim()
                val rawDesc = node.contentDescription
                val desc = if (rawDesc.isNullOrEmpty()) "" else rawDesc.toString().trim()
                val rawViewId = if (viewIdHints.isNotEmpty()) node.viewIdResourceName else null
                val viewId = if (rawViewId.isNullOrEmpty()) "" else rawViewId.substringAfterLast('/')

                val matchesId = viewIdHints.isNotEmpty() && viewId.isNotEmpty() &&
                    viewIdHints.any { viewId.equals(it, ignoreCase = true) || viewId.contains(it, ignoreCase = true) }
                val matchesLabel = (text.isNotEmpty() || desc.isNotEmpty()) && labels.any { lbl ->
                    text.equals(lbl, ignoreCase = true) || desc.equals(lbl, ignoreCase = true)
                }

                if (matchesId || matchesLabel) {
                    targetNode = node
                    break
                }

                if (depth < MAX_DEPTH) {
                    val childCount = node.childCount.coerceAtMost(MAX_CHILDREN_PER_NODE)
                    for (i in 0 until childCount) {
                        val child = node.getChild(i) ?: continue
                        if (visited + nodeQueue.size < MAX_NODES) {
                            nodeQueue.addLast(child)
                            depthQueue.addLast(depth + 1)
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

        while (nodeQueue.isNotEmpty()) {
            val remaining = nodeQueue.removeFirst()
            if (remaining !== rootNode) {
                safeRecycle(remaining)
            }
        }

        val found = targetNode ?: return false
        var clicked = false
        var cursor: AccessibilityNodeInfo? = found
        var hops = 0
        while (cursor != null && hops < 5) {
            if (cursor.isClickable) {
                clicked = runCatching { cursor.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
                    .getOrDefault(false)
                if (clicked) break
            }
            val nextParent = runCatching { cursor.parent }.getOrNull()
            if (cursor !== found && cursor !== rootNode) {
                safeRecycle(cursor)
            }
            cursor = nextParent
            hops++
        }
        if (cursor != null && cursor !== found && cursor !== rootNode) {
            safeRecycle(cursor)
        }
        if (found !== rootNode) {
            safeRecycle(found)
        }
        return clicked
    }

    fun isProtectedSettingsPackage(packageName: String?): Boolean =
        packageName != null && packageName in PROTECTED_SETTINGS_PACKAGES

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
     * Fast check against an [android.view.accessibility.AccessibilityEvent]'s text and
     * contentDescription for the 0 ms synchronous Settings/PermissionController/PackageInstaller
     * fast-path.
     */
    fun matchesProtectedEventText(
        packageName: String?,
        eventTexts: List<String>,
        eventContentDescription: String?,
        ownAppLabel: String = DEFAULT_OWN_APP_LABEL,
        ownPackageName: String = OWN_PACKAGE,
        blockSpecialAccessSections: Boolean = false
    ): Boolean {
        if (!isProtectedSettingsPackage(packageName)) return false

        fun matchesCandidate(candidate: String): Boolean {
            if (candidate.isBlank()) return false
            val mentionsOwnApp =
                (ownAppLabel.isNotBlank() && candidate.contains(ownAppLabel, ignoreCase = true)) ||
                    (ownPackageName.isNotBlank() && candidate.contains(ownPackageName, ignoreCase = true))
            if (mentionsOwnApp) return true

            if (blockSpecialAccessSections && packageName == SETTINGS_PACKAGE) {
                return SPECIAL_ACCESS_SECTION_MARKERS.any { marker ->
                    candidate.contains(marker, ignoreCase = true)
                }
            }
            return false
        }

        if (!eventContentDescription.isNullOrBlank() && matchesCandidate(eventContentDescription)) {
            return true
        }
        for (text in eventTexts) {
            if (matchesCandidate(text)) return true
        }
        return false
    }

    /**
     * Option 1 (always active when password is enabled): detects ANY screen in
     * [PROTECTED_SETTINGS_PACKAGES] (Settings, PermissionController, PackageInstaller) that
     * mentions this app by label or package name.
     *
     * Option 2 (when [blockSpecialAccessSections] is true, i.e. password enabled AND limit locked):
     * also blocks entering Special Access sections in `com.android.settings` (Accessibility,
     * Notification access, Display over other apps) even before FocusTube is tapped.
     */
    fun isOwnAppSettingsScreen(
        packageName: String?,
        snapshots: List<NodeSnapshot>,
        ownAppLabel: String = DEFAULT_OWN_APP_LABEL,
        ownPackageName: String = OWN_PACKAGE,
        blockSpecialAccessSections: Boolean = false
    ): Boolean {
        if (!isProtectedSettingsPackage(packageName) || snapshots.isEmpty()) return false

        for (node in snapshots) {
            val id = node.viewId
            val text = node.text
            val desc = node.contentDescription

            val mentionsOwnApp =
                (ownAppLabel.isNotBlank() && (
                    text.contains(ownAppLabel, ignoreCase = true) ||
                        desc.contains(ownAppLabel, ignoreCase = true)
                    )
                ) || (ownPackageName.isNotBlank() && (
                    text.contains(ownPackageName, ignoreCase = true) ||
                        desc.contains(ownPackageName, ignoreCase = true)
                    )
                )

            if (mentionsOwnApp) {
                return true
            }

            if (blockSpecialAccessSections && packageName == SETTINGS_PACKAGE) {
                val isSpecialAccessSection = SPECIAL_ACCESS_SECTION_MARKERS.any { marker ->
                    id.contains(marker, ignoreCase = true) ||
                        text.contains(marker, ignoreCase = true) ||
                        desc.contains(marker, ignoreCase = true)
                }
                if (isSpecialAccessSection) {
                    return true
                }
            }
        }
        return false
    }

    /**
     * Option 1: active whenever password protection is enabled and the temporary unlock window
     * has expired (independent of whether a limit lock is active).
     */
    fun shouldEnforceStrictMode(
        settings: AppSettings,
        nowMs: Long,
        bypassUntilMs: Long
    ): Boolean = settings.isPinEnabled && nowMs >= bypassUntilMs

    /**
     * Option 2: active when password protection is enabled, temporary unlock has expired,
     * AND a limit lock (main or short-form) is currently active.
     */
    fun shouldBlockSpecialAccessSections(
        settings: AppSettings,
        nowMs: Long,
        bypassUntilMs: Long
    ): Boolean =
        settings.isPinEnabled &&
            nowMs >= bypassUntilMs &&
            (settings.isLimitLocked(nowMs) || settings.isShortFormLimitLocked(nowMs))

    /**
     * Safely collects a bounded BFS snapshot of visible accessibility nodes.
     * Does not recycle [rootNode]; recycles all fetched child nodes on API < 34.
     */
    fun collectSnapshots(
        rootNode: AccessibilityNodeInfo?,
        includeSelectionState: Boolean = false
    ): List<NodeSnapshot> {
        if (rootNode == null) return emptyList()
        val result = ArrayList<NodeSnapshot>(48)
        val nodeQueue = ArrayDeque<AccessibilityNodeInfo>(48)
        val depthQueue = ArrayDeque<Int>(48)
        nodeQueue.addLast(rootNode)
        depthQueue.addLast(0)
        var visited = 0

        while (nodeQueue.isNotEmpty() && visited < MAX_NODES) {
            val node = nodeQueue.removeFirst()
            val depth = depthQueue.removeFirst()
            val isRoot = (node === rootNode)
            visited++

            val visible = runCatching { node.isVisibleToUser }.getOrDefault(true)
            if (visible) {
                val rawText = node.text
                val text = if (rawText.isNullOrEmpty()) "" else rawText.toString().trim()
                val rawDesc = node.contentDescription
                val desc = if (rawDesc.isNullOrEmpty()) "" else rawDesc.toString().trim()
                val rawViewId = node.viewIdResourceName
                val viewId = if (rawViewId.isNullOrEmpty()) "" else rawViewId.substringAfterLast('/')

                if (text.isNotEmpty() || desc.isNotEmpty() || viewId.isNotEmpty()) {
                    val rawClass = node.className
                    val className = if (rawClass.isNullOrEmpty()) "" else rawClass.toString().substringAfterLast('.')
                    val isSelected = if (includeSelectionState) {
                        runCatching { node.isSelected }.getOrDefault(false)
                    } else {
                        false
                    }
                    result.add(
                        NodeSnapshot(
                            text = if (text.length > MAX_TEXT_LENGTH) text.take(MAX_TEXT_LENGTH) else text,
                            contentDescription = if (desc.length > MAX_TEXT_LENGTH) desc.take(MAX_TEXT_LENGTH) else desc,
                            viewId = viewId,
                            className = className,
                            depth = depth,
                            isSelected = isSelected
                        )
                    )
                }

                if (depth < MAX_DEPTH) {
                    val childCount = node.childCount.coerceAtMost(MAX_CHILDREN_PER_NODE)
                    for (i in 0 until childCount) {
                        val child = node.getChild(i) ?: continue
                        if (visited + nodeQueue.size < MAX_NODES) {
                            nodeQueue.addLast(child)
                            depthQueue.addLast(depth + 1)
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

        while (nodeQueue.isNotEmpty()) {
            val remaining = nodeQueue.removeFirst()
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
