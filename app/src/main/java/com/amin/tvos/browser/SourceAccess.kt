package com.amin.tvos.browser

import com.amin.tvos.data.model.CatalogSection

/**
 * What the app knows about access to each catalogue source, read only from the last catalogue
 * sync result. It never reads cookies, tokens or stored passwords: a login source counts as
 * signed in when its own signed-in pages could be read, and signed out when the sync script
 * saw the site's logged-out state ("Login required").
 */
object SourceAccess {

    enum class State {
        /** The site's signed-in pages answered. */
        SIGNED_IN,

        /** The site answered with its logged-out state. */
        SIGNED_OUT,

        /** No account is needed for the catalogue or for playback. */
        PUBLIC,

        /** The catalogue is public; playing may still ask for the site's own account. */
        PUBLIC_CATALOGUE,

        /** The site did not answer (timeout, outage, empty page). */
        UNAVAILABLE,

        /** Not checked yet. */
        UNKNOWN
    }

    /** Sources whose catalogue is only readable while signed in. */
    val LOGIN_SOURCES = setOf("parsiflix", "filmrooz")

    private val PUBLIC_SOURCES = setOf("farsiland")
    private val PUBLIC_CATALOGUE_SOURCES = setOf("mymoviz")

    /** Coming back to the app re-checks a signed-out source at most this often. */
    const val RECHECK_INTERVAL_MS = 90_000L

    private val SIGNED_OUT_ERRORS = setOf("login required", "login expired")

    fun isTracked(serviceId: String): Boolean =
        serviceId in LOGIN_SOURCES || serviceId in PUBLIC_SOURCES || serviceId in PUBLIC_CATALOGUE_SOURCES

    fun state(serviceId: String, section: CatalogSection?): State {
        val error = section?.error.orEmpty().trim()
        val hasItems = section != null &&
            (section.all.isNotEmpty() || section.movies.isNotEmpty() || section.series.isNotEmpty())
        if (serviceId in LOGIN_SOURCES) {
            return when {
                error.lowercase() in SIGNED_OUT_ERRORS -> State.SIGNED_OUT
                error.isNotEmpty() -> State.UNAVAILABLE
                hasItems -> State.SIGNED_IN
                else -> State.UNKNOWN
            }
        }
        val healthy = if (serviceId in PUBLIC_SOURCES) State.PUBLIC else State.PUBLIC_CATALOGUE
        return when {
            error.isNotEmpty() -> State.UNAVAILABLE
            hasItems -> healthy
            else -> State.UNKNOWN
        }
    }

    /**
     * Login sources to sync again when the app comes back to the front: the ones last seen
     * signed out, so a login made on the site shows up without pressing refresh. Each one is
     * re-checked at most once per [RECHECK_INTERVAL_MS], so leaving a site still signed out
     * does not start a sync on every return.
     */
    fun dueForRecheck(
        sections: List<CatalogSection>,
        configuredIds: Set<String>,
        lastAttempt: Map<String, Long>,
        now: Long
    ): List<String> = LOGIN_SOURCES.filter { id ->
        id in configuredIds &&
            state(id, sections.firstOrNull { it.serviceId == id }) == State.SIGNED_OUT &&
            now - (lastAttempt[id] ?: 0L) >= RECHECK_INTERVAL_MS
    }.sorted()
}
