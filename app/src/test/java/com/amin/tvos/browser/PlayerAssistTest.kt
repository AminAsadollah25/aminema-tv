package com.amin.tvos.browser

import com.amin.tvos.browser.PlayerAssist.Action
import com.amin.tvos.browser.PlayerAssist.Probe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerAssistTest {

    private val parsi = PlayerAssist.config("parsiflix")!!
    private val filmrooz = PlayerAssist.config("filmrooz")!!

    private fun probe(skip: Boolean = false, next: Boolean = false, left: Double, playing: Boolean = true) =
        Probe(skip = skip, next = next, left = left, playing = playing, duration = 3000.0)

    @Test
    fun parsesTheQuotedProbeAnswer() {
        // evaluateJavascript hands back the returned string JSON-quoted.
        assertEquals(Probe(false, true, 42.5, true, 3100.0), PlayerAssist.parse("\"0|1|42.5|1|3100\""))
        assertNull(PlayerAssist.parse(null))
        assertNull(PlayerAssist.parse("null"))
        assertNull(PlayerAssist.parse("\"garbage\""))
        assertNull(PlayerAssist.parse("\"0|1|x|1|3100\""))
    }

    @Test
    fun parsiflixFollowsItsOwnButtons() {
        assertEquals(Action.SKIP_INTRO, PlayerAssist.decide(parsi, probe(skip = true, left = 3000.0)))
        assertEquals(Action.NEXT_EPISODE, PlayerAssist.decide(parsi, probe(next = true, left = 40.0)))
        assertNull(PlayerAssist.decide(parsi, probe(left = 1200.0)))
        assertNull(PlayerAssist.decide(parsi, null))
    }

    @Test
    fun filmroozOffersNextOnlyNearTheEnd() {
        // Its button is always in the control bar; mid-episode that must not show a chip.
        assertNull(PlayerAssist.decide(filmrooz, probe(next = true, left = 1800.0)))
        assertEquals(Action.NEXT_EPISODE, PlayerAssist.decide(filmrooz, probe(next = true, left = 40.0)))
        assertNull(PlayerAssist.decide(filmrooz, probe(next = true, left = -1.0)))
        assertNull(PlayerAssist.config("farsiland"))
    }

    @Test
    fun countdownEndsFifteenSecondsBeforeTheEnd() {
        assertEquals(25, PlayerAssist.secondsUntilAuto(probe(next = true, left = 40.0)))
        assertEquals(1, PlayerAssist.secondsUntilAuto(probe(next = true, left = 15.4)))
        assertEquals(0, PlayerAssist.secondsUntilAuto(probe(next = true, left = 9.0)))
        assertNull(PlayerAssist.secondsUntilAuto(probe(next = true, left = -1.0)))
    }

    @Test
    fun autoAdvanceOncePlayingAndVisible() {
        val atEnd = probe(next = true, left = 14.0)
        assertTrue(PlayerAssist.shouldAutoAdvance(atEnd, visibleForMs = 5_000, alreadyFired = false))
        // Already pressed (by hand or the countdown) for this episode: never twice.
        assertFalse(PlayerAssist.shouldAutoAdvance(atEnd, 5_000, alreadyFired = true))
        // Paused: the countdown waits.
        assertFalse(PlayerAssist.shouldAutoAdvance(probe(next = true, left = 14.0, playing = false), 5_000, false))
        // Just appeared (e.g. resumed in the credits): give the viewer a moment to see it.
        assertFalse(PlayerAssist.shouldAutoAdvance(atEnd, 1_000, false))
        assertFalse(PlayerAssist.shouldAutoAdvance(probe(next = true, left = 30.0), 5_000, false))
        assertFalse(PlayerAssist.shouldAutoAdvance(probe(next = false, left = 10.0), 5_000, false))
    }

    @Test
    fun progressFillsTowardsTheAutoPoint() {
        assertEquals(0f, PlayerAssist.progress(startLeft = 45.0, left = 45.0), 0.001f)
        assertEquals(0.5f, PlayerAssist.progress(startLeft = 45.0, left = 30.0), 0.001f)
        assertEquals(1f, PlayerAssist.progress(startLeft = 45.0, left = 10.0), 0.001f)
    }

    @Test
    fun labelsHaveNoOkAndPersianDigits() {
        assertEquals("تماشای قسمت بعدی  ۱۲", PlayerAssist.label(Action.NEXT_EPISODE, 12))
        assertEquals("رد کردن تیتراژ", PlayerAssist.label(Action.SKIP_INTRO, null))
    }

    @Test
    fun scriptsQuoteSelectorsAndSkipIsAbsentOnFilmrooz() {
        assertEquals("false", PlayerAssist.clickScript(filmrooz, Action.SKIP_INTRO))
        val script = PlayerAssist.clickScript(filmrooz, Action.NEXT_EPISODE)
        assertTrue(script, script.contains("'.jw-icon[aria-label=\"قسمت بعدی\"]'"))
    }

    @Test
    fun onlyParsiflixHidesItsOwnNextCard() {
        // One button on screen: ours. FilmRooz's is a small control-bar icon and stays.
        assertTrue(PlayerAssist.probeScript(parsi).contains("aminema-assist-style"))
        assertTrue(PlayerAssist.probeScript(parsi).contains("nextEpisodeOverlay"))
        assertNull(filmrooz.hideSiteNext)
    }
}
