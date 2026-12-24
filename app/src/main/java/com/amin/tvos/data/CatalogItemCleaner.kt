package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.PersonRef

/**
 * Keeps old JSON caches visually clean after parser rules improve.
 *
 * The whole archive passes through here on every cold start and nearly every row is already
 * clean. Such a row is recognised by a plain character scan and returned as the same object;
 * only a row that really needs repair pays for the regular expressions and the copies.
 */
internal object CatalogItemCleaner {
    private val WHITESPACE = Regex("""\s+""")
    private val IMDB_ID = Regex("""tt\d{5,12}""")
    private val GENRE_PREFIX = Regex("""^(?:ژانر|Genre)\s*:\s*""", RegexOption.IGNORE_CASE)

    fun clean(item: CatalogItem): CatalogItem =
        FarsiLandNames.localize(if (isClean(item)) item else repair(item))

    internal fun isClean(item: CatalogItem): Boolean =
        (item.imdbId.isEmpty() || IMDB_ID.matches(item.imdbId)) &&
            item.maxQualityHeight in 0..4_320 &&
            isCleanText(item.qualityLabel, 32) &&
            isCleanText(item.country, 60) &&
            isCleanText(item.language, 60) &&
            areCleanGenres(item.genres) &&
            areCleanPeople(item.directors, 3) &&
            areCleanPeople(item.cast, 6)

    internal fun repair(item: CatalogItem): CatalogItem =
        item.copy(
            imdbId = item.imdbId.trim()
                .takeIf { IMDB_ID.matches(it) }
                .orEmpty(),
            maxQualityHeight = item.maxQualityHeight.coerceIn(0, 4_320),
            qualityLabel = cleanText(item.qualityLabel, 32),
            country = cleanText(item.country, 60),
            language = cleanText(item.language, 60),
            genres = item.genres
                .map { it.replace(WHITESPACE, " ").trim().replace(GENRE_PREFIX, "") }
                .filter { it.isNotBlank() }
                .distinct()
                .take(4),
            directors = cleanPeople(item.directors, 3),
            cast = cleanPeople(item.cast, 6)
        )

    fun cleanText(value: String, limit: Int): String =
        value.replace(WHITESPACE, " ").trim().take(limit)

    private fun cleanPeople(people: List<PersonRef>, limit: Int) = people
        .map { it.copy(name = it.name.replace(WHITESPACE, " ").trim()) }
        .filter { it.name.isNotBlank() }
        .distinctBy { it.name.lowercase() }
        .take(limit)

    /** Only single, interior, ordinary spaces: exactly what [cleanText] would leave untouched. */
    private fun isCleanText(value: String, limit: Int = Int.MAX_VALUE): Boolean {
        if (value.length > limit) return false
        var previousWasSpace = true
        for (char in value) {
            if (char == ' ') {
                if (previousWasSpace) return false
                previousWasSpace = true
            } else {
                if (char.isWhitespace()) return false
                previousWasSpace = false
            }
        }
        return value.isEmpty() || !previousWasSpace
    }

    private fun areCleanGenres(genres: List<String>): Boolean =
        genres.isEmpty() || genres.size <= 4 &&
            // A colon may be the legacy "Genre:" prefix; let the real rule decide.
            genres.all { it.isNotEmpty() && ':' !in it && isCleanText(it) } &&
            (genres.size == 1 || genres.toHashSet().size == genres.size)

    private fun areCleanPeople(people: List<PersonRef>, limit: Int): Boolean =
        people.isEmpty() || people.size <= limit &&
            people.all { it.name.isNotEmpty() && isCleanText(it.name) } &&
            (people.size == 1 || people.mapTo(HashSet()) { it.name.lowercase() }.size == people.size)
}
