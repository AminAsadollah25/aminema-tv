package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.CatalogSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonFilmographyTest {
    private fun row(person: String, work: String, en: String, year: String, kinds: String, imdb: String = "", fa: String = "") = """
        {"p":{"value":"http://www.wikidata.org/entity/$person"},"w":{"value":"http://www.wikidata.org/entity/$work"},
         "en":{"value":"$en"},"fa":{"value":"$fa"},"y":{"value":"$year"},"kinds":{"value":"$kinds"},
         "imdb":{"value":"$imdb"},"acted":{"value":"1"}}"""

    private fun body(vararg rows: String) = """{"results":{"bindings":[${rows.joinToString(",")}]}}"""

    @Test fun `a person's works keep kind, year and plain names`() {
        val works = PersonFilmography.parse(body(
            row("Q1", "Q10", "Emily in Paris", "2020", "Q526877 Q5398426", "tt8962124"),
            row("Q1", "Q11", "Ticket to Paradise", "2022", "Q11424", "tt14109724", "بلیت بهشت (فیلم ۲۰۲۲)"),
            row("Q1", "Q12", "Pilot", "2020", "Q21191270")
        )).getValue("Q1")
        assertEquals(listOf(CatalogKind.SERIES, CatalogKind.MOVIE), works.map { it.kind })
        assertEquals("بلیت بهشت", works[1].persianTitle)
        assertEquals("2022", works[1].year)
        assertTrue(works.all { it.acted && !it.directed })
    }

    @Test fun `only exact names are candidates`() {
        val search = """{"search":[{"id":"Q1","label":"Lucas Bravo"},{"id":"Q2","label":"Lucas Bravo de Laguna"},
            {"id":"Q3","label":"L. Bravo","match":{"text":"lucas bravo"}}]}"""
        assertEquals(listOf("Q1", "Q3"),
            PersonFilmography.candidates(search, CanonicalText.normalizeTitle("Lucas Bravo")))
    }

    @Test fun `a namesake is told apart by the title the viewer came from`() {
        val works = PersonFilmography.parse(body(
            row("Q1", "Q10", "One", "2001", "Q11424"), row("Q1", "Q11", "Two", "2002", "Q11424"),
            row("Q2", "Q12", "Emily in Paris", "2020", "Q5398426")
        ))
        val people = listOf("Q1", "Q2")
        assertEquals("Emily in Paris", PersonFilmography.choose(works, people, "Emily In Paris").single().title)
        assertEquals(2, PersonFilmography.choose(works, people, "").size)
    }

    @Test fun `library copies need the same kind and year`() {
        fun item(title: String, kind: CatalogKind, year: String, url: String) =
            CatalogItem(title = title, kind = kind, contentUrl = url, posterUrl = "", serviceId = "filmrooz", year = year)
        val all = listOf(
            item("Inheritance", CatalogKind.MOVIE, "2012", "https://x.test/1"),
            item("Inheritance", CatalogKind.MOVIE, "2020", "https://x.test/2"),
            item("Emily in Paris", CatalogKind.SERIES, "", "https://x.test/3")
        )
        val library = PersonFilmography.Library(
            listOf(CatalogSection(serviceId = "filmrooz", all = all)), emptyMap())
        fun work(title: String, year: String, kind: CatalogKind) =
            PersonFilmography.Work("Q1", title, "", year, "", kind, true, false)
        assertEquals("https://x.test/2", library.find(work("Inheritance", "2020", CatalogKind.MOVIE))?.contentUrl)
        assertEquals("https://x.test/3", library.find(work("Emily in Paris", "2020", CatalogKind.SERIES))?.contentUrl)
        assertNull(library.find(work("Inheritance", "1999", CatalogKind.MOVIE)))
        assertNull(library.find(work("Emily in Paris", "2020", CatalogKind.MOVIE)))
    }
}
