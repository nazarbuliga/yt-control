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

    @Test
    fun `ignores ukrainian player labels like subtitles and live stream as video title`() {
        val snapshots = listOf(
            NodeSnapshot(text = "", contentDescription = "Пауза", viewId = "player_control", className = "ImageView", depth = 2),
            NodeSnapshot(text = "Субтитри", contentDescription = "Субтитри", viewId = "subtitles_button", className = "TextView", depth = 3),
            NodeSnapshot(text = "Пряма трансляція", contentDescription = "", viewId = "", className = "TextView", depth = 3),
            NodeSnapshot(text = "Справжня назва відео для перевірки", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "@some_channel", contentDescription = "", viewId = "", className = "TextView", depth = 4)
        )

        val info = nodeFinder.extractFromSnapshots(snapshots)
        assertNotNull(info)
        assertEquals("Справжня назва відео для перевірки", info!!.title)
        assertEquals("@some_channel", info.channel)
    }

    @Test
    fun `detects comments panel on regular video so comments are not parsed as new titles`() {
        val snapshots = listOf(
            NodeSnapshot(text = "", contentDescription = "Пауза", viewId = "player_control", className = "ImageView", depth = 2),
            NodeSnapshot(text = "Додати коментар...", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "танатос 100 рублей:", contentDescription = "", viewId = "", className = "TextView", depth = 5),
            NodeSnapshot(text = "Відповісти", contentDescription = "", viewId = "", className = "Button", depth = 5)
        )

        val state = nodeFinder.inspectFromSnapshots(snapshots)
        assertTrue(state is WatchWindowState.Watching)
        assertTrue((state as WatchWindowState.Watching).hasCommentsCue)
    }

    @Test
    fun `flags missing header anchor when scrolled past video title and channel`() {
        val snapshots = listOf(
            NodeSnapshot(text = "", contentDescription = "Пауза", viewId = "player_control", className = "ImageView", depth = 2),
            NodeSnapshot(text = "Бдю бди бда", contentDescription = "", viewId = "", className = "TextView", depth = 4)
        )

        val state = nodeFinder.inspectFromSnapshots(snapshots)
        assertTrue(state is WatchWindowState.Watching)
        assertFalse((state as WatchWindowState.Watching).hasHeaderAnchor)
    }

    @Test
    fun `ignores home feed with miniplayer when bottom navigation bar is visible`() {
        val snapshots = listOf(
            NodeSnapshot(text = "", contentDescription = "Pause video", viewId = "miniplayer_play", className = "ImageView", depth = 3),
            NodeSnapshot(text = "Some Random Feed Video Title", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "Головна", contentDescription = "", viewId = "", className = "TextView", depth = 2),
            NodeSnapshot(text = "Shorts", contentDescription = "", viewId = "", className = "TextView", depth = 2),
            NodeSnapshot(text = "Підписки", contentDescription = "", viewId = "", className = "TextView", depth = 2),
            NodeSnapshot(text = "Ви", contentDescription = "", viewId = "", className = "TextView", depth = 2)
        )

        val state = nodeFinder.inspectFromSnapshots(snapshots)
        assertEquals(WatchWindowState.NotWatching, state)
    }

    @Test
    fun `ignores view counts and feed section labels and does not treat views as header anchor`() {
        val snapshots = listOf(
            NodeSnapshot(text = "", contentDescription = "Пауза", viewId = "player_control", className = "ImageView", depth = 2),
            NodeSnapshot(text = "108\u00a0тис. переглядів", contentDescription = "", viewId = "", className = "TextView", depth = 3),
            NodeSnapshot(text = "Нещодавні завантаження", contentDescription = "", viewId = "", className = "TextView", depth = 3),
            NodeSnapshot(text = "Продовжити перегляд", contentDescription = "", viewId = "", className = "TextView", depth = 3),
            NodeSnapshot(text = "Схоже рекомендоване відео", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "108 тис. переглядів · 2 тижні тому", contentDescription = "", viewId = "", className = "TextView", depth = 4)
        )

        val state = nodeFinder.inspectFromSnapshots(snapshots)
        assertTrue(state is WatchWindowState.Watching)
        val watching = state as WatchWindowState.Watching
        assertEquals("Схоже рекомендоване відео", watching.video.title)
        assertFalse(watching.hasHeaderAnchor)
    }

    @Test
    fun `detects pre-roll ad playing via skip button and ad badge`() {
        val snapshots = listOf(
            NodeSnapshot(text = "", contentDescription = "Pause video", viewId = "player_control", className = "ImageView", depth = 2),
            NodeSnapshot(text = "Sponsored · 0:15", contentDescription = "", viewId = "ad_badge", className = "TextView", depth = 3),
            NodeSnapshot(text = "Skip ad", contentDescription = "Skip ad", viewId = "skip_ad_button", className = "Button", depth = 3),
            NodeSnapshot(text = "Buy Awesome Product Now", contentDescription = "", viewId = "", className = "TextView", depth = 4)
        )

        assertTrue(nodeFinder.detectAdPlaying(snapshots))
        assertEquals(WatchWindowState.AdPlaying, nodeFinder.inspectFromSnapshots(snapshots))
        assertNull(nodeFinder.extractFromSnapshots(snapshots))
    }

    @Test
    fun `detects pre-roll ad playing via ukrainian skip and countdown labels`() {
        val snapshots = listOf(
            NodeSnapshot(text = "", contentDescription = "Пауза", viewId = "player_control", className = "ImageView", depth = 2),
            NodeSnapshot(text = "Реклама 1 із 2", contentDescription = "", viewId = "", className = "TextView", depth = 3),
            NodeSnapshot(text = "Пропустити через 4 с", contentDescription = "", viewId = "", className = "TextView", depth = 3)
        )

        assertTrue(nodeFinder.detectAdPlaying(snapshots))
        assertEquals(WatchWindowState.AdPlaying, nodeFinder.inspectFromSnapshots(snapshots))
    }

    @Test
    fun `does not treat regular video about advertising as ad playing`() {
        val snapshots = listOf(
            NodeSnapshot(text = "", contentDescription = "Pause video", viewId = "player_control", className = "ImageView", depth = 2),
            NodeSnapshot(text = "How Advertising Works on TV", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "Marketing Channel", contentDescription = "Go to channel Marketing Channel", viewId = "", className = "TextView", depth = 5),
            NodeSnapshot(text = "Subscribe", contentDescription = "", viewId = "", className = "Button", depth = 5)
        )

        assertFalse(nodeFinder.detectAdPlaying(snapshots))
        val state = nodeFinder.inspectFromSnapshots(snapshots)
        assertTrue(state is WatchWindowState.Watching)
        assertEquals("How Advertising Works on TV", (state as WatchWindowState.Watching).video.title)
    }

    @Test
    fun `ignores subtitle_window_identifier and time_bar_chapter_title in title extraction`() {
        val snapshots = listOf(
            NodeSnapshot(text = "", contentDescription = "Пауза", viewId = "player_control", className = "ImageView", depth = 2),
            NodeSnapshot(text = "Тайвань", contentDescription = "Тайвань", viewId = "time_bar_chapter_title", className = "TextView", depth = 3),
            NodeSnapshot(text = "♪ You know the rules", contentDescription = "♪ You know the rules", viewId = "subtitle_window_identifier", className = "View", depth = 3),
            NodeSnapshot(text = "", contentDescription = "Rick Astley, офіційний канал виконавця 4,57\u00a0млн підписників", viewId = "", className = "ViewGroup", depth = 4)
        )

        val state = nodeFinder.inspectFromSnapshots(snapshots)
        assertEquals(WatchWindowState.WatchingWithoutTitle, state)
    }

    @Test
    fun `extracts channel and detects header anchor on subscribed ukrainian channel`() {
        val snapshots = listOf(
            NodeSnapshot(text = "", contentDescription = "Пауза", viewId = "player_control", className = "ImageView", depth = 2),
            NodeSnapshot(text = "ТАЙВАНЬ - центр нашей цивилизации", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "", contentDescription = "itpedia 2,45\u00a0млн підписників", viewId = "", className = "ViewGroup", depth = 4),
            NodeSnapshot(text = "", contentDescription = "Поточне налаштування: усі сповіщення. Торкніться, щоб змінити.", viewId = "", className = "ViewGroup", depth = 4),
            NodeSnapshot(text = "", contentDescription = "Перейти до каналу \"Алексей Шевцов\"", viewId = "", className = "Button", depth = 5)
        )

        val state = nodeFinder.inspectFromSnapshots(snapshots)
        assertTrue(state is WatchWindowState.Watching)
        val watching = state as WatchWindowState.Watching
        assertTrue(watching.hasHeaderAnchor)
        assertEquals("itpedia", watching.video.channel)
        assertEquals("ТАЙВАНЬ - центр нашей цивилизации", watching.video.title)
    }

    @Test
    fun `extracts channel from official artist suffix and quoted go to channel prefix`() {
        val officialArtistSnapshots = listOf(
            NodeSnapshot(text = "", contentDescription = "Пауза", viewId = "player_control", className = "ImageView", depth = 2),
            NodeSnapshot(text = "Never Gonna Give You Up", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "", contentDescription = "Rick Astley, офіційний канал виконавця 4,57\u00a0млн підписників", viewId = "", className = "ViewGroup", depth = 4)
        )
        val artistState = nodeFinder.inspectFromSnapshots(officialArtistSnapshots) as WatchWindowState.Watching
        assertEquals("Rick Astley", artistState.video.channel)
        assertTrue(artistState.hasHeaderAnchor)

        val quotedPrefixSnapshots = listOf(
            NodeSnapshot(text = "", contentDescription = "Пауза", viewId = "player_control", className = "ImageView", depth = 2),
            NodeSnapshot(text = "Deep Dive Into Kotlin", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "", contentDescription = "Перейти до каналу \"Tech Channel\"", viewId = "", className = "Button", depth = 5)
        )
        val quotedState = nodeFinder.inspectFromSnapshots(quotedPrefixSnapshots) as WatchWindowState.Watching
        assertEquals("Tech Channel", quotedState.video.channel)
        assertTrue(quotedState.hasHeaderAnchor)
    }

    @Test
    fun `ignores section header prefixes like Vid From Ot as video title`() {
        val snapshots = listOf(
            NodeSnapshot(text = "", contentDescription = "Пауза", viewId = "player_control", className = "ImageView", depth = 2),
            NodeSnapshot(text = "Від: Mark Rober", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "From: 3Blue1Brown", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "От: Научпоп", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "Real Science Experiment Video", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "", contentDescription = "Mark Rober 50\u00a0млн підписників", viewId = "", className = "ViewGroup", depth = 4)
        )

        val state = nodeFinder.inspectFromSnapshots(snapshots) as WatchWindowState.Watching
        assertEquals("Real Science Experiment Video", state.video.title)
        assertEquals("Mark Rober", state.video.channel)
    }

    @Test
    fun `returns NotWatching when inline feed player is active without watch_player`() {
        val snapshots = listOf(
            NodeSnapshot(text = "", contentDescription = "", viewId = "com.google.android.youtube:id/inline_player_container", className = "FrameLayout", depth = 2),
            NodeSnapshot(text = "", contentDescription = "", viewId = "com.google.android.youtube:id/player_view", className = "FrameLayout", depth = 3),
            NodeSnapshot(text = "", contentDescription = "0 хвилин 37 секунд з 19 хвилин 11 секунд", viewId = "com.google.android.youtube:id/inline_playback_time_bar", className = "View", depth = 3),
            NodeSnapshot(text = "Містить пряму рекламу", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "Дописи", contentDescription = "", viewId = "", className = "TextView", depth = 4)
        )

        val state = nodeFinder.inspectFromSnapshots(snapshots)
        assertEquals(WatchWindowState.NotWatching, state)
    }

    @Test
    fun `ignores paid promotion badge and feed tab labels when extracting title`() {
        val snapshots = listOf(
            NodeSnapshot(text = "", contentDescription = "Пауза", viewId = "watch_player", className = "ImageView", depth = 2),
            NodeSnapshot(text = "Містить пряму рекламу", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "Дописи", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "Вступ до квантової фізики", contentDescription = "", viewId = "", className = "TextView", depth = 4),
            NodeSnapshot(text = "", contentDescription = "Науковий канал 120 тис. підписників", viewId = "", className = "ViewGroup", depth = 4)
        )

        val state = nodeFinder.inspectFromSnapshots(snapshots) as WatchWindowState.Watching
        assertEquals("Вступ до квантової фізики", state.video.title)
        assertEquals("Науковий канал", state.video.channel)
    }

    @Test
    fun `returns NotWatching on feed cards ending with play video description`() {
        val snapshots = listOf(
            NodeSnapshot(
                text = "",
                contentDescription = "Огляд нового ноутбука – 15 хвилин – Макашенец - 100 тис. переглядів – відтворити відео",
                viewId = "",
                className = "ViewGroup",
                depth = 3
            ),
            NodeSnapshot(text = "Найновіші відео", contentDescription = "", viewId = "", className = "TextView", depth = 4)
        )

        val state = nodeFinder.inspectFromSnapshots(snapshots)
        assertEquals(WatchWindowState.NotWatching, state)
    }
}
