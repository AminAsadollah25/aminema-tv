package com.amin.tvos.data

import com.amin.tvos.data.model.Episode
import com.amin.tvos.data.model.Season
import com.amin.tvos.data.model.SeriesEdition
import com.amin.tvos.data.model.SourceVariant
import com.amin.tvos.data.model.SpotlightItem

/**
 * ParsiFlix stays the main source of an Iranian series, but FarsiLand sometimes has the newest
 * episode earlier. Only what ParsiFlix does not have yet is added, and it plays from FarsiLand.
 */
object FresherEpisodes {
    private const val MAIN = "parsiflix"
    private const val SECOND = "farsiland"
    private val ordinals = listOf("اول", "دوم", "سوم", "چهارم", "پنجم", "ششم", "هفتم", "هشتم", "نهم", "دهم")
    private val number = Regex("[0-9]+")

    /** The same series on the second site, when this page plays from the main one. */
    fun secondSource(item: SpotlightItem): SourceVariant? =
        if (item.serviceId != MAIN) null
        else item.sourceVariants.firstOrNull { it.providerId == SECOND && it.item.kind == item.kind }

    /**
     * Adds newer episodes to the last season, and whole newer seasons. Both sites must agree on
     * the numbering first: the second site has to know our newest episode under the same season
     * and number. Otherwise the lists are split differently and nothing is added.
     */
    fun merge(main: List<SeriesEdition>, second: List<SeriesEdition>, source: SourceVariant): List<SeriesEdition> {
        val edition = main.firstOrNull { it.isDefault } ?: main.firstOrNull() ?: return main
        val ours = numbered(edition.seasons) ?: return main
        val theirs = numbered(second.firstOrNull()?.seasons.orEmpty()) ?: return main
        val lastNumber = ours.keys.maxOrNull() ?: return main
        val lastSeason = ours.getValue(lastNumber)
        val newest = lastSeason.episodes.mapNotNull(::episodeNumber).maxOrNull() ?: return main
        val sameSeason = theirs[lastNumber]?.episodes.orEmpty()
        if (sameSeason.none { episodeNumber(it) == newest }) return main

        fun fromSecond(episodes: List<Episode>) = episodes.filter { it.isAvailableOnline }.map {
            it.copy(sourceId = source.providerId, sourceName = source.providerName, sourceUrl = source.item.contentUrl)
        }
        val added = fromSecond(sameSeason.filter { (episodeNumber(it) ?: 0) > newest }.sortedBy(::episodeNumber))
        val newSeasons = theirs.filterKeys { it > lastNumber }.toSortedMap().mapNotNull { (n, season) ->
            season.copy(id = "$SECOND-$n", episodes = fromSecond(season.episodes)).takeIf { it.episodes.isNotEmpty() }
        }
        if (added.isEmpty() && newSeasons.isEmpty()) return main
        val merged = edition.copy(seasons = edition.seasons.map {
            if (it === lastSeason) it.copy(episodes = it.episodes + added) else it
        } + newSeasons)
        return main.map { if (it === edition) merged else it }
    }

    /** Seasons by number, or null when a number is unclear or used twice. */
    private fun numbered(seasons: List<Season>): Map<Int, Season>? {
        val filled = seasons.filter { it.episodes.isNotEmpty() }
        val result = filled.associateBy { seasonNumber(it.name) ?: if (filled.size == 1) 1 else return null }
        return result.takeIf { it.size == filled.size && it.isNotEmpty() }
    }

    internal fun seasonNumber(name: String): Int? {
        val text = latin(name)
        number.find(text)?.let { return it.value.toIntOrNull() }
        return text.split(Regex("\\s+")).firstNotNullOfOrNull { word -> ordinals.indexOf(word).takeIf { it >= 0 } }?.plus(1)
    }

    private fun latin(text: String) = text.map { it.digitToIntOrNull()?.digitToChar() ?: it }.joinToString("")

    private fun episodeNumber(episode: Episode): Int? =
        number.find(latin(episode.title))?.value?.toIntOrNull()
}

/** The page to play [episode] from: normally this one, else the site that had the episode first. */
fun SpotlightItem.sourceOf(episode: Episode): SpotlightItem =
    if (episode.sourceId.isBlank() || episode.sourceUrl.isBlank()) this
    else copy(serviceId = episode.sourceId, serviceName = episode.sourceName, contentUrl = episode.sourceUrl)
