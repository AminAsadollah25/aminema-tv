package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.CatalogSection
import com.amin.tvos.data.model.SpotlightItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.io.File

class IranianSecondSourceTest {
    private fun parsi(id: String, title: String, year: String = "") = SpotlightItem(title = title, kind = CatalogKind.SERIES,
        contentUrl = "https://app.parsiflix.com/medias/series/$id", serviceId = "parsiflix", year = year)
    private fun farsi(slug: String, title: String, year: String = "") = CatalogItem(title = title, kind = CatalogKind.SERIES,
        contentUrl = "https://farsiland.com/tvshows/$slug/", serviceId = "farsiland", year = year)
    private fun lists(vararg items: CatalogItem) = listOf(CatalogSection("farsiland", series = items.toList()))
    private fun second(item: SpotlightItem, sections: List<CatalogSection>) =
        FresherEpisodes.secondSource(IranianSecondSource.attach(item, sections, mapOf("farsiland" to "FarsiLand")))

    @Test fun aCheckedPairWorksEvenWhenTheOtherPageIsNotCached() {
        val found = second(parsi("179", "وحشی"), emptyList())!!
        assertEquals("https://farsiland.com/tvshows/vahshi/", found.item.contentUrl)
        assertEquals("FarsiLand", found.providerName)
        val cached = farsi("vahshi", "وحشی", "2025").copy(posterUrl = "https://farsiland.com/p.jpg")
        assertEquals(cached, second(parsi("179", "وحشی"), lists(cached))!!.item)
    }

    @Test fun aNewSeriesNeedsTheSameNameAndYearAndOnlyOneCandidate() {
        val item = parsi("9999", "سریال تازه", "2026")
        assertNotNull(second(item, lists(farsi("new", "سریال تازه", "2026"))))
        assertNull(second(item, lists(farsi("new", "سریال تازه", "2019"))))
        assertNull(second(item, lists(farsi("new", "سریال تازه"))))
        assertNull(second(parsi("9999", "سریال تازه"), lists(farsi("new", "سریال تازه", "2026"))))
        assertNull(second(item, lists(farsi("a", "سریال تازه", "2026"), farsi("b", "سریال تازه", "2026"))))
    }

    @Test fun theNewCopyOfAPairedNameDoesNotTakeTheOldPage() {
        assertNull(second(parsi("9999", "وحشی", "2026"), lists(farsi("vahshi", "وحشی", "2025"))))
    }

    @Test fun theMainPageOfAFarsiLandSeriesIsFoundTheSameWay() {
        val vahshi = CatalogItem(title = "وحشی", kind = CatalogKind.SERIES,
            contentUrl = "https://app.parsiflix.com/medias/series/179", serviceId = "parsiflix")
        val fresh = CatalogItem(title = "سریال تازه", kind = CatalogKind.SERIES,
            contentUrl = "https://app.parsiflix.com/medias/series/9999", serviceId = "parsiflix", year = "2026")
        val second = farsi("new", "سریال تازه", "2026")
        val sections = lists(second, farsi("vahshi", "وحشی", "2025")) + CatalogSection("parsiflix", series = listOf(fresh, vahshi))
        assertEquals(vahshi, IranianSecondSource.mainPage(farsi("vahshi", "وحشی", "2025"), sections))
        assertEquals(fresh, IranianSecondSource.mainPage(second, sections))
        assertNull(IranianSecondSource.mainPage(farsi("other", "سریال تازه", "2010"), sections))
        assertNull(IranianSecondSource.mainPage(vahshi, sections))
    }

    @Test fun moviesAndOtherSitesAreLeftAlone() {
        val movie = parsi("179", "وحشی").copy(kind = CatalogKind.MOVIE)
        assertSame(movie, IranianSecondSource.attach(movie, emptyList(), emptyMap()))
        val other = parsi("179", "وحشی").copy(serviceId = "filmrooz")
        assertSame(other, IranianSecondSource.attach(other, emptyList(), emptyMap()))
    }

    @Test fun everyParsiFlixSeriesIsPairedAtMostOnce() {
        val source = listOf("src/main/java", "app/src/main/java").map { File(it, "com/amin/tvos/data/IranianVerifiedPairs.kt") }
            .first { it.exists() }.readText().substringAfter("val series = mapOf(").substringBefore("val movies")
        val pairs = Regex("\"([^\"]+)\" to \"(\\d+)\"").findAll(source).map { it.groupValues[1] to it.groupValues[2] }.toList()
        assertEquals(pairs.size, pairs.map { it.first }.distinct().size)
        assertEquals(pairs.size, pairs.map { it.second }.distinct().size)
    }

    @Test fun farsiLandSeriesGetTheirPersianNameAndKeepTheOldOneForSearch() {
        val item = FarsiLandNames.localize(farsi("dore-amir", "Dore Amir"))
        assertEquals("دور امیر" to "Dore Amir", item.title to item.sourceTitle)
        assertEquals("2025", FarsiLandNames.localize(farsi("vahshi", "Vahshi")).year)
        val done = farsi("vahshi", "وحشی", "2025")
        assertSame(done, FarsiLandNames.localize(done))
        val unknown = farsi("not-in-the-table", "Something")
        assertSame(unknown, FarsiLandNames.localize(unknown))
        assertNull(FarsiLandNames.of("https://example.test/tvshows/vahshi/"))
        assertEquals("کوچه مروارید", FarsiLandNames.of(
            "https://farsiland.com/tvshows/%DA%A9%D9%88%DA%86%D9%87-%D9%85%D8%B1%D9%88%D8%A7%D8%B1%DB%8C%D8%AF/")?.title)
    }
}
