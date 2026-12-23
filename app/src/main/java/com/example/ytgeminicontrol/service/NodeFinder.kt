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
    val depth: Int,
    val isSelected: Boolean = false
)

sealed interface WatchWindowState {
    data object NotWatching : WatchWindowState
    data object AdPlaying : WatchWindowState
    data object WatchingWithoutTitle : WatchWindowState
    data class Watching(
        val video: VideoInfo,
        val hasHeaderAnchor: Boolean = true,
        val hasCommentsCue: Boolean = false
    ) : WatchWindowState
}

@Singleton
class NodeFinder @Inject constructor() {

    fun inspectWatchWindow(rootNode: AccessibilityNodeInfo?): WatchWindowState {
        if (rootNode == null) return WatchWindowState.NotWatching
        val snapshots = collectSnapshots(rootNode)
        return inspectFromSnapshots(snapshots)
    }

    fun extractVideoInfo(rootNode: AccessibilityNodeInfo?): VideoInfo? {
        return when (val state = inspectWatchWindow(rootNode)) {
            is WatchWindowState.Watching -> state.video
            else -> null
        }
    }

    internal fun extractFromSnapshots(snapshots: List<NodeSnapshot>): VideoInfo? {
        return when (val state = inspectFromSnapshots(snapshots)) {
            is WatchWindowState.Watching -> state.video
            else -> null
        }
    }

    internal fun inspectFromSnapshots(snapshots: List<NodeSnapshot>): WatchWindowState {
        if (snapshots.isEmpty()) return WatchWindowState.NotWatching

        val isShorts = detectShorts(snapshots)
        val isWatchScreen = isShorts || detectWatchScreen(snapshots)
        if (!isWatchScreen) return WatchWindowState.NotWatching

        if (detectAdPlaying(snapshots)) {
            return WatchWindowState.AdPlaying
        }

        val channel = extractChannel(snapshots, isShorts)
        val title = extractTitle(snapshots, channel, isShorts)

        if (title.isBlank() && !isShorts) {
            return WatchWindowState.WatchingWithoutTitle
        }

        val hasHeaderAnchor = isShorts || hasVideoHeaderAnchor(snapshots)
        val hasCommentsCue = !isShorts && detectCommentsCue(snapshots)
        return WatchWindowState.Watching(
            video = VideoInfo(
                title = title.ifBlank { if (isShorts) "YouTube Short" else "" },
                channel = channel,
                isShorts = isShorts
            ),
            hasHeaderAnchor = hasHeaderAnchor,
            hasCommentsCue = hasCommentsCue
        )
    }

    private fun detectCommentsCue(snapshots: List<NodeSnapshot>): Boolean {
        for (node in snapshots) {
            val text = node.text
            val desc = node.contentDescription

            if (text.contains("додати коментар", ignoreCase = true) ||
                text.contains("напишіть коментар", ignoreCase = true) ||
                text.contains("add a comment", ignoreCase = true) ||
                text.contains("добавить комментарий", ignoreCase = true) ||
                text.contains("введите комментарий", ignoreCase = true) ||
                desc.contains("додати коментар", ignoreCase = true) ||
                desc.contains("add a comment", ignoreCase = true) ||
                desc.contains("добавить комментарий", ignoreCase = true)
            ) {
                return true
            }

            if (text.equals("відповісти", ignoreCase = true) ||
                text.equals("reply", ignoreCase = true) ||
                text.equals("ответить", ignoreCase = true) ||
                text.equals("найновіші", ignoreCase = true) ||
                text.equals("newest", ignoreCase = true) ||
                text.equals("сначала новые", ignoreCase = true) ||
                desc.equals("відповісти", ignoreCase = true) ||
                desc.equals("reply", ignoreCase = true) ||
                desc.equals("ответить", ignoreCase = true)
            ) {
                return true
            }
        }
        return false
    }

