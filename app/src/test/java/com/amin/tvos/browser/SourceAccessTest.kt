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
    fun recheckOnlySignedOutLoginSourcesAndThrottle() {
        val sections = listOf(
            section("parsiflix"),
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
