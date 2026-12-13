package com.amin.tvos.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentMetadataPolicyTest {

    @Test
    fun sameContentRoute_acceptsFragmentAndTrailingSlashChanges() {
        assertTrue(
            ContentMetadataPolicy.isSameTopLevelPage(
                "https://app.parsiflix.com/medias/movies/357",
                "https://app.parsiflix.com/medias/movies/357/#player"
            )
        )
    }

    @Test
    fun routeRace_rejectsHomepageMetadataForContentPage() {
        assertFalse(
            ContentMetadataPolicy.isSameTopLevelPage(
                "https://app.parsiflix.com/medias/movies/357",
                "https://app.parsiflix.com/"
            )
        )
    }

    @Test
    fun genericParsiShellTitle_isRejected() {
        assertTrue(
            ContentMetadataPolicy.isGenericShellTitle(
                "ParsiFlix - Watch Persian Tv Shows Online, Watch Persian Movies Online",
                "parsiflix"
            )
        )
    }

    @Test
    fun realMovieTitle_isAccepted() {
        assertFalse(
            ContentMetadataPolicy.isGenericShellTitle(
                "دو روز دیرتر",
                "parsiflix",
                "فیلم ایرانی"
            )
        )
    }

    @Test
    fun foreignNamesakeOfAnIranianTitleIsDropped() {
        val pool = "https://app.parsiflix.com/medias/movies/397"
        assertTrue(ContentMetadataPolicy.isForeignNamesake(pool, "فرانسه، بریتانیا"))
        assertTrue(ContentMetadataPolicy.isForeignNamesake("https://farsiland.com/movies/taxi", "ایالات متحده آمریکا"))
        assertFalse(ContentMetadataPolicy.isForeignNamesake(pool, "ایران، فرانسه"))
        assertFalse(ContentMetadataPolicy.isForeignNamesake(pool, "Iran"))
        assertFalse(ContentMetadataPolicy.isForeignNamesake(pool, ""))
        assertFalse(ContentMetadataPolicy.isForeignNamesake("https://www.filmrooz.example/movie/1", "فرانسه"))
    }

    @Test
    fun iranianWorkNeedsAStatementNotAGuess() {
        assertTrue(ContentMetadataPolicy.isIranianWork(listOf("Q794"), emptyList()))
        assertTrue(ContentMetadataPolicy.isIranianWork(emptyList(), listOf("Q9168")))
        assertFalse(ContentMetadataPolicy.isIranianWork(listOf("Q142", "Q145"), listOf("Q9168")))
        assertFalse(ContentMetadataPolicy.isIranianWork(emptyList(), emptyList()))
    }
}
