package com.amin.tvos.data

import com.amin.tvos.data.model.LiveChannel
import com.amin.tvos.data.model.LiveChannelHealth
import com.amin.tvos.data.model.LiveHealthStatus
import com.amin.tvos.data.model.StreamingService
import java.net.URI

internal const val CURATED_IPTV_PROVIDER = "iptv-org-curated"

internal fun isCuratedPublicLiveRoute(source: LiveChannelSource, url: URI): Boolean =
    source.service.id == CURATED_IPTV_PROVIDER && source.channel.publicHls &&
        url.scheme.equals("https", ignoreCase = true) && !url.host.isNullOrBlank() &&
        url.rawUserInfo == null && (url.port == -1 || url.port == 443) &&
        url.path.orEmpty().endsWith(".m3u8", ignoreCase = true)

/** A channel together with the provider page that owns it. */
data class LiveChannelSource(
    val service: StreamingService,
    val channel: LiveChannel
)

fun liveChannelKey(source: LiveChannelSource): String =
    "${source.service.id}:${source.channel.id}"

fun liveChannelSources(services: List<StreamingService>): List<LiveChannelSource> =
    services.flatMap { service ->
        service.liveTv?.channels.orEmpty().map { channel ->
            LiveChannelSource(service, channel)
        }
    }

/** Independent TV card identity; route order can change as playback is confirmed. */
data class LiveStation(val id: String, val routes: List<LiveChannelSource>) {
    val primary: LiveChannelSource get() = routes.first()
    val alternate: LiveChannelSource? get() = routes.drop(1).firstOrNull {
        !it.channel.manualPage && it.service.id != primary.service.id
    }
}

internal enum class LiveStationStatus { PLAYED, FAILED, UNTESTED, UNCERTAIN }

/** A failed mirror is not a failed station; every available route must have failed. */
internal fun liveStationStatus(station: LiveStation, health: Map<String, LiveChannelHealth>): LiveStationStatus {
    val readings = station.routes.map { route -> health[liveChannelKey(route)].takeUnless { route.channel.manualPage } }
    val latest = readings.filterNotNull().maxWithOrNull(compareBy<LiveChannelHealth> {
        maxOf(it.checkedAt, it.lastAttemptAt)
    }.thenBy { if (it.status == LiveHealthStatus.ACTIVE) 1 else 0 })
    return when {
        latest?.status == LiveHealthStatus.ACTIVE -> LiveStationStatus.PLAYED
        readings.isNotEmpty() && readings.all { it?.isDefinitiveFailure == true } -> LiveStationStatus.FAILED
        readings.any { it != null } -> LiveStationStatus.UNCERTAIN
        else -> LiveStationStatus.UNTESTED
    }
}

private val verifiedGemRoutes = setOf("gem-series", "gem-series-plus", "gem-river", "gem-rubix")

fun liveStations(sources: List<LiveChannelSource>, health: Map<String, LiveChannelHealth>): List<LiveStation> =
    sources.distinctBy(::liveChannelKey).groupBy { source ->
        val slug = source.channel.id.removePrefix("${source.service.id}-")
        // Explicit identities from both directories, not a fuzzy match on the name.
        if (liveChannelKey(source) in setOf("babaktv:babaktv-moviesphere-lionsgate", "$CURATED_IPTV_PROVIDER:moviesphere")) {
            "station:moviesphere"
        } else if (source.service.id in setOf("parsatv", "babaktv") && slug in verifiedGemRoutes) "gem:$slug"
        else liveChannelKey(source)
    }.map { (id, routes) ->
        LiveStation(id, routes.sortedWith(compareByDescending<LiveChannelSource> {
            healthRank(health[liveChannelKey(it)]?.status)
        }.thenByDescending { providerRank(it.service.id) }))
    }

/**
 * Keeps one provider page for a title that exists in more than one directory.
 * A confirmed active page always wins; otherwise the provider order remains stable.
 */
fun deduplicateLiveChannels(
    sources: List<LiveChannelSource>,
    health: Map<String, LiveChannelHealth>
): List<LiveChannelSource> {
    return sources
        .withIndex()
        .groupBy { (_, source) -> normalizeLiveName(source.channel.name).ifBlank { liveChannelKey(source) } }
        .values
        .map { group ->
            group.maxWithOrNull(
                compareBy<IndexedValue<LiveChannelSource>>(
                    { healthRank(health[liveChannelKey(it.value)]?.status) },
                    { providerRank(it.value.service.id) },
                    { -it.index }
                )
            )!!.value
        }
        .sortedBy { source -> sources.indexOfFirst { it == source } }
}

fun normalizeLiveName(value: String): String = value
    .trim()
    .lowercase()
    .replace('ي', 'ی')
    .replace('ك', 'ک')
    .replace(Regex("[\\s\\u200c\\-_–—:؛،,./]+"), "")

fun isLiveActive(
    source: LiveChannelSource,
    health: Map<String, LiveChannelHealth>
): Boolean = health[liveChannelKey(source)]?.status == LiveHealthStatus.ACTIVE

private fun healthRank(status: LiveHealthStatus?): Int = when (status) {
    LiveHealthStatus.ACTIVE -> 3
    LiveHealthStatus.UNKNOWN, null -> 2
    LiveHealthStatus.INACTIVE -> 1
}

private fun providerRank(id: String): Int = when (id) {
    "parsiflix" -> 3
    "parsatv" -> 2
    CURATED_IPTV_PROVIDER -> 2
    "babaktv" -> 1
    else -> 0
}
