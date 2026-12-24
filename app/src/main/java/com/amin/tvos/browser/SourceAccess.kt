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

    /** A login source is updated by itself when its catalogue is older than this. */
    const val STALE_MS = 6 * 60 * 60 * 1_000L

    /** An outage or an old catalogue is retried at most this often while the app is open. */
    const val STALE_RETRY_MS = 15 * 60 * 1_000L

    /** After this the last answer no longer says that the source is signed in today. */
    const val TRUST_MS = 24 * 60 * 60 * 1_000L

    private val SIGNED_OUT_ERRORS = setOf("login required", "login expired")

    fun isTracked(serviceId: String): Boolean =
        serviceId in LOGIN_SOURCES || serviceId in PUBLIC_SOURCES || serviceId in PUBLIC_CATALOGUE_SOURCES

    /** With [now], an answer older than [TRUST_MS] counts as not checked. */
    fun state(serviceId: String, section: CatalogSection?, now: Long? = null): State {
        val error = section?.error.orEmpty().trim()
        val hasItems = section != null &&
            (section.all.isNotEmpty() || section.movies.isNotEmpty() || section.series.isNotEmpty())
        if (serviceId in LOGIN_SOURCES) {
            return when {
                error.lowercase() in SIGNED_OUT_ERRORS -> State.SIGNED_OUT
                error.isNotEmpty() -> State.UNAVAILABLE
                hasItems && now != null && now - (section?.syncedAt ?: 0L) > TRUST_MS -> State.UNKNOWN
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
     * Login sources to sync when Home opens or comes back: the ones last seen signed out, so a
     * login made on the site shows up without pressing refresh, and the ones that did not answer
     * or were last read more than [STALE_MS] ago. Startup itself only refreshes public sources,
     * so without this FilmRooz stayed as old as the last press on refresh. The intervals keep
     * a source that stays down from starting a sync on every return.
     */
    fun dueForRecheck(
        sections: List<CatalogSection>,
        configuredIds: Set<String>,
        lastAttempt: Map<String, Long>,
        now: Long
    ): List<String> = LOGIN_SOURCES.filter { id ->
        val section = sections.firstOrNull { it.serviceId == id }
        val waited = now - (lastAttempt[id] ?: 0L)
        id in configuredIds && when (state(id, section)) {
            State.SIGNED_OUT -> waited >= RECHECK_INTERVAL_MS
            State.UNAVAILABLE -> waited >= STALE_RETRY_MS
            State.SIGNED_IN -> now - (section?.syncedAt ?: 0L) >= STALE_MS && waited >= STALE_RETRY_MS
            else -> false
        }
    }.sorted()
}
