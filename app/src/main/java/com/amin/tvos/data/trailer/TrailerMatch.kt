package com.amin.tvos.data.trailer

import com.amin.tvos.data.model.CatalogKind

/**
 * Strict title matching for public teaser videos of Iranian titles.
 *
 * A wrong trailer is worse than none, so a video is accepted only when its own title names
 * exactly this title next to a teaser word. The rules come from a test over the app's 632
 * Iranian titles (Dec 2026); the cases they reject are in `TrailerMatchTest`.
 */
internal object TrailerMatch {
    data class Video(
        val title: String,
        val durationSeconds: Int,
        val channel: String = "",
        val official: Boolean = false,
        val views: Long = 0L
    )

    private val digits = mapOf(
        '۰' to '0', '۱' to '1', '۲' to '2', '۳' to '3', '۴' to '4',
        '۵' to '5', '۶' to '6', '۷' to '7', '۸' to '8', '۹' to '9',
        '٠' to '0', '١' to '1', '٢' to '2', '٣' to '3', '٤' to '4',
        '٥' to '5', '٦' to '6', '٧' to '7', '٨' to '8', '٩' to '9'
    )

    /** Lower-case words with Arabic letter forms, digits and ZWNJ unified. */
    fun words(text: String): List<String> {
        val out = StringBuilder(text.length)
        for (raw in text.lowercase()) {
            val c = digits[raw] ?: when (raw) {
                'ي', 'ى' -> 'ی'
                'ك' -> 'ک'
                'ة' -> 'ه'
                'أ', 'إ', 'آ' -> 'ا'
                else -> raw
            }
            out.append(if (c.isLetterOrDigit()) c else ' ')
        }
        // The verb prefix is written joined, spaced or with ZWNJ: «میترسم», «می ترسم», «می‌ترسم».
        val joined = ArrayList<String>()
        for (word in out.split(' ')) {
            if (word.isEmpty()) continue
            val prefix = joined.lastOrNull()
            if (prefix == "می" || prefix == "نمی") joined[joined.lastIndex] = prefix + word else joined += word
        }
        return joined
    }

    fun key(text: String): String = words(text).joinToString("")

    fun hasPersian(text: String): Boolean = text.any { it in '\u0600'..'\u06FF' }

    private val teaserWords = setOf("تیزر", "تریلر", "انونس", "teaser", "trailer")

    // Words allowed right after the title ("تیزر فیلم X رسمی", "X قسمت ۲", "X Movie - Teaser").
    private val afterTitle = setOf(
        "قسمت", "فصل", "رسمی", "جدید", "به", "ساخته", "با", "از", "اثر", "اولین", "دومین",
        "نهایی", "کامل", "اختصاصی", "در", "منتشر", "تیزر", "تریلر", "انونس",
        "series", "movie", "film", "season", "teaser", "trailer", "official", "episode"
    )

    // Words allowed right before the title ("رونمایی از تیزر فیلم سینمایی X").
    private val beforeTitle = setOf(
        "تیزر", "تریلر", "انونس", "رسمی", "فیلم", "سریال", "سینمایی", "انیمیشن", "مستند",
        "برنامه", "اولین", "دومین", "سومین", "نخستین", "جدید", "از", "رونمایی", "اکران",
        "انلاین", "نمایش", "پیش", "دوم", "سوم", "اول", "نهایی", "شبکه", "نمایش‌خانگی",
        "serial", "series", "movie", "film"
    )

    private val creditAfterTo = setOf("کارگردانی", "نویسندگی", "تهیه", "صورت", "زودی", "همراه", "بازیگری")
    private val kindWords = setOf("فیلم", "سریال", "سینمایی", "انیمیشن", "مستند", "برنامه", "movie", "series", "film")
    private val afterShortTitle = setOf("قسمت", "فصل", "رسمی", "تیزر", "تریلر", "انونس", "movie", "series", "film")

