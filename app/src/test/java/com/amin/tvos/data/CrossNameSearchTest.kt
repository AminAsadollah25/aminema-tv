package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.SearchResult
import org.junit.Assert.assertEquals
import org.junit.Test

class CrossNameSearchTest {
    private fun hit(title: String, service: String, kind: CatalogKind = CatalogKind.SERIES, year: String = "") =
        SearchResult(title, kind, "https://$service.test/${title.hashCode()}", "", service, year = year)

    private val emily = hit("Emily in Paris", "mymoviz", year = "2020")
    // What FilmRooz really answers to «امیلی در پاریس» (24 Dec 2026).
    private val unrelated = listOf(hit("Midnight in Paris", "filmrooz", CatalogKind.MOVIE), hit("Lovers in Paris", "filmrooz"))

    @Test fun asksFilmRoozForTheEnglishNameMyMovizKnows() {
        assertEquals(listOf("Emily in Paris"), CrossNameSearch.namesToAsk("امیلی در پاریس", listOf(emily), unrelated))
        assertEquals(emptyList<String>(), CrossNameSearch.namesToAsk("Emily in Paris", listOf(emily), unrelated))
        assertEquals(emptyList<String>(), CrossNameSearch.namesToAsk("امیلی در پاریس", listOf(emily), listOf(hit("Emily In Paris", "filmrooz"))))
        assertEquals(emptyList<String>(), CrossNameSearch.namesToAsk("امیلی در پاریس", emptyList(), unrelated))
    }

    @Test fun keepsOnlyTheNamedTitleFromTheSecondAnswer() {
        val answer = listOf(hit("Emily in Paris", "filmrooz"), hit("Six in Paris", "filmrooz"),
            hit("Emily in Paris", "filmrooz", CatalogKind.MOVIE), hit("Emily in Paris", "filmrooz", year = "1999"))
        assertEquals(listOf(answer[0]), CrossNameSearch.confirmed(answer, listOf(emily)))
    }

    @Test fun agreedTitlesComeBeforeLooseAnswers() {
        val onFilmRooz = hit("Emily in Paris", "filmrooz")
        val order = CrossNameSearch.trustOrder(unrelated + onFilmRooz + hit("Finding Emily", "mymoviz") + emily)
        assertEquals(listOf("Emily in Paris", "Emily in Paris", "Finding Emily", "Midnight in Paris", "Lovers in Paris"), order.map { it.title })
    }

    @Test fun saysWhichSiteDidNotAnswer() {
        assertEquals("", CrossNameSearch.problems(emptyMap()))
        assertEquals("FilmRooz: وارد نشده  ·  MyMoviz جواب نداد",
            CrossNameSearch.problems(linkedMapOf("FilmRooz" to "Login required", "MyMoviz" to "timeout")))
    }
}