    private fun hasVideoHeaderAnchor(snapshots: List<NodeSnapshot>): Boolean {
        for (node in snapshots) {
            val id = node.viewId
            val text = node.text
            val desc = node.contentDescription

            if (id.contains("video_title", ignoreCase = true) ||
                id.contains("channel_name", ignoreCase = true) ||
                id.contains("owner_text", ignoreCase = true)
            ) {
                return true
            }

            if (text.equals("subscribe", ignoreCase = true) ||
                text.equals("subscribed", ignoreCase = true) ||
                text.equals("підписатися", ignoreCase = true) ||
                text.equals("ви підписані", ignoreCase = true) ||
                text.equals("подписаться", ignoreCase = true) ||
                text.equals("вы подписаны", ignoreCase = true)
            ) {
                return true
            }

            if (CHANNEL_DESC_PREFIXES.any { desc.startsWith(it, ignoreCase = true) }) {
                return true
            }

            if (text.contains("subscriber", ignoreCase = true) ||
                text.contains("підписник", ignoreCase = true) ||
                text.contains("подписчик", ignoreCase = true) ||
                desc.contains("subscriber", ignoreCase = true) ||
                desc.contains("підписник", ignoreCase = true) ||
                desc.contains("подписчик", ignoreCase = true)
            ) {
                return true
            }

            if (text.contains("усі сповіщення", ignoreCase = true) ||
                text.contains("all notifications", ignoreCase = true) ||
                text.contains("все уведомления", ignoreCase = true) ||
                desc.contains("усі сповіщення", ignoreCase = true) ||
                desc.contains("all notifications", ignoreCase = true) ||
                desc.contains("все уведомления", ignoreCase = true)
            ) {
                return true
            }
        }
        return false
    }

    internal fun detectAdPlaying(snapshots: List<NodeSnapshot>): Boolean {
        for (node in snapshots) {
            val id = node.viewId
            val text = node.text
            val desc = node.contentDescription

            if (AD_VIEW_ID_MARKERS.any { id.contains(it, ignoreCase = true) }) {
                return true
            }

            if (isAdLabel(text) || isAdLabel(desc)) {
                return true
            }
        }
        return false
    }

