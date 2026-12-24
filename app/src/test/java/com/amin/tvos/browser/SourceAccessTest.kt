package com.amin.tvos.browser

import com.amin.tvos.browser.SourceAccess.State
import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.CatalogSection
import org.junit.Assert.assertEquals
import org.junit.Test

class SourceAccessTest {

    private val item = CatalogItem(title = "x", kind = CatalogKind.MOVIE, contentUrl = "https://example.test/x", serviceId = "test")

    private fun section(id: String, error: String = "", items: Boolean = true) =
        CatalogSection(serviceId = id, all = if (items) listOf(item) else emptyList(), error = error)

    @Test
    fun loginSourceStates() {
        assertEquals(State.SIGNED_IN, SourceAccess.state("parsiflix", section("parsiflix")))
        assertEquals(State.SIGNED_OUT, SourceAccess.state("filmrooz", section("filmrooz", "Login required", items = false)))
        assertEquals(State.SIGNED_OUT, SourceAccess.state("parsiflix", section("parsiflix", "Login expired")))
        assertEquals(State.UNAVAILABLE, SourceAccess.state("filmrooz", section("filmrooz", "timeout")))
        assertEquals(State.UNKNOWN, SourceAccess.state("filmrooz", null))
    }

    @Test
    fun publicSourcesNeverReadAsSignedOut() {
        assertEquals(State.PUBLIC, SourceAccess.state("farsiland", section("farsiland")))
        assertEquals(State.PUBLIC_CATALOGUE, SourceAccess.state("mymoviz", section("mymoviz")))
        // Old items kept from an earlier sync do not hide a current outage.
        assertEquals(State.UNAVAILABLE, SourceAccess.state("mymoviz", section("mymoviz", "Service unavailable")))
        assertEquals(State.UNKNOWN, SourceAccess.state("farsiland", null))
    }

    @Test
    fun anOldAnswerIsNotShownAsSignedIn() {
        val now = 100 * 24 * 60 * 60 * 1_000L
        val fresh = section("filmrooz").copy(syncedAt = now - 60_000L)
        assertEquals(State.SIGNED_IN, SourceAccess.state("filmrooz", fresh, now))
        assertEquals(State.UNKNOWN, SourceAccess.state("filmrooz", fresh.copy(syncedAt = now - 7 * 24 * 60 * 60 * 1_000L), now))
    }

    @Test
    fun oldOrUnreachableLoginSourcesUpdateThemselves() {
        val now = 100 * 24 * 60 * 60 * 1_000L
        val hour = 60 * 60 * 1_000L
        val ids = setOf("parsiflix", "filmrooz", "mymoviz")
        fun due(filmRooz: CatalogSection, last: Map<String, Long> = emptyMap()) = SourceAccess.dueForRecheck(
            listOf(section("parsiflix").copy(syncedAt = now), filmRooz, section("mymoviz")), ids, last, now)
        val week = section("filmrooz").copy(syncedAt = now - 7 * 24 * hour)
        assertEquals(listOf("filmrooz"), due(week))
        assertEquals(emptyList<String>(), due(week, mapOf("filmrooz" to now - 60_000L)))
        assertEquals(emptyList<String>(), due(section("filmrooz").copy(syncedAt = now - hour)))
        assertEquals(listOf("filmrooz"), due(section("filmrooz", "timeout").copy(syncedAt = now - hour)))
        assertEquals(emptyList<String>(), due(section("filmrooz", "timeout"), mapOf("filmrooz" to now - 5 * 60_000L)))
    }

    @Test
    fun recheckOnlySignedOutLoginSourcesAndThrottle() {
        val sections = listOf(
            section("parsiflix").copy(syncedAt = 1_000_000L),
            section("filmrooz", "Login required", items = false),
            section("mymoviz", "timeout")
        )
        val ids = setOf("parsiflix", "filmrooz", "mymoviz", "farsiland")
        assertEquals(listOf("filmrooz"), SourceAccess.dueForRecheck(sections, ids, emptyMap(), now = 1_000_000L))
        assertEquals(
            emptyList<String>(),
            SourceAccess.dueForRecheck(sections, ids, mapOf("filmrooz" to 990_000L), now = 1_000_000L)
        )
        assertEquals(
            listOf("filmrooz"),
            SourceAccess.dueForRecheck(sections, ids, mapOf("filmrooz" to 900_000L), now = 1_000_000L)
        )
        // A source removed from the user's services is never synced.
        assertEquals(emptyList<String>(), SourceAccess.dueForRecheck(sections, setOf("parsiflix"), emptyMap(), 1_000_000L))
    }
}
