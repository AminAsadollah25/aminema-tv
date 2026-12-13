package com.amin.tvos.ui.metadata

/** Small presentation-only translations for common provider/Wikidata genre labels. */
fun String.toPersianMetadataLabel(): String {
    val normalized = trim()
        .lowercase()
        .replace('_', ' ')
        .replace('-', ' ')
        .replace(Regex("""\s+"""), " ")
    return PERSIAN_METADATA_LABELS[normalized] ?: trim()
}

/** One name per genre for filters: every site has its own wording, and some join two genres. */
fun String.toGenreNames(): List<String> =
    GENRE_PAIRS[genreKey(this)]
        ?: listOf(toPersianMetadataLabel().let { GENRE_ALIASES[genreKey(it)] ?: it })

private fun genreKey(value: String): String =
    value.replace('\u200c', ' ').replace('-', ' ').replace('ي', 'ی').replace('ك', 'ک')
        .replace(Regex("""\s+"""), " ").trim()

private val GENRE_PAIRS = mapOf(
    "اکشن و ماجراجویی" to listOf("اکشن", "ماجراجویی"),
    "علمی تخیلی و فانتزی" to listOf("علمی‌تخیلی", "فانتزی"),
    "جنگ و سیاست" to listOf("جنگی")
)

private val GENRE_ALIASES = mapOf(
    "هیجان انگیز" to "هیجان‌انگیز",
    "دلهره آور" to "هیجان‌انگیز",
    "رازآلود" to "معمایی",
    "علمی تخیلی" to "علمی‌تخیلی",
    "زندگی نامه" to "زندگی‌نامه",
    "بیوگرافی" to "زندگی‌نامه",
    "موزیک" to "موسیقی",
    "فیلم کوتاه" to "کوتاه",
    "فیلم اکشن" to "اکشن",
    "فیلم کمدی" to "کمدی",
    "فیلم درام" to "درام"
)

private val PERSIAN_METADATA_LABELS = mapOf(
    "action" to "اکشن",
    "adventure" to "ماجراجویی",
    "animation" to "انیمیشن",
    "biography" to "زندگی‌نامه",
    "comedy" to "کمدی",
    "crime" to "جنایی",
    "documentary" to "مستند",
    "drama" to "درام",
    "family" to "خانوادگی",
    "fantasy" to "فانتزی",
    "game show" to "مسابقه",
    "history" to "تاریخی",
    "horror" to "ترسناک",
    "music" to "موسیقی",
    "musical" to "موزیکال",
    "mystery" to "معمایی",
    "reality tv" to "رئالیتی‌شو",
    "romance" to "عاشقانه",
    "romantic comedy film" to "کمدی عاشقانه",
    "sci fi" to "علمی‌تخیلی",
    "science fiction" to "علمی‌تخیلی",
    "short" to "کوتاه",
    "short film" to "فیلم کوتاه",
    "slice of life" to "برشی از زندگی",
    "social" to "اجتماعی",
    "sport" to "ورزشی",
    "thriller" to "دلهره‌آور",
    "war" to "جنگی",
    "western" to "وسترن",
    "kids" to "کودک",
    "farsi film" to "فیلم ایرانی",
    "drama television series" to "سریال درام"
)
