package com.amin.tvos.data.trailer

import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailerMatchTest {
    private fun v(title: String, seconds: Int = 60) = TrailerMatch.Video(title, seconds)
    private val movie = CatalogKind.MOVIE
    private val series = CatalogKind.SERIES

    @Test
    fun verbPrefixSpellingsAreTheSameTitle() {
        for (written in listOf("میترسم", "می ترسم", "می\u200cترسم"))
            assertTrue(written, TrailerMatch.accepts("من میترسم", CatalogKind.MOVIE, v("تیزر فیلم من $written")))
        assertEquals(TrailerMatch.key("من می ترسم"), TrailerMatch.key("من میترسم"))
    }

    @Test
    fun veryShortTitlesMustBeNamedAsAFilmOrSeries() {
        assertFalse(TrailerMatch.accepts("نه", CatalogKind.MOVIE, v("تیزر - نه به اعتیاد")))
        assertFalse(TrailerMatch.accepts("نه", CatalogKind.MOVIE, v("تیزر نه")))
        assertTrue(TrailerMatch.accepts("نه", CatalogKind.MOVIE, v("تیزر فیلم نه")))
        assertTrue(TrailerMatch.accepts("یل", CatalogKind.SERIES, v("سریال یل فصل اول قسمت هفتم 7 - تیزر قسمت هفتم سریال یل")))
        assertTrue(TrailerMatch.accepts("ماهور", CatalogKind.MOVIE, v("تیزر فیلم سینمایی ماهور به کارگردانی مجید نیامراد")))
    }

    @Test
    fun titleContinuingWithAndOrAStagePlayIsAnotherWork() {
        assertFalse(TrailerMatch.accepts("نه", CatalogKind.MOVIE, v("تیزر فیلم نه و پنج دقیقه 01")))
        assertFalse(TrailerMatch.accepts("مرده خور", CatalogKind.MOVIE, v("تیزر نمایش مرده خور")))
        assertTrue(TrailerMatch.accepts("مرده خور", CatalogKind.MOVIE, v("پیش نمایش فیلم مرده خور")))
        assertTrue(TrailerMatch.accepts("مرده خور", CatalogKind.MOVIE, v("پیش نمایش مرده خور")))
    }

    @Test fun acceptsOrdinaryTeaserTitles() {
        assertTrue(TrailerMatch.accepts("زن و بچه", movie, v("رونمایی از تیزر فیلم زن و بچه به کارگردانی سعید روستایی")))
        assertTrue(TrailerMatch.accepts("رخ نیلو", movie, v("تیزر رسمی فیلم «رخ نیلو»، به‌صورت اختصاصی از سینمای آنلاین فیلیمو")))
        assertTrue(TrailerMatch.accepts("گل سنگ", series, v("تیزر رسمی سریال گل سنگ")))
        assertTrue(TrailerMatch.accepts("پایتخت", series, v("اولین تیزر سریال پایتخت ۷", 12)))
        assertTrue(TrailerMatch.accepts("سوختن", movie, v("تریلر فیلم سوختن Burning")))
        assertTrue(TrailerMatch.accepts("یک کیلو و بیست و یک گرم", movie, v("تیزر فیلم «يك كيلو و بيست و يك گرم»")))
        assertTrue(TrailerMatch.accepts("من می‌ترسم", movie, v("تیزر فیلم من میترسم").copy(title = "تیزر فیلم من می ترسم")))
    }

    @Test fun rejectsTheMistakesFoundInTheTest() {
        // A longer title that starts with ours.
        assertFalse(TrailerMatch.accepts("در سایه", movie, v("تیزر پویانمایی «در سایه سرو» ساخته حسین ملایمی")))
        // A longer title that ends with ours.
        assertFalse(TrailerMatch.accepts("کامیون", movie, v("تیزر سریال لئوی کامیون")))
        // Persian dub of a foreign series with the same name.
        assertFalse(TrailerMatch.accepts("فرار از زندان", movie, v("دوبله فارسی تریلر فصل پنجم سریال فرار از زندان")))
        // A short film with the same name.
        assertFalse(TrailerMatch.accepts("نکبت", movie, v("تیزر فیلم کوتاه نکبت (MISERY) از ژونار استودیو")))
        // A series video for a film and the other way round.
        assertFalse(TrailerMatch.accepts("روشن", movie, v("سریال روشن - تیزر قسمت 15")))
        assertFalse(TrailerMatch.accepts("محکوم", series, v("تیزر فیلم محکوم")))
        // Not a teaser, too long, music, reviews.
        assertFalse(TrailerMatch.accepts("شغال", series, v("سریال شغال - قسمت 12")))
        assertFalse(TrailerMatch.accepts("شغال", series, v("تیزر سریال شغال", 900)))
        assertFalse(TrailerMatch.accepts("آبان", series, v("آهنگ تیزر سریال آبان")))
        assertFalse(TrailerMatch.accepts("شاه‌گل", series, v("عبور از خط قرمزهای جدید؟! | واکنش به تریلر «شاه‌گل»")))
    }

    @Test fun latinTitlesOnlyWhereAllowed() {
        val video = v("سریال بدنام - تیزر قسمت 19 | Badnam Series - Teaser Episode 19")
        assertFalse(TrailerMatch.accepts("Badnam", series, video))
        assertTrue(TrailerMatch.accepts("Badnam", series, video, allowLatin = true))
        // "Haft" is not "Chehel o Haft".
        assertFalse(TrailerMatch.accepts("Haft", movie, v("Chehel o Haft Movie - Teaser | فيلم چهل و هفت - تیزر"), allowLatin = true))
        assertFalse(TrailerMatch.accepts("Bazandeh", movie, v("فیلم مرد بازنده - تیزر 2 | Marde Bazandeh Movie - Teaser 2"), allowLatin = true))
    }

    @Test fun trustedChannelsRankFirst() {
        val trusted = TrailerMatch.Video("تیزر فیلم الماس", 60, "filimo", views = 10)
        val other = TrailerMatch.Video("تیزر فیلم الماس", 60, "someone", views = 1_000_000)
        assertTrue(TrailerMatch.rank(trusted) > TrailerMatch.rank(other))
    }
}

