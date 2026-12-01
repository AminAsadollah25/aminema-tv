package com.amin.tvos.browser

import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.CatalogSection
import org.junit.Assert.*
import org.junit.Test

class CatalogBootstrapPolicyTest {
    private val iranian = setOf("farsiland", "filmrooz", "mymoviz")
    private fun needed(ready: Boolean = true, attempted: Boolean = false,
                       ids: Set<String> = iranian, sections: List<CatalogSection> = emptyList()) =
        CatalogBootstrapPolicy.needsBootstrap(ready, attempted, ids, sections)

    @Test fun migrationWithOnlyForeignCacheNeedsIranianBootstrap() {
        assertTrue(needed(sections = listOf(CatalogSection("filmrooz"))))
    }
    @Test fun waitForCompleteCacheAndConfiguredProvider() {
        assertFalse(needed(ready = false))
        assertFalse(needed(ids = setOf("filmrooz")))
    }
    @Test fun oneAttemptEvenWhenNetworkFails() {
        assertFalse(needed(attempted = true))
        assertTrue(needed(sections = listOf(CatalogSection("farsiland", error = "timeout"))))
    }
    @Test fun existingRowsInAnyCatalogWindowMustNotTriggerScan() {
        val item = CatalogItem("Cached", CatalogKind.MOVIE,
            "https://farsiland.com/movies/cached/", serviceId = "farsiland")
        listOf(CatalogSection("farsiland", all = listOf(item)),
            CatalogSection("farsiland", movies = listOf(item)),
            CatalogSection("farsiland", series = listOf(item.copy(kind = CatalogKind.SERIES))))
            .forEach { assertFalse(needed(sections = listOf(it))) }
    }

    @Test fun introPicksOnlyOneStalePublicProviderAndPrefersOldestCache() {
        fun section(id: String, time: Long) = CatalogSection(id, syncedAt = time,
            movies = listOf(CatalogItem("Cached", CatalogKind.MOVIE,
                "https://example.test/movies/1", serviceId = id)))
        val now = 4_000_000L
        val sections = listOf(section("farsiland", 1_000_000), section("mymoviz", 2_000_000))
        fun pick(intro: Boolean = true, attempted: Boolean = false, ready: Boolean = true,
                 cache: List<CatalogSection> = sections, ids: Set<String> = iranian) =
            CatalogBootstrapPolicy.startupProvider(ready, attempted, intro, ids, cache, now)
        assertEquals("farsiland", pick())
        assertEquals("mymoviz", pick(cache = listOf(section("farsiland", now), sections[1])))
        assertNull(pick(cache = listOf(section("farsiland", now), section("mymoviz", now))))
        assertNull(pick(intro = false))
        assertNull(pick(attempted = true))
        assertNull(pick(ready = false))
        assertNull(pick(ids = setOf("parsiflix", "filmrooz")))
        assertEquals("farsiland", pick(intro = false, cache = emptyList()))
    }
}
