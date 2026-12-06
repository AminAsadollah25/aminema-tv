package com.amin.tvos.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FilmRoozPromoPolicyTest {
    private val source = "https://film.example/"

    @Test fun acceptsOnlyTheProvidersStableTrailerPage() {
        val url = "https://film.example/trailer/play/123/official-trailer/"
        assertEquals(url, FilmRoozPromoPolicy.trailerUrl(url, source))
        listOf(
            "$url?token=short-lived", "$url#other",
            "https://film.example/play/token/trailer.mp4",
            "https://film.example/stream/123/456/",
            "https://mirror.example/trailer/play/123/official-trailer/",
            "https://film.example:8080/trailer/play/123/official-trailer/",
            "https://viewer@film.example/trailer/play/123/official-trailer/",
            "http://film.example/trailer/play/123/official-trailer/",
            "https://film.example/trailer/play/123/../away/"
        ).forEach { assertNull(it, FilmRoozPromoPolicy.trailerUrl(it, source)) }
    }

    @Test fun keyMatchesAnExactTitleIdAndKeepsFilmsAndSeriesApart() {
        val id = FilmRoozPromoPolicy.filmKey("${source}post/film/123/original-name/")
        assertEquals(id, FilmRoozPromoPolicy.filmKey("${source}post/film/123/other-slug"))
        assertNotEquals(id, FilmRoozPromoPolicy.filmKey("https://mirror.example/post/film/123/other-slug"))
        val series = FilmRoozPromoPolicy.filmKey("${source}post/series/123/original-name/")
        assertNotEquals(null, series)
        assertNotEquals(id, series)
        assertEquals(series, FilmRoozPromoPolicy.filmKey("${source}post/series/123/other-slug/"))
        assertNull(FilmRoozPromoPolicy.filmKey("${source}post/person/123/name/"))
    }

    @Test fun wideArtMustBeSameOriginAndLandscape() {
        val art = "${source}img/1504-846/sample.jpg.webp"
        assertEquals(art, FilmRoozPromoPolicy.backdropUrl(art, source))
        assertNull(FilmRoozPromoPolicy.backdropUrl("${source}img/762-1142/poster.jpg", source))
        assertNull(FilmRoozPromoPolicy.backdropUrl("${source}img/240-42/logo.png", source))
        assertNull(FilmRoozPromoPolicy.backdropUrl("https://mirror.example/img/1504-846/banner.jpg", source))
    }

    @Test fun findsAnOrdinaryRelativeTrailerWithoutAcceptingMediaFilesOrOtherOrigins() {
        val html = """
            <a href="https://mirror.example/trailer/play/4/wrong/">other</a>
            <a href="/play/expiring/video.mp4">video</a>
            <a data-href="/trailer/play/12/not-a-link/">unpublished</a>
            <a href='/trailer/play/42/official-trailer/'>سایر تریلر ها</a>
        """.trimIndent()
        val filmPage = "${source}post/film/123/name/"
        assertEquals("${source}trailer/play/42/official-trailer/", FilmRoozPromoPolicy.findTrailerPage(html, filmPage, source))
        assertEquals("${source}trailer/play/42/official-trailer/", FilmRoozPromoPolicy.findTrailerPage(html, "${source}post/series/123/name/", source))
        assertNull(FilmRoozPromoPolicy.findTrailerPage(html, "https://mirror.example/post/film/123/name/", source))
    }
}
