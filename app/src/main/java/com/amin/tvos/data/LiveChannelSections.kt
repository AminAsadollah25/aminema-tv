package com.amin.tvos.data

/** Navigation groups, ordered for a Persian-language TV audience. */
enum class LiveChannelCategory(val id: String, val label: String) {
    IRIB("irib", "صداوسیما · سراسری"),
    REGIONAL("regional", "شبکه‌های استانی"),
    GEM("gem", "گروه جم"),
    PERSIANA("persiana", "گروه پرشیانا"),
    PERSIAN_MOVIES("persian_movies", "فیلم و سریال"),
    PERSIAN_NEWS("persian_news", "خبری فارسی"),
    PERSIAN_MUSIC("persian_music", "موسیقی فارسی"),
    PERSIAN_SPORT("persian_sport", "ورزشی فارسی"),
    PERSIAN_KIDS("persian_kids", "کودک و خانواده"),
    PERSIAN_GENERAL("persian", "سایر شبکه‌های فارسی"),
    WORLD_MOVIES("movies", "فیلم و سریال خارجی"),
    WORLD_GENERAL("world_general", "شبکه‌های عمومی"),
    WORLD_SPORT("sport", "ورزش جهان"),
    WORLD_MUSIC("music", "موسیقی جهان"),
    WORLD_DOCUMENTARY("documentary", "مستند و دانستنی"),
    WORLD_NEWS("news", "خبرهای جهان"),
    WORLD_KIDS("kids", "کودک جهان"),
    OTHER("other", "سایر شبکه‌ها")
}

data class LiveChannelSection(
    val category: LiveChannelCategory,
    val stations: List<LiveStation>
)

enum class LiveChannelScope(val label: String) {
    IRAN_FA("ایرانی"), ENGLISH("انگلیسی"), DUTCH("هلندی"), ALL("همهٔ شبکه‌ها")
}

fun liveChannelMatchesScope(source: LiveChannelSource, scope: LiveChannelScope): Boolean {
    val country = source.channel.countryCode.trim()
    val language = source.channel.languageCode.trim()
    return when (scope) {
        LiveChannelScope.ALL -> true
        LiveChannelScope.ENGLISH -> language.equals("en", ignoreCase = true)
        LiveChannelScope.DUTCH -> language.equals("nl", ignoreCase = true)
        LiveChannelScope.IRAN_FA -> {
            val category = liveChannelCategory(source)
            (language.isBlank() && country.equals("IR", ignoreCase = true)) || language.equals("fa", ignoreCase = true) ||
                category == LiveChannelCategory.GEM || category == LiveChannelCategory.PERSIANA ||
                category == LiveChannelCategory.IRIB || category == LiveChannelCategory.REGIONAL ||
                category == LiveChannelCategory.PERSIAN_GENERAL || category.id.startsWith("persian_")
        }
    }
}

private val gemBrand = Regex("""^(?:gem|جم)(?:[\s\u200c_-]|$)""", RegexOption.IGNORE_CASE)
private val persianaBrand = Regex("""^(?:persiana|پرشیانا)(?:[\s\u200c_-]|$)""", RegexOption.IGNORE_CASE)
private val gemOrder = listOf(
    "gemtv", "gemseries", "gemseriesplus", "gemfilm", "gemsport", "gemriver", "gemrubix"
).withIndex().associate { it.value to it.index }

// Exact slugs from the bundled provider catalog; unidentified Persian channels
// remain in the general group rather than being classified by a keyword guess.
private val persianCategoriesBySlug = buildMap<String, LiveChannelCategory> {
    fun add(category: LiveChannelCategory, vararg slugs: String) {
        slugs.forEach { put(it, category) }
    }

    add(
        LiveChannelCategory.PERSIAN_MOVIES,
        "ekran-movies", "t2-movies", "mbc-persia", "fx-tv-1", "fx-tv-2", "cinex",
        "ava-series", "afra-film", "afra-series", "arax-tv", "meta-film",
        "cafe-film", "grand-cinema", "cine-film-farsi", "247-box", "ifilm-farsi"
    )
    add(
        LiveChannelCategory.PERSIAN_NEWS,
        "pars-tv", "iran-international-tv", "iran-wire-tv", "irane-farda", "radio-farda-tv",
        "bbc-persian", "voa-persian", "khabarbin-tv", "euronews-farsi"
    )
    add(
        LiveChannelCategory.PERSIAN_MUSIC,
        "avang-tv", "radio-javan-tv", "pmc", "navahang-tv", "sun-music", "afn-music",
        "mifa-music", "mifa-music-plus", "afn-tv", "pmc-royale"
    )
    add(LiveChannelCategory.PERSIAN_SPORT, "grand-sport", "aio-sport")
    add(LiveChannelCategory.PERSIAN_KIDS, "ava-family", "4u-family", "grand-toon")
}

