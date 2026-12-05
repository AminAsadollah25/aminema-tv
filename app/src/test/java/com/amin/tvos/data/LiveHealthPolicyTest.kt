package com.amin.tvos.data

import com.amin.tvos.data.model.LiveChannel
import com.amin.tvos.data.model.LiveChannelHealth
import com.amin.tvos.data.model.LiveHealthStatus
import com.amin.tvos.data.model.StreamingService
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.net.URI

class LiveHealthPolicyTest {
    @Test fun timeoutWithoutPreviousSuccessIsUnknown() {
        val result = reconcileLiveHealth(null, LiveHealthStatus.UNKNOWN, 100L)
        assertEquals(LiveHealthStatus.UNKNOWN, result.status)
        assertEquals(100L, result.lastAttemptAt)
    }

    @Test fun unsuccessfulObservationIsNotProofOfOutage() {
        assertEquals(LiveHealthStatus.UNKNOWN,
            reconcileLiveHealth(null, LiveHealthStatus.INACTIVE, 100L).status)
    }

    @Test fun timeoutTurnsLastResultUnknownButPreservesTheHistoricalTimestamp() {
        val previous = LiveChannelHealth(LiveHealthStatus.ACTIVE, 100L)
        val next = reconcileLiveHealth(previous, LiveHealthStatus.UNKNOWN, 200L)
        assertEquals(LiveHealthStatus.UNKNOWN, next.status)
        assertEquals(100L, next.checkedAt)
        assertEquals(200L, next.lastAttemptAt)
    }

    @Test fun actualPlaybackRehabilitatesAnOldInactiveRecord() {
        val next = reconcileLiveHealth(LiveChannelHealth(LiveHealthStatus.INACTIVE, 1L),
            LiveHealthStatus.ACTIVE, 200L)
        assertEquals(LiveChannelHealth(LiveHealthStatus.ACTIVE, 200L, 200L), next)
    }

    @Test fun legacyTimeoutRecordIsReinterpretedWithoutDeletingIt() {
        val old = Json.decodeFromString<LiveChannelHealth>("""{"status":"INACTIVE","checkedAt":123}""")
        val next = normalizeStoredLiveHealth(old)
        assertEquals(LiveHealthStatus.UNKNOWN, next.status)
        assertEquals(123L, next.checkedAt)
    }

    @Test fun legacySuccessRemainsUnchanged() {
        val old = LiveChannelHealth(LiveHealthStatus.ACTIVE, 123L)
        assertEquals(old, normalizeStoredLiveHealth(old))
    }

    @Test fun explicitFailurePersistsAndAConfirmedStreamCanRecover() {
        val success = LiveChannelHealth(LiveHealthStatus.ACTIVE, 100L, 100L)
        val failure = reconcileLiveHealth(success, LiveHealthStatus.INACTIVE, 200L, definitiveFailure = true)
        assertTrue(failure.isDefinitiveFailure)
        assertEquals(200L, failure.checkedAt)
        assertEquals(failure, normalizeStoredLiveHealth(
            Json.decodeFromString<LiveChannelHealth>(Json.encodeToString(failure))
        ))
        assertEquals(LiveChannelHealth(LiveHealthStatus.UNKNOWN, 200L, 250L),
            reconcileLiveHealth(failure, LiveHealthStatus.UNKNOWN, 250L))
        assertEquals(LiveChannelHealth(LiveHealthStatus.ACTIVE, 300L, 300L),
            reconcileLiveHealth(failure, LiveHealthStatus.ACTIVE, 300L))
    }

    @Test fun redirectsAndTemporaryOrAccessErrorsAreNotDefinitiveFailures() {
        val page = "https://example.test/channel"
        assertTrue(isDefinitiveLivePageFailure(404, page, page))
        assertTrue(isDefinitiveLivePageFailure(410, page, page))
        assertFalse(isDefinitiveLivePageFailure(404, "https://example.test/embed", page))
        listOf(401, 403, 429, 500, 503).forEach {
            assertFalse(isDefinitiveLivePageFailure(it, page, page))
        }
    }