class IranianTrailerSourcesTest {
    @Test
    fun aNamedFilmBeatsASharperVagueMatch() {
        assertFalse(TrailerMatch.accepts("کامیون", CatalogKind.MOVIE, TrailerMatch.Video("تیزر کامیون جدید فورس 12 تن بهمن دیزل", 30)))
        assertTrue(TrailerMatch.accepts("کامیون", CatalogKind.MOVIE, TrailerMatch.Video("تیزر کامیون", 30)))
        val body = """{"videobysearch":[
            {"uid":"vague1","title":"تیزر کامیون","duration":"45","visit_cnt":9000},
            {"uid":"named1","title":"تیزر فیلم سینمایی کامیون","duration":"45","visit_cnt":1}]}"""
        val list = IranianTrailerSources.parseAparat(body, "کامیون", CatalogKind.MOVIE)
        assertEquals(listOf("تیزر فیلم سینمایی کامیون"), list.map { it.videoTitle })
        val soft = FoundTrailer("aparat", "a", "t", 640, sure = true)
        assertFalse(FoundTrailer("aparat", "b", "t", 1920).betterThan(soft))
        assertTrue(soft.copy(width = 1920).betterThan(soft))
    }

    @Test
    fun takesTheTrustedHdUploadElseTheSharpest() {
        fun t(p: String) = FoundTrailer("aparat", p, "تیزر")
        val asked = mutableListOf<String>()
        val widths = mapOf("a" to 426, "b" to 1276, "c" to 1920)
        val pick = IranianTrailerSources.sharpest(listOf(t("a"), t("b"), t("c"))) { asked += it.page; widths.getValue(it.page) }
        assertEquals("b", pick?.page)
        assertEquals(1276, pick?.width)
        assertEquals(listOf("a", "b"), asked)
        assertEquals("d", IranianTrailerSources.sharpest(listOf(t("a"), t("d"), t("e"))) {
            mapOf("a" to 426, "d" to 640, "e" to 0).getValue(it.page) }?.page)
        assertNull(IranianTrailerSources.sharpest(emptyList()) { 0 })
        assertEquals(1920, IranianTrailerSources.aparatWidth("""{"data":{"attributes":{"max_width":"1920"}}}"""))
        assertEquals(0, IranianTrailerSources.aparatWidth("""{"data":{"attributes":{"max_width":null}}}"""))
    }

