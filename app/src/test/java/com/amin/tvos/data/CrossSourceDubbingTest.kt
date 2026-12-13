package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.CatalogSection
import org.junit.Assert.assertEquals
import org.junit.Test

class CrossSourceDubbingTest {
    private fun film(title: String, year: String, url: String, dub: Boolean = false, imdb: String = "") =
        CatalogItem(title = title, kind = CatalogKind.MOVIE, contentUrl = url, year = year,
            hasPersianDub = dub, imdbId = imdb, serviceId = if ("a.example" in url) "filmrooz" else "mymoviz")

    @Test fun aTitleDubbedOnlyOnTheOtherSourceCountsAsDubbed() {
        val picks = listOf(
            film("Wildwood", "2026", "https://a.example/post/film/1/wildwood/"),
            film("Proxies", "2026", "https://a.example/post/film/2/proxies/"),
            film("Clayface", "2026", "https://a.example/post/film/3/clayface/", imdb = "tt0000003"),
            film("Grin", "2025", "https://a.example/post/film/4/grin/")
        )
        val other = CatalogSection(
            serviceId = "mymoviz",
            movies = listOf(
                film("Wildwood (2025)", "", "https://b.example/movie/9", dub = true),
                film("Clayface", "", "https://b.example/movie/8", dub = true, imdb = "tt0000003"),
                film("Grin", "2021", "https://b.example/movie/7", dub = true),
                film("Proxies", "2026", "https://b.example/movie/6", dub = false)
            )
        )
        val marked = CrossSourceDubbing.mark(picks, listOf(other)).map { it.title to it.hasPersianDub }
        assertEquals(
            listOf("Wildwood" to true, "Proxies" to false, "Clayface" to true, "Grin" to false),
            marked
        )
    }

    @Test fun aSeriesNeverBorrowsAFilmsDub() {
        val series = CatalogItem(title = "Fargo", kind = CatalogKind.SERIES,
            contentUrl = "https://a.example/post/series/1/fargo/", year = "1996", serviceId = "filmrooz")
        val other = CatalogSection(serviceId = "mymoviz",
            movies = listOf(film("Fargo", "1996", "https://b.example/movie/1", dub = true)))
        assertEquals(false, CrossSourceDubbing.mark(listOf(series), listOf(other)).single().hasPersianDub)
    }

    @Test fun aSingleSourcePickGainsTheOtherSitesCopyOfTheSameTitle() {
        val pick = film("Wildwood", "2026", "https://a.example/post/film/1/wildwood/")
        val dubbed = film("Wildwood (2025)", "", "https://b.example/movie/9", dub = true)
        val other = film("Wildwood", "2014", "https://b.example/movie/3")
        val sections = listOf(
            CatalogSection(serviceId = "filmrooz", curatedMovies = listOf(pick)),
            CatalogSection(serviceId = "mymoviz", movies = listOf(dubbed, other))
        )
        val group = CrossSourceTitles.widen(pick, null, CrossSourceTitles.index(sections), emptyMap(), emptyMap())
        assertEquals(
            setOf(pick.contentUrl, dubbed.contentUrl),
            group?.variants?.map { it.item.contentUrl }?.toSet()
        )
        // A remake twelve years apart is never offered as the same title.
        val lone = film("Wildwood", "2014", "https://a.example/post/film/2/wildwood/")
        assertEquals(
            setOf(lone.contentUrl, other.contentUrl),
            CrossSourceTitles.widen(lone, null, CrossSourceTitles.index(sections), emptyMap(), emptyMap())
                ?.variants?.map { it.item.contentUrl }?.toSet()
        )
    }
}
