package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.PersonRef
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CatalogStorageTest {
    @get:Rule val folder = TemporaryFolder()

    private val base = CatalogItem(title = "T", kind = CatalogKind.MOVIE, serviceId = "p",
        contentUrl = "https://p.test/movies/t")

    @Test fun cleanRowsAreReturnedUntouched() {
        val row = base.copy(imdbId = "tt0096895", qualityLabel = "1080p", country = "United States",
            genres = listOf("کمدی", "درام"), directors = listOf(PersonRef("Tim Burton")),
            cast = listOf(PersonRef("A B"), PersonRef("C D")), maxQualityHeight = 2160)
        assertSame(row, CatalogItemCleaner.clean(row))
    }

    /** The shortcut may never call a row clean that the full rules would still change. */
    @Test fun shortcutAgreesWithTheFullRules() {
        val texts = listOf("", " ", "a", "a b", " a", "a ", "a  b", "a\tb", "a\nb", "a\u00A0b", "\u00A0",
            "ژانر: درام", "Genre:Drama", "Genre Drama", "x".repeat(33), "y".repeat(61), "درام")
        val rows = texts.flatMap { t -> listOf(
            base.copy(imdbId = t), base.copy(qualityLabel = t), base.copy(country = t),
            base.copy(language = t), base.copy(genres = listOf(t)), base.copy(genres = listOf("a", t)),
            base.copy(directors = listOf(PersonRef(t))), base.copy(cast = listOf(PersonRef("A"), PersonRef(t)))
        ) } + listOf(
            base.copy(imdbId = "tt1234567"), base.copy(imdbId = " tt1234567"), base.copy(imdbId = "tt12"),
            base.copy(maxQualityHeight = -1), base.copy(maxQualityHeight = 9_000),
            base.copy(genres = listOf("a", "b", "c", "d", "e")),
            base.copy(cast = (1..7).map { PersonRef("N$it") }),
            base.copy(directors = (1..4).map { PersonRef("N$it") })
        )
        rows.forEach { row ->
            assertEquals(row.toString(), CatalogItemCleaner.repair(row), CatalogItemCleaner.clean(row))
            if (CatalogItemCleaner.isClean(row)) assertEquals(row, CatalogItemCleaner.repair(row))
        }
    }

    @Test fun everyProviderRouteKeepsItsKind() {
        mapOf(
            "https://farsiland.com/movies/x" to CatalogKind.MOVIE,
            "https://www.farsiland.com/tvshows/x" to CatalogKind.SERIES,
            "https://farsiland.com/episodes/x" to CatalogKind.SERIES,
            "https://farsiland.com/movies/" to null,
            "https://a.test/medias/movies/1" to CatalogKind.MOVIE,
            "https://a.test/medias/series/1" to CatalogKind.SERIES,
            "https://a.test/post/film/1" to CatalogKind.MOVIE,
            "https://a.test/post/series/1" to CatalogKind.SERIES,
            "https://a.test/fa/movies/1" to CatalogKind.MOVIE,
            "https://a.test/fa/shows/1" to CatalogKind.SERIES,
            "https://a.test/fa/shows/" to null,
            "https://a.test/" to null
        ).forEach { (url, kind) -> assertEquals(url, kind, com.amin.tvos.data.model.catalogKindFromUrl(url)) }
    }

    @Test fun atomicWriteReplacesTheFileAndLeavesNothingBehind() {
        val file = File(folder.root, "catalog.json").apply { writeText("old") }
        file.writeTextAtomically("تازه")
        assertEquals("تازه", file.readText())
        assertEquals(listOf("catalog.json"), folder.root.list()!!.toList())
    }

    @Test fun failedWriteKeepsThePreviousFile() {
        val target = File(folder.root, "busy").apply { mkdir(); File(this, "x").writeText("1") }
        assertTrue(runCatching { target.writeTextAtomically("new") }.isFailure)
        assertTrue(File(target, "x").exists())
        assertFalse(File(folder.root, "busy.new").exists())
    }
}