    @Test fun aparatPicksTheMatchingTrustedTeaser() {
        val body = """{"videobysearch":[
            {"uid":"aaaa1","title":"تیزر سریال لئوی کامیون","duration":"60","username":"filimo","visit_cnt":"9"},
            {"uid":"bbbb2","title":"تیزر فیلم کامیون","duration":"45","username":"x","visit_cnt":"5"},
            {"uid":"cccc3","title":"تیزر رسمی فیلم کامیون","duration":"50","username":"cinematicket","visit_cnt":"1","official":"yes"}
        ]}"""
        val found = IranianTrailerSources.parseAparat(body, "کامیون", CatalogKind.MOVIE).firstOrNull()
        assertEquals("https://www.aparat.com/video/video/embed/videohash/cccc3/vt/frame", found?.page)
        assertTrue(IranianTrailerSources.parseAparat("not json", "کامیون", CatalogKind.MOVIE).isEmpty())
        assertTrue(IranianTrailerSources.parseAparat("""{"videobysearch":[{"uid":"../x","title":"تیزر فیلم کامیون","duration":"45"}]}""", "کامیون", CatalogKind.MOVIE).isEmpty())
    }

    @Test fun namavaNeedsSameNameAndKind() {
        val body = """{"succeeded":true,"result":{"result_items":[{"items":[
            {"id":"1","name":"ملاقات خصوصی ۲","url":"https://www.namava.ir/movie/1-x","type":"Movie"},
            {"id":"222653","name":"ملاقات خصوصی","url":"https://www.namava.ir/movie/222653-ملاقات_خصوصی","type":"Movie"}
        ]}]}}"""
        val hit = IranianTrailerSources.parseNamavaSearch(body, "ملاقات خصوصی", CatalogKind.MOVIE)
        assertEquals("222653", hit?.id)
        assertNotNull(hit?.page?.let(ExternalTrailerPolicy::parse))
        assertNull(IranianTrailerSources.parseNamavaSearch(body, "ملاقات خصوصی", CatalogKind.SERIES))
        assertTrue(IranianTrailerSources.namavaHasPreview("""{"result":{"trailerVideoUrl":null,"trailerList":[{"id":1}]}}"""))
        assertFalse(IranianTrailerSources.namavaHasPreview("""{"result":{"trailerVideoUrl":null,"trailerList":[]}}"""))
    }

    @Test fun youTubeReadsOnlyTelevikaListings() {
        val data = """{"contents":[{"videoRenderer":{"videoId":"x5v8sJlojws",
            "title":{"runs":[{"text":"فیلم سینمایی لیپار - تیزر | Lipar Movie - Teaser"}]},
            "lengthText":{"simpleText":"1:03"}}},
            {"videoRenderer":{"videoId":"Qw9eGQbp0ys","title":{"runs":[{"text":"سریال کلاغ - قسمت 11"}]},
            "lengthText":{"simpleText":"45:10"}}}]}"""
        val page = "<script>var ytInitialData = $data;</script> UC8OqzlvLE5XJIBfTQfgNrFQ"
        assertEquals(2, IranianTrailerSources.youTubeVideos(page).size)
        val found = IranianTrailerSources.parseYouTube(page, listOf("Lipar"), CatalogKind.MOVIE)
        assertEquals("https://www.youtube-nocookie.com/embed/x5v8sJlojws", found?.page)
        assertNull(IranianTrailerSources.parseYouTube(page, listOf("Kalagh"), CatalogKind.SERIES))
        assertNull(IranianTrailerSources.parseYouTube(page.replace("UC8OqzlvLE5XJIBfTQfgNrFQ", ""), listOf("Lipar"), CatalogKind.MOVIE))
    }
}

