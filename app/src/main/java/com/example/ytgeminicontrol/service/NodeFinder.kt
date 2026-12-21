package com.example.ytgeminicontrol.service

import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import com.example.ytgeminicontrol.domain.model.VideoInfo
import javax.inject.Inject
import javax.inject.Singleton

data class NodeSnapshot(
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val className: String,
    val depth: Int
)

@Singleton
class NodeFinder @Inject constructor() {

    fun extractVideoInfo(rootNode: AccessibilityNodeInfo?): VideoInfo? {
        if (rootNode == null) return null
        val snapshots = collectSnapshots(rootNode)
        return extractFromSnapshots(snapshots)
    }

    internal fun extractFromSnapshots(snapshots: List<NodeSnapshot>): VideoInfo? {
        if (snapshots.isEmpty()) return null

        val isShorts = detectShorts(snapshots)
        val isWatchScreen = isShorts || detectWatchScreen(snapshots)
        if (!isWatchScreen) return null

        val channel = extractChannel(snapshots, isShorts)
        val title = extractTitle(snapshots, channel, isShorts)

        if (title.isBlank() && !isShorts) return null

        return VideoInfo(
            title = title.ifBlank { if (isShorts) "YouTube Short" else "" },
            channel = channel,
            isShorts = isShorts
        )
    }

    @Suppress("DEPRECATION")
    internal fun safeRecycle(node: AccessibilityNodeInfo?) {
        if (node != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { node.recycle() }
        }
    }

    private fun collectSnapshots(rootNode: AccessibilityNodeInfo): List<NodeSnapshot> {
        val result = ArrayList<NodeSnapshot>(64)
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>(64)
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

    private fun detectShorts(snapshots: List<NodeSnapshot>): Boolean {
        var hasRemixAction = false
        var hasLikeAction = false
        var hasCommentAction = false

        for (node in snapshots) {
            val id = node.viewId
            val text = node.text
            val desc = node.contentDescription

            if (id.contains("reel_recycler", ignoreCase = true) ||
                id.contains("reel_player", ignoreCase = true) ||
                id.contains("reel_main_title", ignoreCase = true) ||
                id.contains("reel_watch", ignoreCase = true)
            ) {
                return true
            }

            if (desc.contains("original sound", ignoreCase = true) ||
                desc.contains("оригінальний звук", ignoreCase = true) ||
                desc.contains("use this sound", ignoreCase = true) ||
                desc.contains("shorts player", ignoreCase = true)
            ) {
                return true
            }

            if (!hasRemixAction && (
                    text.equals("remix", ignoreCase = true) ||
                    text.equals("ремікс", ignoreCase = true) ||
                    desc.contains("remix", ignoreCase = true) ||
                    desc.contains("ремікс", ignoreCase = true)
                )
            ) {
                hasRemixAction = true
            }

            if (!hasLikeAction && (
                    desc.contains("like this video", ignoreCase = true) ||
                    desc.contains("подобається", ignoreCase = true) ||
                    text.equals("like", ignoreCase = true)
                )
            ) {
                hasLikeAction = true
            }

            if (!hasCommentAction && (
                    desc.contains("view comments", ignoreCase = true) ||
                    desc.contains("коментарі", ignoreCase = true) ||
                    desc.contains("comments", ignoreCase = true)
                )
            ) {
                hasCommentAction = true
            }

            if (hasRemixAction && hasLikeAction && hasCommentAction) {
                return true
            }
        }

        return false
    }

    private fun detectWatchScreen(snapshots: List<NodeSnapshot>): Boolean {
        var signalCount = 0
        for (node in snapshots) {
            val id = node.viewId
            val desc = node.contentDescription
            val text = node.text

            if (id.contains("player_view", ignoreCase = true) ||
                id.contains("watch_player", ignoreCase = true) ||
                id.contains("player_control", ignoreCase = true)
            ) {
                signalCount += 2
            }

            if (desc.contains("pause video", ignoreCase = true) ||
                desc.contains("play video", ignoreCase = true) ||
                desc.contains("enter fullscreen", ignoreCase = true) ||
                desc.contains("minimize", ignoreCase = true) ||
                desc.contains("пауза", ignoreCase = true) ||
                desc.contains("відтворити", ignoreCase = true) ||
                desc.contains("на весь екран", ignoreCase = true) ||
                desc.contains("згорнути", ignoreCase = true)
            ) {
                signalCount += 2
            }

            if (text.equals("subscribe", ignoreCase = true) ||
                text.equals("subscribed", ignoreCase = true) ||
                text.equals("підписатися", ignoreCase = true) ||
                text.equals("ви підписані", ignoreCase = true) ||
                desc.startsWith("go to channel", ignoreCase = true) ||
                desc.startsWith("перейти на канал", ignoreCase = true)
            ) {
                signalCount += 1
            }

            if (signalCount >= 2) return true
        }
        return false
    }

    private fun extractChannel(snapshots: List<NodeSnapshot>, isShorts: Boolean): String {
        // 1. Explicit contentDescription cues ("Go to channel X", "Перейти на канал X")
        for (node in snapshots) {
            val desc = node.contentDescription
            if (desc.isEmpty()) continue
            for (prefix in CHANNEL_DESC_PREFIXES) {
                if (desc.startsWith(prefix, ignoreCase = true)) {
                    val candidate = desc.substring(prefix.length).trim().trimStart(':', '-', ' ')
                    if (candidate.isNotBlank() && !isNoiseText(candidate)) {
                        return candidate.take(80)
                    }
                }
            }
        }

        // 2. @handle pattern (very common in Shorts and modern YouTube layouts)
        for (node in snapshots) {
            val raw = node.text.ifBlank { node.contentDescription }
            if (raw.startsWith("@") && raw.length in 2..50 && !raw.contains(' ')) {
                return raw
            }
        }

        // 3. Known channel resource IDs as secondary hint
        for (node in snapshots) {
            val id = node.viewId
            if (id.contains("channel_name", ignoreCase = true) ||
                id.contains("owner_text", ignoreCase = true) ||
                id.contains("reel_channel", ignoreCase = true)
            ) {
                val candidate = node.text.ifBlank { node.contentDescription }
                if (candidate.isNotBlank() && !isNoiseText(candidate)) {
                    return candidate.take(80)
                }
            }
        }

        // 4. Text immediately preceding a subscriber count ("1.2M subscribers" / "підписників")
        for (i in 1 until snapshots.size) {
            val curr = snapshots[i].text
            if (curr.contains("subscriber", ignoreCase = true) ||
                curr.contains("підписник", ignoreCase = true)
            ) {
                val prev = snapshots[i - 1].text
                if (prev.length in 2..60 && !isNoiseText(prev)) {
                    return prev
                }
            }
        }

        return if (isShorts) "Shorts Creator" else ""
    }

    private fun extractTitle(
        snapshots: List<NodeSnapshot>,
        channel: String,
        isShorts: Boolean
    ): String {
        // 1. Secondary hint: explicit title view IDs if present
        for (node in snapshots) {
            val id = node.viewId
            if ((id.contains("title", ignoreCase = true) && !id.contains("channel", ignoreCase = true)) ||
                (isShorts && id.contains("reel_main_title", ignoreCase = true))
            ) {
                val candidate = node.text.ifBlank { node.contentDescription }
                if (isValidTitleCandidate(candidate, channel)) {
                    return candidate.take(150)
                }
            }
        }

        // 2. Text / contentDescription heuristics (independent of viewIdResourceName)
        var firstFallback = ""
        for (node in snapshots) {
            if (!node.className.contains("TextView", ignoreCase = true) && node.text.isEmpty()) continue
            val candidate = node.text.ifBlank { node.contentDescription }
            if (!isValidTitleCandidate(candidate, channel)) continue

            if (candidate.contains(' ') && candidate.length >= 12) {
                return candidate.take(150)
            }
            if (firstFallback.isEmpty()) {
                firstFallback = candidate.take(150)
            }
        }

        return firstFallback
    }

    private fun isValidTitleCandidate(text: String, channel: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < 4 || trimmed.length > 200) return false
        if (channel.isNotBlank() && trimmed.equals(channel, ignoreCase = true)) return false
        if (trimmed.startsWith("@")) return false
        if (isNoiseText(trimmed)) return false
        return true
    }

