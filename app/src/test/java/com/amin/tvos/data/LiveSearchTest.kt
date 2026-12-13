package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSearchTest {
    private fun item(title: String, source: String = "", id: Int = title.hashCode()) = CatalogItem(
        title = title, sourceTitle = source, kind = CatalogKind.MOVIE, serviceId = "p",
        contentUrl = "https://provider.test/movie/$id"
    )

    private val catalogue = listOf(
        item("استخر"), item("اسب سفید"), item("تهران کنسرت"), item("من می‌ترسم"),
        item("Klara and the Sun"), item("The Great Escape"), item("Wildwood"),
        item("ناپلئون در باغ زردآلو"), item("Interstellar", "میان ستاره‌ای")
    )

    private fun titles(query: String) = LiveSearch.match(query, catalogue).map { it.first.title }

    @Test fun nothingBeforeTheSecondLetter() {
        assertTrue(titles("ا").isEmpty())
        assertTrue(titles(" ").isEmpty())
    }

    @Test fun resultsNarrowAsTheQueryGrows() {
        val two = titles("اس")
        val three = titles("است")
        assertTrue("استخر" in two && "اسب سفید" in two)
        assertEquals(listOf("استخر"), three.take(1))
        assertTrue("اسب سفید" !in three)
        assertTrue(three.size < two.size)
    }

    @Test fun startOfTitleRanksAboveMiddleOfTitle() {
        assertEquals("Wildwood", titles("wild").first())
        assertEquals("تهران کنسرت", titles("تهران").first())
        assertTrue("تهران کنسرت" in titles("کنسرت"))
    }

    @Test fun typedWordsMatchWordStartsInOrder() {
        assertEquals("The Great Escape", titles("the gr").first())
        assertEquals("Klara and the Sun", titles("klara sun").first())
    }

    @Test fun zeroWidthJoinerAndSpaceAreTheSame() {
        assertTrue("من می‌ترسم" in titles("می ترسم"))
        assertTrue("من می‌ترسم" in titles("میترسم"))
    }

    @Test fun originalTitleAlsoMatches() {
        assertTrue("Interstellar" in titles("میان ستاره"))
        assertTrue("Interstellar" in titles("inter"))
    }

    @Test fun nearSpellingIsASimilarMatch() {
        // One wrong letter, one missing letter, one extra letter.
        assertTrue("Wildwood" in titles("wildwod"))
        assertTrue("Klara and the Sun" in titles("clara"))
        assertTrue("ناپلئون در باغ زردآلو" in titles("ناپلیون"))
        val ranked = LiveSearch.match("wildwod", catalogue).first { it.first.title == "Wildwood" }.second
        assertTrue(ranked < LiveSearch.score("wildwood", listOf("Wildwood")))
    }

    @Test fun shortFragmentsAreNotFuzzy() {
        assertTrue(titles("zx").isEmpty())
        val more = catalogue + item("زمستان است") + item("استاد")
        val found = LiveSearch.match("استخ", more).map { it.first.title }
        assertEquals(listOf("استخر"), found)
    }

    @Test fun editDistanceStopsEarly() {
        assertEquals(1, LiveSearch.editDistance("kitten", "kittan"))
        assertEquals(3, LiveSearch.editDistance("kitten", "sitting"))
        assertTrue(LiveSearch.editDistance("abcdef", "uvwxyz", cap = 1) > 1)
    }
}