class ExternalTrailerPolicyTest {
    @Test fun onlyKnownTrailerPagesAreOpened() {
        assertEquals(ExternalTrailerPolicy.Provider.APARAT,
            ExternalTrailerPolicy.parse("https://www.aparat.com/video/video/embed/videohash/zva63b5/vt/frame")?.provider)
        assertEquals(ExternalTrailerPolicy.Provider.YOUTUBE,
            ExternalTrailerPolicy.parse("https://www.youtube-nocookie.com/embed/x5v8sJlojws")?.provider)
        assertEquals(ExternalTrailerPolicy.Provider.NAMAVA,
            ExternalTrailerPolicy.parse("https://www.namava.ir/movie/222653-%D9%85%D9%84%D8%A7%D9%82%D8%A7%D8%AA")?.provider)
        assertNull(ExternalTrailerPolicy.parse("http://www.aparat.com/video/video/embed/videohash/zva63b5/vt/frame"))
        assertNull(ExternalTrailerPolicy.parse("https://www.aparat.com/v/zva63b5"))
        assertNull(ExternalTrailerPolicy.parse("https://www.youtube.com/watch?v=x5v8sJlojws"))
        assertNull(ExternalTrailerPolicy.parse("https://www.youtube-nocookie.com/embed/x5v8sJlojws?list=1"))
        assertNull(ExternalTrailerPolicy.parse("https://evil.test/embed/x5v8sJlojws"))
        assertNull(ExternalTrailerPolicy.parse("https://www.namava.ir/player/222653"))
        assertNull(ExternalTrailerPolicy.parse("https://sean.robert-redford.net/trailer/play/1/x"))
    }

    @Test fun namavaPageIsNormalised() {
        assertEquals("https://www.namava.ir/movie/222653-%D9%85%D9%84%D8%A7%D9%82%D8%A7%D8%AA_%D8%AE%D8%B5%D9%88%D8%B5%DB%8C",
            ExternalTrailerPolicy.namavaPage("https://www.namava.ir/movie/222653-ملاقات_خصوصی"))
        assertNull(ExternalTrailerPolicy.namavaPage("https://namava.ir.evil.test/movie/1-x"))
    }

    @Test fun adHostsAreBlocked() {
        assertTrue(ExternalTrailerPolicy.isBlockedHost("plus.sabavision.com"))
        assertTrue(ExternalTrailerPolicy.isBlockedHost("cdn.yektanet.com"))
        assertFalse(ExternalTrailerPolicy.isBlockedHost("www.aparat.com"))
        assertFalse(ExternalTrailerPolicy.isBlockedHost("notyektanet.com"))
    }
}

class TrailerScheduleTest {
    private val day = TrailerSchedule.DAY
    private val now = 100 * day

    @Test
    fun poorTrailerIsLookedForAgainButKept() {
        val now = 1_000_000L
        val poor = TrailerSchedule.afterFound(TrailerEntry("k"), FoundTrailer("aparat", "p", "t", 426), now)
        assertEquals("p", poor.page)
        assertFalse(TrailerSchedule.due(poor, now + TrailerSchedule.DAY))
        assertTrue(TrailerSchedule.due(poor, now + 8 * TrailerSchedule.DAY))
        val hd = TrailerSchedule.afterFound(poor, FoundTrailer("aparat", "q", "t", 1920), now)
        assertFalse(TrailerSchedule.due(hd, now + 99 * TrailerSchedule.DAY))
        val last = TrailerSchedule.afterFound(poor.copy(attempts = 3), FoundTrailer("aparat", "p", "t", 426), now)
        assertFalse(TrailerSchedule.due(last, now + 99 * TrailerSchedule.DAY))
    }

