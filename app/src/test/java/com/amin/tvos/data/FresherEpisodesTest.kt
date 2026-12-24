package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.Episode
import com.amin.tvos.data.model.Season
import com.amin.tvos.data.model.SeriesEdition
import com.amin.tvos.data.model.SourceVariant
import com.amin.tvos.data.model.SpotlightItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class FresherEpisodesTest {
    private val page = "https://farsiland.com/tvshows/taxi/"
    private val farsi = SourceVariant("farsiland", "FarsiLand",
        CatalogItem(title = "تاکسی", kind = CatalogKind.SERIES, contentUrl = page, serviceId = "farsiland"))

    private fun season(name: String, count: Int, id: String = "1", soon: Int = 0) = Season(id, name, (1..count).map {
        Episode("$it", "قسمت $it", "$name-$it", it != soon, false)
    })
    private fun list(vararg seasons: Season) = listOf(SeriesEdition("default", "", "", "", true, seasons.toList()))
    private fun merge(ours: List<SeriesEdition>, theirs: List<SeriesEdition>) = FresherEpisodes.merge(ours, theirs, farsi)

    @Test fun onlyTheNewerEpisodeIsAddedAndItPlaysFromTheSecondSite() {
        val episodes = merge(list(season("فصل اول", 11)), list(season("فصل 1", 12))).single().seasons.single().episodes
        assertEquals(12, episodes.size)
        assertEquals("", episodes[10].sourceId)
        val item = SpotlightItem(title = "تاکسی", kind = CatalogKind.SERIES, contentUrl = "https://app.parsiflix.com/medias/series/393", serviceId = "parsiflix")
        assertEquals(item, item.sourceOf(episodes[10]))
        assertEquals("farsiland" to page, item.sourceOf(episodes[11]).let { it.serviceId to it.contentUrl })
    }

    @Test fun nothingChangesWhenTheMainSiteIsUpToDateOrTheEpisodeIsNotOutYet() {
        val ours = list(season("فصل اول", 9))
        assertSame(ours, merge(ours, list(season("فصل 1", 9))))
        assertSame(ours, merge(ours, list(season("فصل 1", 8))))
        assertSame(ours, merge(ours, list(season("فصل 1", 10, soon = 10))))
        assertSame(ours, merge(ours, emptyList()))
    }

    @Test fun aNewSeasonIsAddedButDifferentlySplitListsAreLeftAlone() {
        val ours = list(season("فصل اول", 10))
        assertEquals(listOf("1", "farsiland-2"),
            merge(ours, list(season("فصل 1", 10), season("فصل 2", 3, "2"))).single().seasons.map { it.id })
        // One long season here, two short ones there; and the other way round.
        val long = list(season("فصل اول", 30))
        assertSame(long, merge(long, list(season("فصل 1", 15), season("فصل 2", 15, "2"))))
        val split = list(season("فصل اول", 15), season("فصل دوم", 15, "2"))
        assertSame(split, merge(split, list(season("فصل 1", 30))))
    }

    @Test fun seasonNamesAreReadAsNumbers() {
        assertEquals(1, FresherEpisodes.seasonNumber("فصل اول"))
        assertEquals(2, FresherEpisodes.seasonNumber("فصل ۲"))
        assertNull(FresherEpisodes.seasonNumber("ویژه"))
        val unclear = list(season("ویژه", 3), season("فصل اول", 3, "2"))
        assertSame(unclear, merge(unclear, list(season("فصل 1", 5))))
    }

    @Test fun onlyASeriesPlayingFromParsiFlixAsksTheSecondSite() {
        val item = SpotlightItem(title = "تاکسی", kind = CatalogKind.SERIES, contentUrl = "x", serviceId = "parsiflix", sourceVariants = listOf(farsi))
        assertSame(farsi, FresherEpisodes.secondSource(item))
        assertNull(FresherEpisodes.secondSource(item.copy(serviceId = "farsiland")))
        assertNull(FresherEpisodes.secondSource(item.copy(sourceVariants = emptyList())))
    }
}
