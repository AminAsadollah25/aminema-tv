package com.amin.tvos.data

import com.amin.tvos.data.model.PlaybackSession
import org.junit.Assert.assertEquals
import org.junit.Test

class FollowedSeriesTest {
    private fun farsi(page: String, at: Long, title: String = "زرافه") = PlaybackSession("f$page", title, serviceId = "farsiland",
        serviceName = "", contentUrl = "https://farsiland.com/tvshows/zarrafeh/",
        playbackUrl = "https://farsiland.com/episodes/$page/", lastPlayed = at, resumePosition = 600_000L, duration = 2_800_000L)
    private fun parsi(at: Long, action: String = "", position: Long = 0L, title: String = "زرافه") = PlaybackSession("p$action$title", title,
        serviceId = "parsiflix", serviceName = "", contentUrl = "https://app.parsiflix.com/medias/series/399",
        playbackUrl = "https://app.parsiflix.com/medias/series/399", lastPlayed = at, resumePosition = position,
        syncedFromAccount = position == 0L, episodeAction = action)

    @Test fun reallyPlayedBeatsALaterAccountRefresh() {
        val played = farsi("zarrafeh-ep02", at = 1L)
        assertEquals(listOf(played), FollowedSeries.merge(listOf(parsi(at = 9L), played)))
    }

    @Test fun theFurtherEpisodeWinsWhicheverSiteItWasOn() {
        val second = farsi("zarrafeh-ep02", at = 1L)
        val third = parsi(at = 9L, action = "#parsiflix-s0-epnum-3", position = 50_000L)
        val first = parsi(at = 9L, action = "#parsiflix-s0-epnum-1", position = 50_000L)
        assertEquals(listOf(third), FollowedSeries.merge(listOf(second, third)))
        assertEquals(listOf(second), FollowedSeries.merge(listOf(first, second)))
    }

    @Test fun otherSeriesAndMoviesStayAsTheyAre() {
        val list = listOf(parsi(at = 3L, title = "تاکسی"), farsi("zarrafeh-ep02", at = 2L),
            PlaybackSession("m", "زرافه", serviceId = "parsiflix", serviceName = "",
                contentUrl = "https://app.parsiflix.com/medias/movies/1", playbackUrl = "x", lastPlayed = 1L))
        assertEquals(list, FollowedSeries.merge(list))
    }
}
