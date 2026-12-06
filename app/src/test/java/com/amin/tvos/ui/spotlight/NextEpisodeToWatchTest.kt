package com.amin.tvos.ui.spotlight

import com.amin.tvos.data.model.Episode
import com.amin.tvos.data.model.Season
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NextEpisodeToWatchTest {
    private fun ep(id: String, watched: Boolean = false) = Episode(id, "قسمت $id", "", true, watched)

    @Test fun startsAtTheFirstEpisodeWhenNothingWasWatched() {
        val s1 = Season("s1", "فصل ۱", listOf(ep("1"), ep("2")))
        assertEquals("1", nextEpisodeToWatch(listOf(s1))?.second?.id)
    }

    @Test fun offersTheEpisodeAfterTheLastWatchedAcrossSeasons() {
        val s1 = Season("s1", "فصل ۱", listOf(ep("1", true), ep("2", true)))
        val s2 = Season("s2", "فصل ۲", listOf(ep("3"), ep("4")))
        val next = nextEpisodeToWatch(listOf(s1, s2))
        assertEquals("s2", next?.first?.id)
        assertEquals("3", next?.second?.id)
    }

    @Test fun staysOnTheFinaleWhenEverythingWasWatched() {
        val s1 = Season("s1", "فصل ۱", listOf(ep("1", true), ep("2", true)))
        assertEquals("2", nextEpisodeToWatch(listOf(s1))?.second?.id)
        assertNull(nextEpisodeToWatch(emptyList()))
    }
}
