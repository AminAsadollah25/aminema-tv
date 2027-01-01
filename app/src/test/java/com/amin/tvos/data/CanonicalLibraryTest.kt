package com.amin.tvos.data

import com.amin.tvos.data.model.CanonicalMatchConfidence
import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.PersonRef
import com.amin.tvos.data.model.SearchResult
import com.amin.tvos.data.model.TitleMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CanonicalLibraryTest {
    @Test
    fun classicMyMovizEpisodesRemainSeriesAfterPlayback() {
        for (page in listOf("tvshows/123/east-of-eden", "watch/123/1/2")) {
            assertEquals(CatalogKind.SERIES, com.amin.tvos.data.model.catalogKindFromUrl("https://mymoviz.co/$page"))
        }
        assertEquals(null, com.amin.tvos.data.model.catalogKindFromUrl("https://mymoviz.co/watch/123"))
    }

    @Test
    fun eastOfEdenCombinesFreshDubWithCachedPageWithoutMixingRemakes() {
        val original = SearchResult("East of Eden", CatalogKind.SERIES,
            "https://example.org/post/series/eden", "", "filmrooz", "2026", hasPersianSubtitle = true)
        val cached = original.copy(serviceId = "mymoviz", contentUrl = "https://example.com/eden",
            title = "East of Eden (دوبله فارسی)", year = "", hasPersianSubtitle = false)
        val fresh = cached.copy(year = "۲۰۲۶", hasPersianDub = true)
        val movie = original.copy(kind = CatalogKind.MOVIE, year = "1955", contentUrl = "https://example.org/movie")
        val older = original.copy(year = "1981", contentUrl = "https://example.org/older")
        for (hits in listOf(listOf(original, cached, fresh), listOf(fresh, original, cached))) {
            val cards = CanonicalLibrary.fromSearchResults(hits + movie + older)
            assertEquals(3, cards.size)
            val card = cards.single { it.variants.size == 2 }
            assertEquals("mymoviz", card.representative.serviceId)
            assertTrue(card.representative.hasPersianDub && card.representative.hasPersianSubtitle)
            assertEquals(listOf("mymoviz"), card.variants.filter { it.item.hasPersianDub }.map { it.providerId })
        }
    }


    @Test
    fun persianSpacingAndArabicLettersNormalizeToOneIdentity() {
        assertEquals(
            CanonicalText.normalizeTitle("لیسانسه‌ها"),
            CanonicalText.normalizeTitle("ليسانسه ها")
        )
    }

    @Test
    fun punctuationAndSpacingDoNotBreakLatinSearchIdentity() {
        assertEquals(
            CanonicalText.normalizeTitle("Spider-Man"),
            CanonicalText.normalizeTitle("spiderman")
        )
        assertEquals(
            CanonicalText.normalizeTitle("Minions & Monsters"),
            CanonicalText.normalizeTitle("Minions And Monsters")
        )
    }

    @Test
    fun visibleTrailingYearIsSeparatedFromSearchTitle() {
        assertEquals("لیسانسه ها", CanonicalText.displayTitle("لیسانسه ها (2016)"))
        assertEquals("2016", CanonicalText.extractYear("لیسانسه ها (۲۰۱۶)"))
    }

    @Test
    fun titleNumberWithoutYearBracketsIsNotRemoved() {
        assertEquals("Blade Runner 2049", CanonicalText.displayTitle("Blade Runner 2049"))
        assertEquals("", CanonicalText.extractYear("Blade Runner 2049"))
    }

    @Test
    fun exactImdbAndKindMergeAcrossProviders() {
        val first = item("A Title", "https://one.test/title/1", "one")
        val second = item("عنوان دیگر", "https://two.test/title/8", "two")
        val metadata = mapOf(
            first.contentUrl to TitleMetadata(first.contentUrl, imdbId = "tt1234567"),
            second.contentUrl to TitleMetadata(second.contentUrl, imdbId = "tt1234567")
        )

        val result = CanonicalLibrary.canonicalize(listOf(first, second), metadata)

        assertEquals(1, result.size)
        assertEquals(2, result.single().variants.size)
        assertEquals(CanonicalMatchConfidence.IMDb, result.single().matchConfidence)
    }

    @Test
    fun titleOnlyNeverAutoMerges() {
        val first = item("The Office", "https://one.test/title/1", "one")
        val second = item("The Office", "https://two.test/title/2", "two")

        val result = CanonicalLibrary.canonicalize(listOf(first, second))

        assertEquals(2, result.size)
        assertNotEquals(result[0].canonicalId, result[1].canonicalId)
    }

    @Test
    fun exactSeriesTitleMergesWhenOneSearchResultOmitsYearButOtherHasImdb() {
        val filmRooz = SearchResult(
            title = "Silo",
            kind = CatalogKind.SERIES,
            contentUrl = "https://film.test/post/series/1/silo/",
            posterUrl = "https://images.test/filmrooz.webp",
            serviceId = "filmrooz"
        )
        val myMoviz = SearchResult(
            title = "Silo",
            kind = CatalogKind.SERIES,
            contentUrl = "https://movie.test/tvshows/20197/silo-2023",
            posterUrl = "https://images.test/mymoviz.webp",
            serviceId = "mymoviz",
            year = "2023",
            imdbId = "tt14688458",
            hasPersianDub = true
        )

        val result = CanonicalLibrary.fromSearchResults(listOf(filmRooz, myMoviz))

        assertEquals(1, result.size)
        assertEquals(2, result.single().variants.size)
        assertEquals(CanonicalMatchConfidence.TITLE_KIND_PUBLIC_ID, result.single().matchConfidence)
        assertEquals("mymoviz", result.single().representative.serviceId)
    }

    @Test
    fun dubbedSeriesBeatsUndubbedSeriesAtCanonicalSelection() {
        val original = item(
            "Silo", "https://film.test/post/series/1/silo/", "filmrooz",
            year = "2023"
        ).copy(kind = CatalogKind.SERIES)
        val dubbed = item(
            "Silo", "https://movie.test/tvshows/20197/silo-2023", "mymoviz",
            year = "2023"
        ).copy(kind = CatalogKind.SERIES, hasPersianDub = true)

        val result = CanonicalLibrary.canonicalize(listOf(original, dubbed))

        assertEquals("mymoviz", result.single().representative.serviceId)
        assertTrue(result.single().representative.hasPersianDub)
        val preferred = CanonicalLibrary.mergeLatest(
            listOf(listOf(dubbed), listOf(original)), preferFilmRooz = true
        ).single()
        assertEquals("filmrooz", preferred.representative.serviceId)
        assertEquals(setOf("filmrooz", "mymoviz"), preferred.variants.map { it.providerId }.toSet())
    }

    @Test
    fun conflictingYearsStaySeparateEvenWhenTitlesMatch() {
        val first = item("Same Name", "https://one.test/title/1", "one", year = "2019")
        val second = item("Same Name", "https://two.test/title/2", "two", year = "2024")

        assertEquals(2, CanonicalLibrary.canonicalize(listOf(first, second)).size)
    }

    @Test
    fun oneYearReleaseDriftDoesNotDuplicateAnExactCrossProviderTitle() {
        val filmRooz = movie(
            "Our Hero, Balthazar (2025)",
            "https://film.test/post/film/1/our-hero-balthazar/",
            "filmrooz",
            "",
            year = "2025"
        )
        val myMoviz = movie(
            "Our Hero Balthazar",
            "https://movie.test/_modern/title/2/our-hero-balthazar-2026",
            "mymoviz",
            "",
            year = "2026"
        )

        val result = CanonicalLibrary.canonicalize(listOf(filmRooz, myMoviz))

        assertEquals(1, result.size)
        assertEquals(CanonicalMatchConfidence.TITLE_YEAR_DRIFT, result.single().matchConfidence)
    }

    @Test
    fun clearSubtitleAliasDoesNotDuplicateYoungWashington() {
        val filmRooz = movie(
            "Young Washington: A Founder's Story (2026)",
            "https://film.test/post/film/1/young-washington/",
            "filmrooz",
            "",
            year = "2026"
        )
        val myMoviz = movie(
            "Young Washington",
            "https://movie.test/_modern/title/2/young-washington-2026",
            "mymoviz",
            "",
            year = "2026"
        )

        val result = CanonicalLibrary.canonicalize(listOf(filmRooz, myMoviz))

        assertEquals(1, result.size)
        assertEquals(CanonicalMatchConfidence.TITLE_ALIAS_YEAR, result.single().matchConfidence)
    }

    @Test
    fun titleAliasWithDifferentYearsStillStaysSeparateWhenDriftIsLarge() {
        val first = movie(
            "Young Washington: A Founder's Story",
            "https://one.test/title/1",
            "one",
            "",
            year = "2010"
        )
        val second = movie(
            "Young Washington",
            "https://two.test/title/2",
            "two",
            "",
            year = "2024"
        )

        assertEquals(2, CanonicalLibrary.canonicalize(listOf(first, second)).size)
    }

    @Test
    fun sameProviderPagesDoNotMergeFromTitleAndYearAlone() {
        val first = item("Same Name", "https://one.test/title/1", "one", year = "2024")
        val second = item("Same Name", "https://one.test/title/2", "one", year = "2024")

        assertEquals(2, CanonicalLibrary.canonicalize(listOf(first, second)).size)
    }

    @Test
    fun verifiedLicenseesExampleMergesByTitleKindAndCredits() {
        val parsiUrl = "https://app.parsiflix.com/medias/series/338"
        val filmRoozUrl = "https://sean.robert-redford.net/post/series/56308/لیسانسه-ها"
        val searchResults = listOf(
            SearchResult(
                title = "لیسانسه ها",
                kind = CatalogKind.SERIES,
                contentUrl = parsiUrl,
                posterUrl = "https://images.test/parsi.webp",
                serviceId = "parsiflix"
            ),
            SearchResult(
                title = "لیسانسه ها (2016)",
                kind = CatalogKind.SERIES,
                contentUrl = filmRoozUrl,
                posterUrl = "https://images.test/filmrooz.webp",
                serviceId = "filmrooz"
            )
        )
        val metadata = mapOf(
            parsiUrl to TitleMetadata(
                contentUrl = parsiUrl,
                directors = listOf(PersonRef("سروش صحت")),
                cast = listOf(PersonRef("هوتن شکیبا"), PersonRef("امیر کاظمی")),
                imdbId = "tt9191330"
            ),
            filmRoozUrl to TitleMetadata(
                contentUrl = filmRoozUrl,
                year = "2016",
                directors = listOf(PersonRef("سروش صحت")),
                cast = listOf(PersonRef("هوتن شکیبا"), PersonRef("امیر کاظمی"))
            )
        )

        val result = CanonicalLibrary.fromSearchResults(
            searchResults,
            metadata,
            mapOf("parsiflix" to "فیلم ایرانی", "filmrooz" to "فیلم خارجی")
        )

        assertEquals(1, result.size)
        assertEquals(2, result.single().variants.size)
        assertEquals("tt9191330", result.single().imdbId)
        assertEquals("2016", result.single().year)
        assertEquals(
            CanonicalMatchConfidence.TITLE_CREDITS_KIND,
            result.single().matchConfidence
        )
        assertTrue(result.single().canonicalId.startsWith("aminema:"))
    }

    @Test
    fun latestMergeInterleavesProvidersAndRemovesVerifiedDuplicate() {
        val filmRooz = listOf(
            movie("Shared", "https://film.test/post/film/1/", "filmrooz", "tt1000001"),
            movie("Film only", "https://film.test/post/film/2/", "filmrooz", "tt1000002")
        )
        val myMoviz = listOf(
            movie("Shared title", "https://movie.test/_modern/title/9/shared/", "mymoviz", "tt1000001"),
            movie("My only", "https://movie.test/_modern/title/10/only/", "mymoviz", "tt1000003")
        )

        val result = CanonicalLibrary.mergeLatest(
            providerLists = listOf(filmRooz, myMoviz),
            limit = 24
        )

        assertEquals(3, result.size)
        assertEquals(2, result.first().variants.size)
        assertEquals("Film only", result[1].representative.title)
        assertEquals("My only", result[2].representative.title)
    }

    @Test
    fun dubbedMovieBeatsHigherQualityOriginalSource() {
        val filmRooz = movie(
            "Movie",
            "https://film.test/post/film/1/",
            "filmrooz",
            "tt2000001",
            dubbed = false,
            quality = 1080
        )
        val myMoviz = movie(
            "Movie",
            "https://movie.test/_modern/title/2/movie/",
            "mymoviz",
            "tt2000001",
            dubbed = true,
            quality = 720
        )

        val result = CanonicalLibrary.canonicalize(listOf(filmRooz, myMoviz)).single()

        assertEquals("mymoviz", result.representative.serviceId)
        assertTrue(result.representative.hasPersianDub)
    }

    @Test
    fun filmRoozWinsWhenDubAndAutomaticQualityAreEqual() {
        val filmRooz = movie(
            "Movie",
            "https://film.test/post/film/1/",
            "filmrooz",
            "tt3000001",
            dubbed = true,
            quality = 1080
        )
        val myMoviz = movie(
            "Movie",
            "https://movie.test/_modern/title/2/movie/",
            "mymoviz",
            "tt3000001",
            dubbed = true,
            quality = 1080
        )

        val result = CanonicalLibrary.canonicalize(listOf(myMoviz, filmRooz)).single()

        assertEquals("filmrooz", result.representative.serviceId)
    }

    private fun item(
        title: String,
        url: String,
        serviceId: String,
        year: String = ""
    ) = CatalogItem(
        title = title,
        kind = CatalogKind.SERIES,
        contentUrl = url,
        serviceId = serviceId,
        year = year
    )

    private fun movie(
        title: String,
        url: String,
        serviceId: String,
        imdbId: String,
        dubbed: Boolean = false,
        quality: Int = 0,
        year: String = ""
    ) = CatalogItem(
        title = title,
        kind = CatalogKind.MOVIE,
        contentUrl = url,
        serviceId = serviceId,
        imdbId = imdbId,
        hasPersianDub = dubbed,
        maxQualityHeight = quality,
        year = year
    )
}