    private val rejectedPhrases = listOf("فیلم کوتاه", "اهنگ", "موزیک", "کلیپ", "دوبله", "پشت صحنه", "واکنش", "نقد", "بررسی")

    /**
     * True when [video] is this title's teaser. [title] may be Persian or Latin; Latin titles
     * are only trusted inside channels that publish both forms (see [IranianTrailerSources]).
     */
    fun accepts(title: String, kind: CatalogKind, video: Video, allowLatin: Boolean = false): Boolean {
        val t = words(title)
        if (t.isEmpty()) return false
        if (!allowLatin && !hasPersian(title)) return false
        if (video.durationSeconds !in 12..300) return false
        val v = words(video.title)
        if (v.none { it in teaserWords } && !video.title.contains("پیش نمایش") &&
            !video.title.contains("پیش‌نمایش")) return false
        val joined = v.joinToString(" ")
        if (rejectedPhrases.any { joined.contains(it) }) return false
        if (kind == CatalogKind.MOVIE && ("سریال" in v || "series" in v)) return false
        if (kind == CatalogKind.SERIES && ("فیلم" in v || "movie" in v) &&
            "سریال" !in v && "series" !in v) return false
        // Channels write "Persian | English"; each side is its own title.
        return video.title.split('|').any { findTitle(t, words(it)) }
    }

    private fun findTitle(t: List<String>, v: List<String>): Boolean {
        for (i in 0..v.size - t.size) {
            if (v.subList(i, i + t.size) != t) continue
            val before = v.getOrNull(i - 1)
            val after = v.getOrNull(i + t.size)
            // "تیزر نمایش X" is a stage play; only "پیش نمایش" (a preview) is a film's own.
            val stagePlay = before == "نمایش" && v.getOrNull(i - 2) != "پیش"
            val beforeOk = (before == null || before in beforeTitle) && !stagePlay
            // A Persian title may be followed by its English name ("تیزر فیلم سوختن Burning").
            // "و" is not allowed after it: "نه و پنج دقیقه" is another film than «نه».
            val afterOk = after == null || after in afterTitle || after.all { it.isDigit() } ||
                after.all { it in 'a'..'z' } && t.any(::hasPersian)
            // "X به کارگردانی …" credits the film; "نه به اعتیاد" is another title.
            val otherTitle = after == "به" && v.getOrNull(i + t.size + 1) !in creditAfterTo
            // A one-word title is also an everyday word: "تیزر کامیون جدید فورس" sells a truck.
            // Unless the video calls it a film or series, only a number, season or teaser word
            // may follow. A very short word ("نه", "یل") needs both.
            val named = before in kindWords
            val closed = after == null || after in afterShortTitle || after.all { it.isDigit() }
            val vague = t.size == 1 && if (t[0].length <= 3) !(named && closed) else !(named || closed)
            if (beforeOk && afterOk && !otherTitle && !vague) return true
        }
        return false
    }

    /** The video itself calls the title a film or series ("تیزر فیلم X"): the surest match. */
    fun namesKind(title: String, video: Video): Boolean {
        val t = words(title)
        return t.isNotEmpty() && video.title.split('|').any { side ->
            val v = words(side)
            (1..v.size - t.size).any { i -> v[i - 1] in kindWords && v.subList(i, i + t.size) == t }
        }
    }

    private val trustedChannels = setOf(
        "filimo", "filimoshot", "namava", "cinematicket", "salamcinama", "cinema120.ir",
        "filmnet", "televika", "televikacom", "boxofficeiran", "filmnoma", "honartajrobeh"
    )

    /** Higher is better: trusted channel, official flag, "رسمی", then views. */
    fun rank(video: Video): Long {
        var score = 0L
        if (video.channel.lowercase() in trustedChannels) score += 3
        if (video.official) score += 2
        if (video.title.contains("رسمی")) score += 1
        return score * 1_000_000_000_000L + video.views.coerceIn(0L, 999_999_999_999L)
    }
}
