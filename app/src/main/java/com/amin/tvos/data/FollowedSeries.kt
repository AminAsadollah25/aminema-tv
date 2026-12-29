package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.PlaybackSession
import com.amin.tvos.data.model.catalogKindFromUrl

/**
 * An Iranian series watched on both ParsiFlix and FarsiLand is one card. The times cannot decide:
 * every account refresh gives all ParsiFlix entries the time of that refresh. Really played
 * beats a bare account entry, then the further episode, then the time.
 */
internal object FollowedSeries {
    private val iranian = setOf("parsiflix", "farsiland")

    fun merge(sessions: List<PlaybackSession>): List<PlaybackSession> {
        val best = sessions.filter { key(it) != null }.groupBy { key(it) }
            .mapValues { (_, same) -> same.maxWith(order) }
        return sessions.filter { session -> key(session)?.let { best[it] === session } ?: true }
    }

    private fun key(session: PlaybackSession): String? =
        if (session.serviceId !in iranian || catalogKindFromUrl(session.contentUrl) != CatalogKind.SERIES) null
        else CanonicalText.normalizeTitle(session.title).ifBlank { null }

    private val order = compareBy<PlaybackSession>(
        { !it.syncedFromAccount && it.resumePosition > 0L },
        { episode(it).first }, { episode(it).second }, { it.lastPlayed }
    )

    /** Season (first is 1) and episode; 0 when unknown. ParsiFlix counts its seasons from 0. */
    fun episode(session: PlaybackSession): Pair<Int, Int> {
        EpisodePage.parse(session.playbackUrl)?.let { return it.season.coerceAtLeast(1) to it.number }
        val number = EpisodeResumePolicy.episode(session.episodeAction).toIntOrNull() ?: return 0 to 0
        val season = EpisodeResumePolicy.season(session.episodeAction).toIntOrNull() ?: 0
        return (if (session.serviceId == "parsiflix") season + 1 else season.coerceAtLeast(1)) to number
    }
}