    private fun isAdLabel(raw: String): Boolean {
        if (raw.isEmpty()) return false
        val trimmed = raw.trim()
        if (AD_EXACT_LABELS.any { it.equals(trimmed, ignoreCase = true) }) {
            return true
        }
        val lower = trimmed.lowercase()
        if (AD_PREFIX_MARKERS.any { lower.startsWith(it) }) {
            return true
        }
        return AD_COUNTDOWN_REGEX.containsMatchIn(trimmed)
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

    private fun hasBottomNavBar(snapshots: List<NodeSnapshot>): Boolean {
        var matchedTabs = 0
        var sawHome = false
        var sawSubscriptions = false
        var sawYouOrLibrary = false
        var sawShorts = false

        for (node in snapshots) {
            val label = node.text.ifBlank { node.contentDescription }.trim().lowercase()
            if (label.isEmpty() || label.length > 20) continue
            when (label) {
                "головна", "home", "главная" -> if (!sawHome) { sawHome = true; matchedTabs++ }
                "підписки", "subscriptions", "подписки" -> if (!sawSubscriptions) { sawSubscriptions = true; matchedTabs++ }
                "ви", "you", "вы", "бібліотека", "library", "библиотека" -> if (!sawYouOrLibrary) { sawYouOrLibrary = true; matchedTabs++ }
                "shorts" -> if (!sawShorts) { sawShorts = true; matchedTabs++ }
            }
            if (matchedTabs >= 3) return true
        }
        return false
    }

    private fun detectWatchScreen(snapshots: List<NodeSnapshot>): Boolean {
        // When the bottom navigation bar is visible (Home, Subscriptions, Library),
        // any play/pause cue comes from a miniplayer or inline feed preview — NOT a full watch page.
        if (hasBottomNavBar(snapshots)) return false

        // Inline feed playback or browse feed (Home/Subscriptions) without an active watch_player.
        val hasInlinePlayer = snapshots.any {
            it.viewId.contains("inline_player", ignoreCase = true) ||
                it.viewId.contains("inline_playback_time_bar", ignoreCase = true)
        }
        val hasBrowseFeed = snapshots.any {
            it.viewId.contains("browse_fragment", ignoreCase = true)
        }
        val hasWatchPlayer = snapshots.any {
            it.viewId.contains("watch_player", ignoreCase = true)
        }
        if ((hasInlinePlayer || hasBrowseFeed) && !hasWatchPlayer) return false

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

            if (desc.equals("pause video", ignoreCase = true) ||
                desc.equals("play video", ignoreCase = true) ||
                desc.contains("enter fullscreen", ignoreCase = true) ||
                desc.contains("minimize", ignoreCase = true) ||
                desc.equals("пауза", ignoreCase = true) ||
                desc.equals("призупинити відео", ignoreCase = true) ||
                desc.equals("відтворити відео", ignoreCase = true) ||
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
        // 1. Subscriber-bearing contentDescription from the active video header
        //    e.g. "itpedia 2,45 млн підписників" or "Rick Astley, офіційний канал виконавця 4,57 млн підписників"
        //    Checked before CHANNEL_DESC_PREFIXES so recommended feed cards below the player don't win.
        for (node in snapshots) {
            val desc = node.contentDescription
            if (desc.isEmpty()) continue
            val extracted = extractChannelFromSubscriberDesc(desc)
            if (extracted != null && !isNoiseText(extracted)) {
                return extracted.take(80)
            }
        }

        // 2. Explicit contentDescription cues ("Go to channel X", "Перейти до каналу \"X\"", "Перейти на канал X")
        for (node in snapshots) {
            val desc = node.contentDescription
            if (desc.isEmpty()) continue
            for (prefix in CHANNEL_DESC_PREFIXES) {
                if (desc.startsWith(prefix, ignoreCase = true)) {
                    val candidate = cleanChannelCandidate(desc.substring(prefix.length))
                    if (candidate.isNotBlank() && !isNoiseText(candidate)) {
                        return candidate.take(80)
                    }
                }
            }
        }

        // 3. @handle pattern (very common in Shorts and modern YouTube layouts)
        for (node in snapshots) {
            val raw = node.text.ifBlank { node.contentDescription }
            if (raw.startsWith("@") && raw.length in 2..50 && !raw.contains(' ')) {
                return raw
            }
        }

        // 4. Known channel resource IDs as secondary hint
        for (node in snapshots) {
            val id = node.viewId
            if (id.contains("channel_name", ignoreCase = true) ||
                id.contains("owner_text", ignoreCase = true) ||
                id.contains("reel_channel", ignoreCase = true)
            ) {
                val candidate = cleanChannelCandidate(node.text.ifBlank { node.contentDescription })
                if (candidate.isNotBlank() && !isNoiseText(candidate)) {
                    return candidate.take(80)
                }
            }
        }

        // 5. Text immediately preceding a subscriber count ("1.2M subscribers" / "підписників")
        for (i in 1 until snapshots.size) {
            val curr = snapshots[i].text
            if (curr.contains("subscriber", ignoreCase = true) ||
                curr.contains("підписник", ignoreCase = true) ||
                curr.contains("подписчик", ignoreCase = true)
            ) {
                val prev = snapshots[i - 1].text
                if (prev.length in 2..60 && !isNoiseText(prev)) {
                    return prev
                }
            }
        }

        return if (isShorts) "Shorts Creator" else ""
    }

    private fun extractChannelFromSubscriberDesc(rawDesc: String): String? {
        val desc = rawDesc.trim()
        val match = SUBSCRIBER_DESC_REGEX.matchEntire(desc) ?: return null
        val beforeCount = match.groupValues[1]
            .replace(OFFICIAL_CHANNEL_SUFFIX_REGEX, "")
            .trim()
        val cleaned = cleanChannelCandidate(beforeCount)
        return cleaned.takeIf { it.length in 2..80 }
    }

    private fun cleanChannelCandidate(raw: String): String =
        raw.trim()
            .trimStart(':', '-', ' ')
            .trim('"', '\'', '«', '»', '“', '”', '„', ' ')

    private fun extractTitle(
        snapshots: List<NodeSnapshot>,
        channel: String,
        isShorts: Boolean
    ): String {
        // 1. Secondary hint: explicit title view IDs if present
        for (node in snapshots) {
            val id = node.viewId
            if (isIgnoredTitleViewId(id)) continue
            if ((id.contains("title", ignoreCase = true) &&
                    !id.contains("channel", ignoreCase = true)) ||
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
            if (isIgnoredTitleViewId(node.viewId)) continue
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

    private fun isIgnoredTitleViewId(viewId: String): Boolean =
        viewId.contains("subtitle", ignoreCase = true) ||
            viewId.contains("caption", ignoreCase = true) ||
            viewId.contains("chapter", ignoreCase = true)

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
        val lower = trimmed.lowercase()
        if (IGNORED_EXACT_LABELS.any { it.equals(trimmed, ignoreCase = true) }) return true
        if (IGNORED_PREFIXES.any { lower.startsWith(it) }) return true
        if (SECTION_HEADER_PREFIX_REGEX.containsMatchIn(trimmed)) return true
        if (DURATION_REGEX.matches(trimmed)) return true
        if (COUNT_ONLY_REGEX.matches(trimmed)) return true
        if (VIEW_COUNT_REGEX.containsMatchIn(trimmed)) return true
        if (trimmed.contains("views", ignoreCase = true) && trimmed.contains("ago", ignoreCase = true)) return true
        if (trimmed.contains("перегляд", ignoreCase = true) && trimmed.contains("тому", ignoreCase = true)) return true
        if (trimmed.contains("просмотр", ignoreCase = true) && trimmed.contains("назад", ignoreCase = true)) return true
        if (trimmed.contains("subscribers", ignoreCase = true) || trimmed.contains("підписник", ignoreCase = true) || trimmed.contains("подписчик", ignoreCase = true)) return true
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
            "Перейти до каналу",
            "Перейти на канал",
            "Channel:",
            "Канал:"
        )

        private val SUBSCRIBER_DESC_REGEX = Regex(
            "^(.+?)\\s+[\\d.,\\s\\u00a0]+(?:тис|млн|тыс|k|m|b)?\\.?\\s*(?:підписник\\S*|подписчик\\S*|subscriber\\S*).*$",
            setOf(RegexOption.IGNORE_CASE)
        )

        private val OFFICIAL_CHANNEL_SUFFIX_REGEX = Regex(
            ",\\s*(?:офіційний канал\\S*|официальный канал\\S*|official\\s+(?:artist\\s+)?channel).*$",
            RegexOption.IGNORE_CASE
        )

        private val AD_VIEW_ID_MARKERS = listOf(
            "skip_ad",
            "ad_skip",
            "ad_overlay",
            "ad_progress",
            "ad_countdown",
            "ad_badge",
            "ad_info",
            "ad_cta",
            "visit_advertiser"
        )

        private val AD_EXACT_LABELS = setOf(
            "skip", "skip ad", "skip ads",
            "пропустити", "пропустити рекламу",
            "пропустить", "пропустить рекламу",
            "ad", "реклама", "sponsored",
            "why this ad", "my ad center",
            "чому ця реклама", "почему это объявление",
            "visit advertiser", "перейти на сайт рекламодавця"
        )

        private val AD_PREFIX_MARKERS = listOf(
            "skip ad",
            "skip in ",
            "пропустити через",
            "пропустить через",
            "sponsored ·",
            "sponsored •",
            "реклама ·",
            "реклама •",
            "ad ·",
            "ad •"
        )

        private val AD_COUNTDOWN_REGEX = Regex(
            "^(ad|реклама)\\s+\\d+\\s+(of|із|з|из)\\s+\\d+",
            RegexOption.IGNORE_CASE
        )

        private val DURATION_REGEX = Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$")
        private val COUNT_ONLY_REGEX = Regex("^[\\d.,\\s\\u00a0]+\\s*[kmbкмлнтыис]*\\.?$", RegexOption.IGNORE_CASE)
        private val VIEW_COUNT_REGEX = Regex("^[\\d.,\\s\\u00a0]+(тис|млн|тыс|k|m|b)?\\.?\\s*(перегляд|просмотр|view)", RegexOption.IGNORE_CASE)

        private val SECTION_HEADER_PREFIX_REGEX = Regex(
            "^(від|from|от)\\s*:",
            RegexOption.IGNORE_CASE
        )

        private val IGNORED_PREFIXES = listOf(
            "від:",
            "from:",
            "от:",
            "turn on captions",
            "turn off captions",
            "enable captions",
            "disable captions",
            "увімкнути субтитри",
            "вимкнути субтитри",
            "включить субтитры",
            "выключить субтитры",
            "double tap",
            "двічі торкніться",
            "seek ",
            "перемотати",
            "rewind ",
            "fast forward ",
            "go to channel",
            "перейти на канал",
            "show more",
            "show less",
            "показати більше",
            "показать ещё",
            "містить пряму рекламу",
            "includes paid promotion",
            "включает прямую рекламу",
            "содержит прямую рекламу"
        )

        private val IGNORED_EXACT_LABELS = setOf(
            "subscribe", "subscribed", "підписатися", "ви підписані", "подписаться", "вы подписаны",
            "share", "поділитися", "поделиться", "download", "завантажити", "скачать",
            "save", "зберегти", "сохранить", "remix", "ремікс", "clip", "кліп",
            "comments", "коментарі", "комментарии", "like", "dislike", "подобається", "не подобається",
            "home", "shorts", "subscriptions", "you", "library",
            "головна", "підписки", "ви", "бібліотека",
            "autoplay", "автовідтворення", "автовоспроизведение",
            "captions", "subtitles", "cc", "субтитри", "субтитры",
            "settings", "налаштування", "настройки", "more", "додатково", "більше", "ещё",
            "skip", "пропустити", "пропустить", "ad", "реклама",
            "live", "наживо", "пряма трансляція", "прямой эфир", "в эфире", "live stream", "live chat", "чат",
            "новинки", "all", "усі", "search", "пошук",
            "join", "спонсорувати", "thanks", "дякую", "report", "поскаржитися",
            "pause", "play", "replay", "пауза", "відтворити", "призупинити", "повторити",
            "fullscreen", "minimize", "згорнути", "свернуть", "close", "закрити", "закрыть",
            "mute", "unmute", "звук", "вимкнути звук", "ввімкнути звук",
            "description", "опис", "quality", "якість", "speed", "швидкість",
            "next video", "previous video", "наступне відео", "попереднє відео",
            "у цьому відео", "in this video", "в этом видео",
            "музика", "music", "музыка", "ігри", "gaming", "игры",
            "подкасти", "podcasts", "подкасты", "новини", "news", "спорт", "sports",
            "фільми", "movies", "розділи", "chapters", "главы",
            "транскрипція", "transcript", "текст відео", "расшифровка видео",
            "основні моменти", "key moments", "схожі", "related", "похожие",
            "від цього автора", "from this creator",
            "нещодавно завантажені", "нещодавні завантаження", "недавно загруженные", "recently uploaded",
            "продовжити перегляд", "продолжить просмотр", "continue watching",
            "рекомендовані", "recommended", "рекомендации", "тренди", "trending", "в тренде",
            "новий", "новинка", "new", "новое", "для вас", "for you",
            "переглянуто", "просмотрено", "watched",
            "дописи", "posts", "публикации", "інше", "other", "другое",
            "найновіші відео", "latest videos", "новые видео",
            "містить пряму рекламу", "includes paid promotion", "включает прямую рекламу", "содержит прямую рекламу"
        )
    }
}
