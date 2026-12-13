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

    @Test fun aTitlePageWithItsOwnTrailerPlayerIsItsOwnTrailerSurface() {
        val filmPage = "${source}post/film/5745353/proxies/"
        val html = """
            <a href="/user/panel">panel</a>
            <script> var ntrailer=setInterval(function(){ issettrailer = is_setup = true;
            ap = jwplayer("ap_box").setup({ autostart: false, playlist: [{
                sources: fileList[0], title: "", image: "/img/1180-662/a1b2c3.jpg.webp"
            }], primary: renderingMode }); },500);</script>
        """.trimIndent()
        assertEquals(filmPage, FilmRoozPromoPolicy.findTrailerPage(html, filmPage, source))
        assertEquals("${source}img/1180-662/a1b2c3.jpg.webp", FilmRoozPromoPolicy.findBackdrop(html, filmPage, source))
        // A proper trailer link still wins over the inline player.
        val linked = "<a href=\"/trailer/play/9/official-trailer/\">t</a>\n$html"
        assertEquals("${source}trailer/play/9/official-trailer/", FilmRoozPromoPolicy.findTrailerPage(linked, filmPage, source))
        // No trailer player, no trailer; a portrait still is not landscape art.
        assertNull(FilmRoozPromoPolicy.findTrailerPage("<a href=\"/user/panel\">p</a>", filmPage, source))
        assertNull(FilmRoozPromoPolicy.findBackdrop("image: \"/img/762-1142/poster.jpg\"", filmPage, source))
    }

    @Test fun onlyExactTitlePagesArePlayableBesideTrailerPages() {
        assertEquals("${source}post/series/1337881/9-1-1/", FilmRoozPromoPolicy.playableTrailerUrl("${source}post/series/1337881/9-1-1/", source))
        assertEquals("${source}post/film/1/mr.-robot/", FilmRoozPromoPolicy.playableTrailerUrl("${source}post/film/1/mr.-robot/", source))
        listOf(
            "${source}post/film/1/../../away/",
            "${source}post/film/1/name/?x=1",
            "${source}post/person/1/name/",
            "https://mirror.example/post/film/1/name/",
            "${source}post/film/1/name/extra/"
        ).forEach { assertNull(it, FilmRoozPromoPolicy.playableTrailerUrl(it, source)) }
    }

    @Test fun thePlayPagePosterComesFromThisTitlesOwnPlayLink() {
        val filmPage = "${source}post/film/5745560/batman/"
        val html = """
            <div onclick="javascript:tmpURL = '/stream/77/123/?lang=original&h=2160';">other title</div>
            <div onclick="javascript:tmpURL = '/stream/381532/5745560/?lang=original&h=1080';">play</div>
        """.trimIndent()
        val stream = "${source}stream/381532/5745560/?lang=original&h=480"
        assertEquals(stream, FilmRoozPromoPolicy.findStreamPage(html, filmPage, source))
        assertNull(FilmRoozPromoPolicy.findStreamPage("tmpURL = '/stream/77/123/'", filmPage, source))
        assertNull(FilmRoozPromoPolicy.findStreamPage(html, "https://mirror.example/post/film/5745560/batman/", source))
        val player = "file: 'x', image: '/img/1999-1124/ca765bb10c.jpg.webp', title: ''"
        assertEquals("${source}img/1999-1124/ca765bb10c.jpg.webp", FilmRoozPromoPolicy.findBackdrop(player, stream, source))
        // The trailer still sits one folder deeper and is accepted as landscape art too.
        val still = "image: \"/img/1180-662/trailer/aac7023.jpg.webp\""
        assertEquals("${source}img/1180-662/trailer/aac7023.jpg.webp", FilmRoozPromoPolicy.findBackdrop(still, filmPage, source))
    }
}