    @Test
    fun savedMatchesAreRecheckedAgainstTodaysRules() {
        val nine = TrailerCandidate(listOf("نه"), CatalogKind.MOVIE, "2026")
        val wrong = TrailerEntry(nine.key, provider = "aparat", page = ExternalTrailerPolicy.aparatPage("abc123"),
            videoTitle = "تیزر فیلم نه و پنج دقیقه 01")
        assertFalse(TrailerSchedule.stillMatches(wrong, nine))
        val cleared = TrailerSchedule.afterRuleChange(wrong, 5_000L)
        assertEquals("", cleared.page)
        assertEquals(5_000L, cleared.nextCheckAt)
        assertTrue(TrailerSchedule.stillMatches(wrong.copy(videoTitle = "تیزر فیلم نه"), nine))
        val namava = wrong.copy(provider = "namava", videoTitle = "نه و پنج دقیقه")
        assertTrue(TrailerSchedule.stillMatches(namava, nine))
        val kalagh = TrailerCandidate(listOf("Kalagh"), CatalogKind.SERIES, "2026")
        val yt = TrailerEntry(kalagh.key, provider = "youtube", page = ExternalTrailerPolicy.youTubePage("uv-cm8l5Z-U"),
            videoTitle = "سریال کلاغ - تیزر قسمت 11 | Kalagh Series - Teaser Episode 11")
        assertTrue(TrailerSchedule.stillMatches(yt, kalagh))
    }

    @Test fun missesAreRetriedAfterThreeDaysThenWeekly() {
        val e = TrailerEntry("k", firstSeenAt = now)
        val first = TrailerSchedule.afterMiss(e, now, isNew = true)
        assertEquals(now + 3 * day, first.nextCheckAt)
        val second = TrailerSchedule.afterMiss(first, now + 3 * day, isNew = true)
        assertEquals(now + 10 * day, second.nextCheckAt)
        val old = TrailerSchedule.afterMiss(e, now, isNew = false)
        assertEquals(now + 30 * day, old.nextCheckAt)
    }

    @Test fun newMeansRecentYearOrArrivedAfterTheFirstListing() {
        val baseline = now - 10 * day
        val seenAtBaseline = TrailerEntry("k", firstSeenAt = baseline)
        assertTrue(TrailerSchedule.isNew(seenAtBaseline, "2026", baseline, now, 2026))
        assertTrue(TrailerSchedule.isNew(seenAtBaseline, "1404", baseline, now, 2026))
        assertFalse(TrailerSchedule.isNew(seenAtBaseline, "2019", baseline, now, 2026))
        assertTrue(TrailerSchedule.isNew(TrailerEntry("k", firstSeenAt = now - day), "", baseline, now, 2026))
        // A month after arrival it is no longer searched automatically.
        assertFalse(TrailerSchedule.isNew(TrailerEntry("k", firstSeenAt = now - 40 * day, attempts = 3), "", baseline - 40 * day, now, 2026))
    }

    @Test fun foundAndBrokenTrailers() {
        val found = TrailerSchedule.afterFound(TrailerEntry("k"), FoundTrailer("aparat", "p", "t", 1920), now)
        assertFalse(TrailerSchedule.due(found, now + 365 * day))
        val broken = TrailerSchedule.afterPlaybackFailure(found, now)
        assertEquals("", broken.page)
        assertTrue(TrailerSchedule.due(broken, now + day))
    }

    @Test fun candidatesComeOnlyFromIranianCatalogues() {
        fun item(title: String, service: String, source: String = "", kind: CatalogKind = CatalogKind.SERIES) =
            CatalogItem(title = title, kind = kind, contentUrl = "https://x.test/$title", serviceId = service, sourceTitle = source)
        assertNull(TrailerCandidate.of(listOf(item("Dune", "filmrooz", kind = CatalogKind.MOVIE))))
        val c = TrailerCandidate.of(listOf(item("Zakhme Kari", "farsiland"), item("زخم کاری", "parsiflix")))
        assertEquals(listOf("زخم کاری", "Zakhme Kari"), c?.titles)
        assertEquals(TrailerSchedule.key(listOf("زخم کاری"), CatalogKind.SERIES), c?.key)
    }
}