private val categoriesById = LiveChannelCategory.entries.associateBy { it.id }

private val nationalChannelLabels = linkedMapOf(
    "shabake-1" to "شبکه یک", "shabake-2" to "شبکه دو", "shabakeh-3" to "شبکه سه",
    "shabake-4" to "شبکه چهار", "shabake-5" to "شبکه پنج",
    "shabake-varzesh" to "شبکه ورزش", "shabake-khabar" to "شبکه خبر",
    "namayesh" to "نمایش", "tamasha" to "تماشا", "nasim" to "نسیم", "ifilm-farsi" to "آی‌فیلم",
    "pooya" to "پویا", "roya" to "رویا", "mostanad" to "مستند", "omid" to "امید", "amouzesh" to "آموزش",
    "ofogh" to "افق", "salamat" to "سلامت", "quran" to "قرآن", "shabake-khabar-2" to "خبر ۲"
)
private val nationalOrder = nationalChannelLabels.keys.withIndex().associate { it.value to it.index }
private fun canonicalSlug(source: LiveChannelSource): String =
    source.channel.id.lowercase().removePrefix(source.service.id.lowercase() + "-")

fun localizedLiveName(source: LiveChannelSource): String =
    nationalChannelLabels[canonicalSlug(source)] ?: source.channel.name

fun liveChannelCategory(source: LiveChannelSource): LiveChannelCategory {
    val channel = source.channel
    val slug = canonicalSlug(source)
    val name = channel.name.trimStart()
    // Both routes for a branded channel belong to the same group, irrespective
    // of which provider won the existing health-based deduplication.
    if (slug.startsWith("gem-") || gemBrand.containsMatchIn(name)) return LiveChannelCategory.GEM
    if (slug.startsWith("persiana-") || persianaBrand.containsMatchIn(name)) {
        return LiveChannelCategory.PERSIANA
    }
    val categoryId = channel.category.trim().lowercase()
    if (slug in nationalChannelLabels) return LiveChannelCategory.IRIB
    if (slug == "ifilm-english") return LiveChannelCategory.WORLD_MOVIES
    // The old IRIB bucket also held unrelated religious and foreign-language stations.
    if (categoryId == "irib") return LiveChannelCategory.OTHER
    // Built-in, verified slugs are more specific than old generic provider buckets.
    return persianCategoriesBySlug[slug] ?: categoriesById[categoryId] ?: LiveChannelCategory.OTHER
}

/** Group an already deduplicated catalog without changing provider precedence. */
fun liveChannelSections(stations: List<LiveStation>, scope: LiveChannelScope): List<LiveChannelSection> {
    val grouped = stations.groupBy { liveChannelCategory(it.primary) }
    val spotlight = when (scope) {
        LiveChannelScope.ENGLISH -> listOf(LiveChannelCategory.WORLD_MOVIES, LiveChannelCategory.WORLD_NEWS)
        LiveChannelScope.DUTCH -> listOf(LiveChannelCategory.WORLD_GENERAL, LiveChannelCategory.WORLD_NEWS, LiveChannelCategory.WORLD_MUSIC)
        else -> emptyList()
    }
    return (spotlight + LiveChannelCategory.entries).distinct().mapNotNull { category ->
        val matched = grouped[category] ?: return@mapNotNull null
        val ordered = when (category) {
            LiveChannelCategory.GEM -> matched.sortedBy { gemOrder[normalizeLiveName(it.primary.channel.name)] ?: Int.MAX_VALUE }
            LiveChannelCategory.IRIB -> matched.sortedBy { nationalOrder[canonicalSlug(it.primary)] ?: Int.MAX_VALUE }
            else -> if (scope == LiveChannelScope.ENGLISH) matched.sortedBy { it.primary.channel.countryCode != "US" } else matched
        }
        LiveChannelSection(category, ordered)
    }
}
