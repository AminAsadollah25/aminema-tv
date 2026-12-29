package com.amin.tvos.data

import com.amin.tvos.data.model.Episode
import com.amin.tvos.data.model.Season
import com.amin.tvos.ui.home.newEpisodeLabel
import com.amin.tvos.ui.home.publishedDay
import com.amin.tvos.ui.spotlight.episodeByAction
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NewEpisodesTest {
    private val site = "https://farsiland.com"
    private val now = Instant.parse("2026-12-24T20:00:00Z").toEpochMilli()
    private fun row(date: String, slug: String, title: String, image: String = "$site/wp-content/uploads/a.jpg") =
        """{"date_gmt":"$date","link":"$site/episodes/$slug/","title":{"rendered":"$title"},"yoast_head_json":{"og_image":[{"url":"$image"}]}}"""

    @Test fun episodeAddressesAreReadExactly() {
        assertEquals(EpisodePage("taxi", 0, 12, false), EpisodePage.parse("$site/episodes/taxi-ep12/"))
        assertEquals(EpisodePage("eshghe-abadi", 4, 8, false), EpisodePage.parse("$site/episodes/eshghe-abadi-se04-ep08/"))
        assertEquals(EpisodePage("zane-rooz", 5, 30, true), EpisodePage.parse("$site/episodes/zane-rooz-se05-ep30-final-episode/"))
        assertNull(EpisodePage.parse("$site/tvshows/taxi/"))
        assertNull(EpisodePage.parse("$site/episodes/del-3/"))
        assertNull(EpisodePage.parse("https://example.test/episodes/taxi-ep12/"))
    }

    @Test fun oneCardPerSeriesWithItsNewestEpisodeNewestFirst() {
        val list = NewEpisodesParser.episodes("[" + listOf(
            row("2026-12-23T19:01:34", "taxi-ep12", "Taxi EP12 (Final Episode)"),
            row("2026-12-24T11:55:15", "dore-amir-ep12", "Dore Amir EP12", "https://ads.example.test/x.jpg"),
            row("2026-12-22T16:01:20", "spin-off-ep02", "Spin Off EP02"),
            row("2026-12-22T16:00:20", "spin-off-ep03", "Spin Off EP03"),
            row("2026-11-01T00:00:00", "old-ep01", "Old EP01"),
            row("2026-12-24T00:00:00", "no-number", "No number")
        ).joinToString(",") + "]", now)
        assertEquals(listOf("Dore Amir" to 12, "Taxi" to 12, "Spin Off" to 3), list.map { it.title to it.number })
        assertEquals(listOf(false, true, false), list.map { it.isFinal })
        assertEquals("$site/tvshows/taxi/", list[1].seriesUrl)
        assertEquals("", list[0].imageUrl)
    }

    @Test fun onlyExistingSeriesPagesAndRealPersianNamesAreUsed() {
        assertEquals(mapOf("$site/tvshows/taxi/" to "$site/wp-content/p.jpg"), NewEpisodesParser.posters(
            """[{"slug":"taxi","yoast_head_json":{"og_image":[{"url":"$site/wp-content/p.jpg"}]}}]"""))
        assertEquals("تاکسی", NewEpisodesParser.persianName("<h1>Taxi</h1><h2>Taxi / تاکسی</h2><h2>Cast</h2>"))
        assertEquals("", NewEpisodesParser.persianName("<h2>Spin Off</h2><h2>Synopsis</h2>"))
    }

    @Test fun onlyAWidePictureOfEnoughSizeFillsTheSlideshow() {
        val base = NewEpisode("p", "s", "t", number = 1, publishedAt = now, imageUrl = "https://farsiland.com/wp-content/a.jpg")
        assertEquals(true, base.hasWideImage) // saved before sizes were read
        assertEquals(true, base.copy(imageWidth = 1280, imageHeight = 720).hasWideImage)
        assertEquals(false, base.copy(imageWidth = 960, imageHeight = 1280).hasWideImage)
        assertEquals(false, base.copy(imageWidth = 720, imageHeight = 480).hasWideImage)
        assertEquals(false, base.copy(imageUrl = "").hasWideImage)
    }

    @Test fun labelsUseThePersianDayAndNameTheSeasonOnlyWhenItSaysSomething() {
        val zone = ZoneId.of("Europe/Amsterdam")
        fun day(at: String) = publishedDay(Instant.parse(at).toEpochMilli(), now, zone)
        assertEquals("امروز", day("2026-12-24T00:30:00Z"))
        assertEquals("دیروز", day("2026-12-23T19:00:00Z"))
        assertEquals("۳ روز پیش", day("2026-12-21T10:00:00Z"))
        val episode = NewEpisode("p", "s", "t", season = 4, number = 8, publishedAt = now)
        assertEquals("فصل ۴ · قسمت ۸", newEpisodeLabel(episode))
        assertEquals("قسمت ۸", newEpisodeLabel(episode.copy(season = 0)))
    }

    @Test fun theUnfinishedEpisodeIsFoundByItsPage() {
        val season = Season("1", "فصل 1", listOf(Episode("11", "قسمت 11", "$site/episodes/taxi-ep11/", true, false),
            Episode("12", "قسمت 12", "$site/episodes/taxi-ep12/", true, false)))
        assertEquals("12", episodeByAction(listOf(season), "$site/episodes/taxi-ep12")?.second?.id)
        assertNull(episodeByAction(listOf(season), ""))
        assertNull(episodeByAction(listOf(season), "$site/episodes/taxi-ep13/"))
    }
}
