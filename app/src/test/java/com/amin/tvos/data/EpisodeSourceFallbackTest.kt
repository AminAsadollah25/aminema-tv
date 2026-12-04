package com.amin.tvos.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodeSourceFallbackTest {
    @Test fun ordinaryTitleRoutes() {
        listOf(
            "https://provider.test/medias/series/12",
            "https://provider.test/tvshows/example/",
            "https://provider.test/post/series/example/",
            "https://provider.test/fa/shows/example"
        ).forEach { page ->
            assertEquals(page, EpisodeSourceFallback.titlePage("$page?ignored=value#details", "https://provider.test"))
        }
    }

    @Test fun rejectsNonTitleAndUntrustedRoutes() {
        listOf(
            "http://provider.test/tvshows/example/",
            "https://unrelated.test/tvshows/example/",
            "https://user@provider.test/tvshows/example/",
            "https://provider.test:8443/tvshows/example/",
            "https://provider.test/tvshows/",
            "https://provider.test/episodes/example/",
            "https://provider.test/post/series/%2e%2e/",
            "https://provider.test/post/series/example.m3u8",
            "https://provider.test/medias/series/12/play"
        ).forEach { page ->
            assertNull(page, EpisodeSourceFallback.titlePage(page, "https://provider.test"))
        }
    }

    @Test fun currentMyMovizTitleOpensManualFallbackButNotWatchRoute() {
        val source = "https://mymoviz.co/"
        val title = "https://mymoviz.co/tvshows/225930/sword-and-silence-2026"
        assertEquals(title, EpisodeSourceFallback.titlePage("$title?s=1#episodes", source))
        assertNull(EpisodeSourceFallback.titlePage("https://mymoviz.co/watch/225930/1/1", source))
        assertNull(EpisodeSourceFallback.titlePage("https://other.test/tvshows/42/title", "https://other.test"))
    }
}
