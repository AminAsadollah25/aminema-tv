package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.CatalogSection
import com.amin.tvos.data.model.SourceVariant
import com.amin.tvos.data.model.SpotlightItem

/**
 * Finds the FarsiLand page of a ParsiFlix series opened from Home, where a card holds one site's
 * record only. Search already groups both. ParsiFlix stays the source that plays; the second one
 * feeds [FresherEpisodes] and the source chooser.
 */
internal object IranianSecondSource {
    private const val MAIN = "parsiflix"
    private const val SECOND = "farsiland"

    fun attach(
        item: SpotlightItem,
        sections: List<CatalogSection>,
        providerNames: Map<String, String>
    ): SpotlightItem {
        if (item.serviceId != MAIN || item.kind != CatalogKind.SERIES ||
            item.sourceVariants.any { it.providerId == SECOND }) return item
        val own = CatalogItem(title = item.title, kind = item.kind, contentUrl = item.contentUrl,
            posterUrl = item.posterUrl, serviceId = item.serviceId, year = item.year)
        val other = find(own, sections) ?: return item
        fun variant(of: CatalogItem) = SourceVariant(of.serviceId, providerNames[of.serviceId].orEmpty(), of)
        return item.copy(sourceVariants = item.sourceVariants.ifEmpty { listOf(variant(own)) } + variant(other))
    }

    /** The other way round: ParsiFlix's record of a FarsiLand series, when both are known to match. */
    fun mainPage(item: CatalogItem, sections: List<CatalogSection>): CatalogItem? {
        if (item.serviceId != SECOND || item.kind != CatalogKind.SERIES) return null
        return sections.firstOrNull { it.serviceId == MAIN }?.let { it.series.asSequence() + it.all }.orEmpty()
            .filter { it.kind == CatalogKind.SERIES }
            .firstOrNull { main ->
                IranianVerifiedPairs.matches(main, item) || !IranianVerifiedPairs.isPaired(main) &&
                    !IranianVerifiedPairs.isPaired(item) && find(main, sections)
                        ?.let { ContentMetadataPolicy.isSameTopLevelPage(it.contentUrl, item.contentUrl) } == true
            }
    }

    fun find(item: CatalogItem, sections: List<CatalogSection>): CatalogItem? {
        val listed = sections.firstOrNull { it.serviceId == SECOND }
            ?.let { it.series.asSequence() + it.all }.orEmpty()
            .filter { it.kind == CatalogKind.SERIES }
        IranianVerifiedPairs.farsiLandPage(item)?.let { page ->
            // The cached list is a window; a checked pair is valid without it.
            return listed.firstOrNull { ContentMetadataPolicy.isSameTopLevelPage(it.contentUrl, page) }
                ?: CatalogItem(title = item.title, kind = item.kind, contentUrl = page, serviceId = SECOND,
                    year = FarsiLandNames.of(page)?.year.orEmpty())
        }
        val title = CanonicalText.normalizeTitle(item.title).ifBlank { return null }
        val year = CanonicalText.normalizeYear(item.year).toIntOrNull() ?: return null
        // One candidate or none: two series of the same name and year cannot be told apart.
        return listed.filter { CanonicalText.normalizeTitle(it.title) == title && !IranianVerifiedPairs.isPaired(it) }
            .filter { other ->
                CanonicalText.normalizeYear(other.year).toIntOrNull()?.let { kotlin.math.abs(it - year) <= 1 } == true
            }
            .distinctBy { ContentMetadataPolicy.canonicalContentUrl(it.contentUrl) }
            .toList().singleOrNull()
    }
}
