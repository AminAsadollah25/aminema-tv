package com.amin.tvos.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class PreferDubbedSourceTest {
    private fun variant(provider: String, url: String, dub: Boolean) = SourceVariant(
        providerId = provider,
        providerName = provider,
        item = CatalogItem(title = "Proxies", kind = CatalogKind.MOVIE, contentUrl = url,
            serviceId = provider, hasPersianDub = dub)
    )
    private val subbed = variant("filmrooz", "https://a.example/post/film/2/proxies/", dub = false)
    private val dubbed = variant("mymoviz", "https://b.example/movies/6/proxies", dub = true)
    private val item = SpotlightItem(title = "Proxies", kind = CatalogKind.MOVIE,
        contentUrl = subbed.item.contentUrl, serviceId = "filmrooz",
        sourceVariants = listOf(subbed, dubbed))

    @Test fun aDubbedCopyOnAnotherSourceBecomesTheDefault() {
        val chosen = item.preferDubbedSource { true }
        assertEquals("mymoviz", chosen.serviceId)
        assertEquals(dubbed.item.contentUrl, chosen.contentUrl)
        assertEquals(true, chosen.directPlay)
    }

    @Test fun resumingOrAnUnplayableProviderKeepsTheChosenSource() {
        assertEquals("filmrooz", item.copy(resumePosition = 90_000L).preferDubbedSource { true }.serviceId)
        assertEquals("filmrooz", item.copy(primaryAction = SpotlightAction.CONTINUE).preferDubbedSource { true }.serviceId)
        assertEquals("filmrooz", item.preferDubbedSource { null }.serviceId)
        val bothDubbed = item.copy(sourceVariants = listOf(subbed.copy(item = subbed.item.copy(hasPersianDub = true)), dubbed))
        assertEquals("filmrooz", bothDubbed.preferDubbedSource { true }.serviceId)
    }

    @Test fun whenBothSourcesAreDubbedFilmRoozIsTheDefault() {
        val filmRoozDubbed = subbed.copy(item = subbed.item.copy(hasPersianDub = true))
        val openedOnMyMoviz = item.copy(contentUrl = dubbed.item.contentUrl, serviceId = "mymoviz",
            sourceVariants = listOf(dubbed, filmRoozDubbed))
        val chosen = openedOnMyMoviz.preferDubbedSource { false }
        assertEquals("filmrooz", chosen.serviceId)
        assertEquals(filmRoozDubbed.item.contentUrl, chosen.contentUrl)
    }

    @Test fun infoComesFromFilmRoozWhileTheDubbedCopyPlays() {
        val fr = TitleMetadata(contentUrl = "https://sean.robert-redford.net/post/film/1/x/",
            summary = "FilmRooz summary", rating = "6.2",
            directors = listOf(PersonRef("Kogonada", profileUrl = "https://sean.robert-redford.net/archive/person/9/kogonada/")))
        val playingMyMoviz = item.copy(serviceId = "mymoviz", summary = "MyMoviz summary", rating = "6.6",
            runtime = "116", cast = listOf(PersonRef("Jenna Ortega")), directors = listOf(PersonRef("Someone")))
        val shown = playingMyMoviz.withFilmRoozInfo(fr)
        assertEquals("FilmRooz summary", shown.summary)
        assertEquals("6.2", shown.rating)
        assertEquals("Kogonada", shown.directors.single().name)
        // FilmRooz has no cast or runtime here, so MyMoviz's own fill the gap.
        assertEquals("Jenna Ortega", shown.cast.single().name)
        assertEquals("116", shown.runtime)
        // Playback is untouched by the info rule.
        assertEquals(playingMyMoviz.contentUrl, shown.contentUrl)
        assertEquals("mymoviz", shown.serviceId)
        assertEquals(playingMyMoviz, playingMyMoviz.withFilmRoozInfo(null))
    }
}
