package com.amin.tvos.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FarsiLandResumeTest {
    @Test fun continuesAtTheSavedPlaceAndSavesNothingBeforeItIsReached() {
        val resume = FarsiLandResume(600_000L)
        assertNull(resume.observe(0.5, 0.0, 0L)) // length still unknown
        assertEquals(597.0, resume.observe(1.0, 1800.0, 1_000L)!!, 0.01)
        assertNull(resume.observe(2.0, 1800.0, 2_000L))
        assertTrue(resume.waiting)
        assertFalse(resume.shouldSave(2_000L, leaving = true))
        assertNull(resume.observe(598.0, 1800.0, 3_000L))
        assertFalse(resume.waiting)
        assertEquals(598_000L, resume.positionMs)
        assertTrue(resume.shouldSave(3_000L + 10_000L))
    }

    @Test fun givesUpAfterThreeTriesInsteadOfHidingThePictureForever() {
        val resume = FarsiLandResume(600_000L)
        var seeks = 0
        for (t in 0L..20_000L step 1_000L) if (resume.observe(t / 1000.0, 1800.0, t) != null) seeks++
        assertEquals(3, seeks)
        assertFalse(resume.waiting)
    }

    @Test fun aFinishedOrBarelyStartedEpisodeStartsFromTheBeginning() {
        assertFalse(FarsiLandResume(5_000L).waiting)
        val finished = FarsiLandResume(1_790_000L)
        assertNull(finished.observe(1.0, 1800.0, 0L))
        assertFalse(finished.waiting)
    }

    @Test fun savesEveryTenSecondsAndOnLeavingButNotAnAccidentalOpen() {
        val resume = FarsiLandResume(0L)
        resume.observe(8.0, 1800.0, 100_000L)
        assertFalse(resume.shouldSave(100_000L, leaving = true))
        resume.observe(20.0, 1800.0, 112_000L)
        assertTrue(resume.shouldSave(112_000L))
        assertFalse(resume.shouldSave(115_000L))
        assertTrue(resume.shouldSave(115_000L, leaving = true))
    }

    @Test fun aRetryContinuesWhereThisViewingHadCome() {
        val resume = FarsiLandResume(0L)
        resume.restart()
        assertFalse(resume.waiting)
        resume.observe(300.0, 1800.0, 1_000L)
        resume.restart()
        assertEquals(297.0, resume.observe(0.0, 1800.0, 2_000L)!!, 0.01)
    }
}
