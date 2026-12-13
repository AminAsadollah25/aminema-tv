package com.amin.tvos.data

import com.amin.tvos.data.model.CanonicalMedia
import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogSection
import com.amin.tvos.data.model.TitleMetadata

/**
 * A list can come from one site (FilmRooz's own picks, say) while the Persian dub of the same
 * title is only on the other site. This marks a title dubbed when FilmRooz or MyMoviz has a
 * dubbed record of it in the cache: same IMDb id, or the same kind and normalised title with a year at most
 * one apart (the drift the canonical matcher also accepts). Nothing is fetched.
 */
object CrossSourceDubbing {
    fun mark(items: List<CatalogItem>, sections: List<CatalogSection>): List<CatalogItem> {
        if (items.isEmpty()) return items
        val dubbed = HashSet<String>()
        sections.asSequence()
            .filter { it.serviceId in DUB_SOURCES }
            .flatMap { section ->
                section.all.asSequence() + section.movies + section.series +
                    section.curatedMovies + section.popularSeries
            }
            .filter { it.hasPersianDub }
            .forEach { item -> keys(item).forEach(dubbed::add) }
        if (dubbed.isEmpty()) return items
        return items.map { item ->
            if (item.hasPersianDub || lookups(item).none(dubbed::contains)) item
            else item.copy(hasPersianDub = true)
        }
    }

    private val DUB_SOURCES = setOf("filmrooz", "mymoviz")

    private fun keys(item: CatalogItem): List<String> = buildList {
        item.imdbId.trim().lowercase().takeIf { it.isNotBlank() }?.let { add("imdb:$it") }
        titleKey(item, year(item))?.let(::add)
    }

    private fun lookups(item: CatalogItem): List<String> = buildList {
        item.imdbId.trim().lowercase().takeIf { it.isNotBlank() }?.let { add("imdb:$it") }
        val year = year(item).toIntOrNull()
        if (year == null) titleKey(item, "")?.let(::add)
        else for (candidate in year - 1..year + 1) titleKey(item, candidate.toString())?.let(::add)
    }

    private fun year(item: CatalogItem): String =
        CanonicalText.normalizeYear(item.year.ifBlank { CanonicalText.extractYear(item.title) })

    private fun titleKey(item: CatalogItem, year: String): String? =
        CanonicalText.normalizeTitle(item.title).takeIf { it.isNotBlank() }
            ?.let { "title:${item.kind}:$it:$year" }
}

/**
 * Finds the same title on the other site for a page opened from a list that holds only one
 * site's records (FilmRooz's picks, say), so the title page can offer both sources. The full
 * cached lists of FilmRooz and MyMoviz are indexed by kind and normalised title; the actual
 * decision is the canonical matcher's own (IMDb, title + year with one year of drift, credits).
 */
object CrossSourceTitles {
    private val SOURCES = setOf("filmrooz", "mymoviz")

    fun index(sections: List<CatalogSection>): Map<String, List<CatalogItem>> {
        val byKey = HashMap<String, LinkedHashMap<String, CatalogItem>>()
        sections.asSequence()
            .filter { it.serviceId in SOURCES }
            .flatMap { section ->
                section.all.asSequence() + section.movies + section.series +
                    section.curatedMovies + section.popularSeries
            }
            .forEach { item ->
                val key = key(item) ?: return@forEach
                byKey.getOrPut(key) { LinkedHashMap() }
                    .putIfAbsent(ContentMetadataPolicy.canonicalContentUrl(item.contentUrl), item)
            }
        return byKey.mapValues { it.value.values.toList() }
    }

    /** A wider group for [item] when [current] has fewer than two providers; else null. */
    fun widen(
        item: CatalogItem,
        current: CanonicalMedia?,
        index: Map<String, List<CatalogItem>>,
        metadataByUrl: Map<String, TitleMetadata>,
        providerNames: Map<String, String>
    ): CanonicalMedia? {
        if (current != null && current.variants.map { it.providerId }.distinct().size > 1) return null
        if (item.serviceId !in SOURCES) return null
        val others = index[key(item) ?: return null].orEmpty().filter { it.serviceId != item.serviceId }
        if (others.isEmpty()) return null
        val own = current?.variants?.map { it.item } ?: listOf(item)
        return CanonicalLibrary.canonicalize(own + others, metadataByUrl, providerNames, preferFilmRooz = true)
            .firstOrNull { group ->
                group.variants.any { ContentMetadataPolicy.isSameTopLevelPage(it.item.contentUrl, item.contentUrl) }
            }
            ?.takeIf { group -> group.variants.map { it.providerId }.distinct().size > 1 }
    }

    private fun key(item: CatalogItem): String? =
        CanonicalText.normalizeTitle(item.title).takeIf { it.isNotBlank() }?.let { "${item.kind}:$it" }
}