    @Test fun stationIsRedOnlyWhenEveryRouteHasExplicitlyFailed() {
        fun source(provider: String, manual: Boolean = false) = LiveChannelSource(
            StreamingService(id = provider, name = provider, url = "https://example.test"),
            LiveChannel(id = "news", name = "News", path = "/news", logoUrl = "", manualPage = manual)
        )
        val first = source("first")
        val second = source("second")
        val station = LiveStation("news", listOf(first, second))
        val failed = LiveChannelHealth(LiveHealthStatus.INACTIVE, 100L, 100L, definitiveFailure = true)
        val success = LiveChannelHealth(LiveHealthStatus.ACTIVE, 100L)
        assertEquals(LiveStationStatus.UNTESTED, liveStationStatus(station, emptyMap()))
        assertEquals(LiveStationStatus.UNCERTAIN, liveStationStatus(station, mapOf(liveChannelKey(first) to failed)))
        assertEquals(LiveStationStatus.PLAYED, liveStationStatus(station,
            mapOf(liveChannelKey(first) to failed, liveChannelKey(second) to success)))
        assertEquals(LiveStationStatus.FAILED, liveStationStatus(station,
            mapOf(liveChannelKey(first) to failed, liveChannelKey(second) to failed)))
        assertEquals(LiveStationStatus.UNCERTAIN, liveStationStatus(station,
            mapOf(liveChannelKey(first) to success, liveChannelKey(second) to failed.copy(lastAttemptAt = 300L))))
        val official = source("official", manual = true)
        assertEquals(LiveStationStatus.UNTESTED,
            liveStationStatus(LiveStation("official", listOf(official)), mapOf(liveChannelKey(official) to success)))
    }

    @Test fun publicFixtureRoutesAreHttpsAndCanShareStableStationId() {
        val public = LiveChannelSource(
            StreamingService(id = CURATED_IPTV_PROVIDER, name = "Public", url = "https://example.test"),
            LiveChannel(id = "moviesphere", name = "MovieSphere", path = "/video.m3u8", logoUrl = "",
                publicHls = true, category = "movies", languageCode = "en")
        )
        val legacy = LiveChannelSource(
            public.service.copy(id = "babaktv"),
            public.channel.copy(id = "babaktv-moviesphere-lionsgate", publicHls = false)
        )
        assertTrue(isCuratedPublicLiveRoute(public, URI("https://example.test/video.m3u8")))
        assertFalse(isCuratedPublicLiveRoute(public, URI("http://example.test/video.m3u8")))
        assertFalse(isCuratedPublicLiveRoute(public, URI("https://app@example.test/video.m3u8")))
        assertFalse(isCuratedPublicLiveRoute(legacy, URI("https://example.test/video.m3u8")))
        assertEquals(2, liveStations(listOf(public, legacy), emptyMap()).single().routes.size)
    }

    @Test fun addedAttemptTimestampRoundTrips() {
        val value = LiveChannelHealth(LiveHealthStatus.ACTIVE, 100L, 200L)
        assertEquals(value, Json.decodeFromString<LiveChannelHealth>(Json.encodeToString(value)))
    }

    @Test fun freshnessUsesLatestAttemptWithoutFabricatingNewSuccess() {
        val value = LiveChannelHealth(LiveHealthStatus.ACTIVE, 1L, 2_000_000L)
        assertTrue(liveHealthIsFresh(value, 2_000_100L))
        assertFalse(liveHealthIsFresh(value, 3_800_000L))
        assertFalse(liveHealthIsFresh(value, 1_999_999L))
        assertFalse(liveHealthIsFresh(null, 100L))
    }

    @Test fun threeInconclusiveChecksPauseTheScan() {
        val guard = LiveScanFailureGuard()
        assertFalse(guard.shouldPause(LiveHealthStatus.UNKNOWN))
        assertFalse(guard.shouldPause(LiveHealthStatus.UNKNOWN))
        assertTrue(guard.shouldPause(LiveHealthStatus.UNKNOWN))
    }

    @Test fun confirmedPlaybackResetsTheFailureStreak() {
        val guard = LiveScanFailureGuard()
        repeat(2) { assertFalse(guard.shouldPause(LiveHealthStatus.UNKNOWN)) }
        assertFalse(guard.shouldPause(LiveHealthStatus.ACTIVE))
        repeat(2) { assertFalse(guard.shouldPause(LiveHealthStatus.UNKNOWN)) }
        assertTrue(guard.shouldPause(LiveHealthStatus.UNKNOWN))
    }

    @Test fun firstChecksSampleProvidersWithoutLosingOrDuplicatingChannels() {
        fun source(provider: String, id: String) = LiveChannelSource(
            StreamingService(id = provider, name = provider, url = "https://example.test"),
            LiveChannel(id = id, name = id, path = "/$id", logoUrl = "")
        )
        val sources = listOf(source("a", "1"), source("a", "2"), source("a", "3"),
            source("b", "1"), source("b", "2"), source("c", "1"))
        val ordered = interleaveLiveSources(sources)
        assertEquals(listOf("a:1", "b:1", "c:1", "a:2", "b:2", "a:3"), ordered.map(::liveChannelKey))
        assertEquals(sources.toSet(), ordered.toSet())
        assertTrue(interleaveLiveSources(emptyList()).isEmpty())
    }
}
