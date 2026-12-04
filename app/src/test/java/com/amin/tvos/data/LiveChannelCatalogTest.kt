package com.amin.tvos.data

import com.amin.tvos.data.model.LiveChannel
import com.amin.tvos.data.model.LiveChannelHealth
import com.amin.tvos.data.model.LiveHealthStatus
import com.amin.tvos.data.model.LiveTvConfig
import com.amin.tvos.data.model.StreamingService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveChannelCatalogTest {

    @Test
    fun namedGemRoutesAreGroupedButSeriesPlusIsSeparate() {
        val parsa = source("parsatv", "GEM Series", "parsatv-gem-series")
        val babak = source("babaktv", "GEM-Series", "babaktv-gem-series")
        val plus = source("babaktv", "GEM Series Plus", "babaktv-gem-series-plus")
        val unknown = source("other", "GEM Series", "other-gem-series")
        val known = mapOf(liveChannelKey(babak) to LiveChannelHealth(LiveHealthStatus.ACTIVE, 1L))

        val stations = liveStations(listOf(parsa, plus, babak, unknown), known)

        assertEquals(3, stations.size)
        assertEquals(babak, stations.first().primary)
        assertEquals(parsa, stations.first().alternate)
        assertNull(stations[1].alternate)
        assertNull(stations[2].alternate)
        assertEquals(parsa, liveStations(listOf(babak, parsa), emptyMap()).single().primary)
    }

    @Test
    fun guideOrdersNationalNetworksAndDoesNotTreatForeignLanguageAsIranian() {
        val one = source("parsatv", "Shabake 1", "parsatv-shabake-1")
        val sports = source("parsatv", "Shabake Varzesh", "parsatv-shabake-varzesh")
        val english = source("parsatv", "iFilm English", "parsatv-ifilm-english").let {
            it.copy(channel = it.channel.copy(category = "irib", languageCode = "en"))
        }
        val stations = liveStations(listOf(sports, one, english), emptyMap())
        val iranian = stations.filter { liveChannelMatchesScope(it.primary, LiveChannelScope.IRAN_FA) }

        assertEquals(listOf(one, sports), liveChannelSections(iranian, LiveChannelScope.IRAN_FA)
            .single().stations.map { it.primary })
        assertEquals("شبکه یک", localizedLiveName(one))
        assertTrue(liveChannelMatchesScope(english, LiveChannelScope.ENGLISH))
        assertFalse(liveChannelMatchesScope(english, LiveChannelScope.IRAN_FA))
        assertFalse(liveChannelMatchesScope(english, LiveChannelScope.DUTCH))
    }

    @Test
    fun englishNewsShowsUsFirstAndDutchIsKeptSeparate() {
        fun tagged(provider: String, label: String, lang: String, country: String, category: String) =
            source(provider, label, label).let {
                it.copy(channel = it.channel.copy(languageCode = lang, countryCode = country, category = category))
            }
        val us = tagged("cbs", "CBS", "en", "US", "news")
        val uk = tagged("bbc", "BBC", "en", "GB", "news")
        val dutch = tagged("npo", "NPO 1", "nl", "NL", "world_general")
        val stations = liveStations(listOf(uk, dutch, us), emptyMap())
        val english = stations.filter { liveChannelMatchesScope(it.primary, LiveChannelScope.ENGLISH) }

        assertEquals(listOf(us, uk), liveChannelSections(english, LiveChannelScope.ENGLISH)
            .single().stations.map { it.primary })
        assertEquals(listOf(dutch), stations.map { it.primary }.filter {
            liveChannelMatchesScope(it, LiveChannelScope.DUTCH)
        })
    }

    @Test
    fun activeDuplicateWinsOverAnUnverifiedCopy() {
        val sources = listOf(
            source("parsatv", "GEM River", "parsa-river"),
            source("parsiflix", "GEM River", "flx-river")
        )
        val health = mapOf(
            liveChannelKey(sources[0]) to LiveChannelHealth(LiveHealthStatus.UNKNOWN, 1L),
            liveChannelKey(sources[1]) to LiveChannelHealth(LiveHealthStatus.ACTIVE, 1L)
        )

        val result = deduplicateLiveChannels(sources, health)

        assertEquals("parsiflix", result.single().service.id)
        assertTrue(isLiveActive(result.single(), health))
    }

    @Test
    fun equalActiveDuplicatesPreferParsiFlixThenParsaTv() {
        val sources = listOf(
            source("babaktv", "GEM Series", "babak-series"),
            source("parsatv", "GEM Series", "parsa-series"),
            source("parsiflix", "GEM Series", "flx-series")
        )
        val health = sources.associate { liveChannelKey(it) to LiveChannelHealth(LiveHealthStatus.ACTIVE, 1L) }

        assertEquals("parsiflix", deduplicateLiveChannels(sources, health).single().service.id)
    }

    @Test
    fun activeBabakWinsOverInactiveParsaTvDuplicate() {
        val sources = listOf(
            source("parsatv", "GEM Series", "parsa-series"),
            source("babaktv", "GEM Series", "babak-series")
        )
        val health = mapOf(
            liveChannelKey(sources[0]) to LiveChannelHealth(LiveHealthStatus.INACTIVE, 1L),
            liveChannelKey(sources[1]) to LiveChannelHealth(LiveHealthStatus.ACTIVE, 1L)
        )

        val result = deduplicateLiveChannels(sources, health)

        assertEquals("babaktv", result.single().service.id)
        assertTrue(isLiveActive(result.single(), health))
    }

    @Test
    fun namesWithDifferentSeparatorsAreRecognisedAsDuplicates() {
        val sources = listOf(
            source("parsatv", "GEM-Series", "series-a"),
            source("parsiflix", "gem series", "series-b")
        )

        assertEquals(1, deduplicateLiveChannels(sources, emptyMap()).size)
    }

    private fun source(serviceId: String, name: String, channelId: String) = LiveChannelSource(
        service = StreamingService(
            id = serviceId,
            name = serviceId,
            url = "https://example.test",
            liveTv = LiveTvConfig()
        ),
        channel = LiveChannel(
            id = channelId,
            name = name,
            path = "/channel/$channelId",
            logoUrl = ""
        )
    )
}