    private fun isNoiseText(raw: String): Boolean {
        val trimmed = raw.trim()
        if (IGNORED_EXACT_LABELS.any { it.equals(trimmed, ignoreCase = true) }) return true
        if (DURATION_REGEX.matches(trimmed)) return true
        if (COUNT_ONLY_REGEX.matches(trimmed)) return true
        if (trimmed.contains("views", ignoreCase = true) && trimmed.contains("ago", ignoreCase = true)) return true
        if (trimmed.contains("перегляд", ignoreCase = true) && trimmed.contains("тому", ignoreCase = true)) return true
        if (trimmed.contains("subscribers", ignoreCase = true) || trimmed.contains("підписник", ignoreCase = true)) return true
        if (trimmed.startsWith("sponsored", ignoreCase = true) || trimmed.startsWith("реклама", ignoreCase = true)) return true
        return false
    }

    companion object {
        private const val MAX_NODES = 220
        private const val MAX_DEPTH = 16
        private const val MAX_CHILDREN_PER_NODE = 32
        private const val MAX_TEXT_LENGTH = 200

        private val CHANNEL_DESC_PREFIXES = listOf(
            "Go to channel",
            "Перейти на канал",
            "Channel:",
            "Канал:"
        )

        private val DURATION_REGEX = Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$")
        private val COUNT_ONLY_REGEX = Regex("^[\\d.,]+\\s*[kmbкмлнтыс]*$", RegexOption.IGNORE_CASE)

        private val IGNORED_EXACT_LABELS = setOf(
            "subscribe", "subscribed", "підписатися", "ви підписані",
            "share", "поділитися", "download", "завантажити",
            "save", "зберегти", "remix", "ремікс", "clip", "кліп",
            "comments", "коментарі", "like", "dislike", "подобається",
            "home", "shorts", "subscriptions", "you", "library",
            "головна", "підписки", "ви", "бібліотека",
            "autoplay", "captions", "settings", "more", "skip", "ad",
            "live", "новинки", "all", "усі", "search", "пошук",
            "join", "спонсорувати", "thanks", "дякую", "report", "поскаржитися"
        )
    }
}
