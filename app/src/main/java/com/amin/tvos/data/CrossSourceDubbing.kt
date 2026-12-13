package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogSection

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
