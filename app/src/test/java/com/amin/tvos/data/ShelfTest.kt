package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.PlaybackSession
import com.amin.tvos.data.model.SpotlightItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000 * day
    private val hour = 3_600_000L

    private fun session(title: String, path: String, service: String = "filmrooz", position: Long = 0, account: Boolean = false,
                        action: String = "", at: Long = now) = PlaybackSession(
        id = path, title = title, serviceId = service, serviceName = service, contentUrl = "https://x.test$path",
        playbackUrl = "https://x.test$path", lastPlayed = at, resumePosition = position,
        duration = if (position > 0) hour else 0, syncedFromAccount = account, episodeAction = action)

    private fun shelves(vararg sessions: PlaybackSession, latest: Map<String, Pair<Int, Int>> = emptyMap()) =
        Shelf.arrange(Shelf.observe(ShelfData(), sessions.toList(), now), latest, now)

    private fun opened(title: String, path: String, kind: CatalogKind = CatalogKind.MOVIE) =
        SpotlightItem(title = title, kind = kind, contentUrl = "https://x.test$path", serviceId = "filmrooz")

    @Test fun `a finished film is history and a half watched one stays`() {
        val result = shelves(session("Done", "/post/film/1/", position = hour * 95 / 100),
            session("Half", "/post/film/2/", position = hour / 2))
        assertEquals(listOf("Half"), result.ready.map { it.title.title })
        assertEquals("30 دقیقه مانده", result.ready.single().label)
        assertEquals(listOf("Done"), result.history.map { it.title.title })
    }

    @Test fun `a film only the account knows is history, a series stays behind local ones`() {
        val result = shelves(session("Film", "/post/film/1/", account = true),
            session("Show", "/post/series/2/", account = true),
            session("Half", "/post/film/3/", position = hour / 2, at = now - 5 * day))
        assertEquals(listOf("Half", "Show"), result.ready.map { it.title.title })
        assertEquals(listOf("Film"), result.history.map { it.title.title })
    }

    @Test fun `a series leaves after its last episode and returns with a new one`() {
        val watched = session("Show", "/post/series/2/", position = hour * 95 / 100, action = "#filmrooz-s2-box0-epnum-10")
        val key = Shelf.key(CatalogKind.SERIES, "Show")
        assertEquals("تا قسمت 10 • فصل 2 دیدی", shelves(watched, latest = mapOf(key to (2 to 10))).history.single().label)
        assertEquals("قسمت 10 • فصل 2 را دیدی", shelves(watched, latest = mapOf(key to (2 to 11))).ready.single().label)
        assertEquals(1, shelves(watched, latest = mapOf(key to (3 to 1))).ready.size)
        // The site gave no season, so nothing proves this was the last one.
        assertEquals(1, shelves(watched, latest = mapOf(key to (0 to 10))).ready.size)
        assertEquals(1, shelves(watched).ready.size)
    }

    @Test fun `ParsiFlix seasons start at zero`() {
        val result = shelves(session("Show", "/medias/series/2", "parsiflix", hour / 2, action = "#parsiflix-s0-epnum-4"))
        assertEquals("ادامهٔ قسمت 4", result.ready.single().label)
        assertEquals(1, result.ready.single().title.season)
    }

    @Test fun `an account refresh does not make an old title recent`() {
        val first = Shelf.observe(ShelfData(), listOf(session("Half", "/post/film/3/", position = hour / 2, at = now - 50 * day)), now)
        val refreshed = Shelf.observe(first, listOf(session("Half", "/post/film/3/", position = hour / 2, at = now)), now)
        assertEquals(now - 50 * day, refreshed.titles.single().playedAt)
        assertEquals("نیمه‌کاره", Shelf.arrange(refreshed, emptyMap(), now).history.single().label)
        val resumed = Shelf.observe(refreshed, listOf(session("Half", "/post/film/3/", position = hour / 2 + 60_000, at = now)), now)
        assertEquals(1, Shelf.arrange(resumed, emptyMap(), now).ready.size)
    }

    @Test fun `opened titles come forward for three weeks and never repeat a played one`() {
        var data = Shelf.observe(ShelfData(), listOf(session("Half", "/post/film/3/", position = hour / 2, at = now - day)), now)
        data = Shelf.opened(data, opened("Found", "/post/film/9/"), fromSearch = true, now = now)
        data = Shelf.opened(data, opened("Half", "/other/film/3/"), fromSearch = false, now = now - 2 * day)
        val result = Shelf.arrange(data, emptyMap(), now)
        assertEquals(listOf("Found" to "از جستجو", "Half" to "30 دقیقه مانده"), result.ready.map { it.title.title to it.label })
        assertEquals(listOf("Half"), Shelf.arrange(data, emptyMap(), now + 22 * day).ready.map { it.title.title })
    }

    @Test fun `a finished film opened again stays in the history`() {
        var data = Shelf.observe(ShelfData(), listOf(session("Done", "/post/film/1/", position = hour * 95 / 100, at = now - day)), now)
        data = Shelf.opened(data, opened("Done", "/post/film/1/"), fromSearch = false, now = now)
        assertTrue(Shelf.arrange(data, emptyMap(), now).ready.isEmpty())
    }

    @Test fun `moving to the history can be undone and ends when it is played again`() {
        val data = Shelf.observe(ShelfData(), listOf(session("Half", "/post/film/3/", position = hour / 2, at = now - day)), now)
        val key = Shelf.key(CatalogKind.MOVIE, "Half")
        val away = Shelf.putAway(data, key, true, now)
        assertTrue(Shelf.arrange(away, emptyMap(), now).history.single().putAway)
        assertEquals(1, Shelf.arrange(Shelf.putAway(away, key, false, now), emptyMap(), now).ready.size)
        val played = Shelf.observe(away, listOf(session("Half", "/post/film/3/", position = hour / 2 + 60_000, at = now + hour)), now + hour)
        assertEquals(1, Shelf.arrange(played, emptyMap(), now + hour).ready.size)
    }

    @Test fun `the history outlives the player's own list`() {
        val data = Shelf.observe(ShelfData(), listOf(session("Done", "/post/film/1/", position = hour * 95 / 100)), now)
        val later = Shelf.observe(data, listOf(session("Half", "/post/film/3/", position = hour / 2)), now)
        assertEquals(listOf("Done"), Shelf.arrange(later, emptyMap(), now).history.map { it.title.title })
    }

    @Test fun `searches keep the newest first without repeats`() {
        var data = ShelfData()
        for (q in listOf("Emily", "تاکسی", "emily ", " ")) data = Shelf.searched(data, q)
        assertEquals(listOf("emily", "تاکسی"), data.searches)
    }
}
