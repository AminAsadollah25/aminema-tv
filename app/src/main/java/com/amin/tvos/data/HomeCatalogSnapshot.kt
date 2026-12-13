package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogSection
import kotlinx.serialization.Serializable

/** Disposable projection, never the source of truth for Library or pagination. */
@Serializable
internal data class HomeCatalogSnapshot(
    val schemaVersion: Int = 1,
    val sourceLength: Long,
    val sourceModified: Long,
    val sections: List<CatalogSection>,
    /**
     * Revision of the projection rules. Older files never wrote it, so they read back as 0
     * and are rebuilt; 2 = editorial picks kept whole for the Home slideshow.
     */
    val projection: Int = 0
) {
    fun matchesSource(length: Long, modified: Long): Boolean =
        schemaVersion == 1 && projection == HOME_PROJECTION && sourceLength == length && sourceModified == modified
}

/** Keeps provider order, kind, artwork and metadata; nothing in the full cache is trimmed. */
internal fun compactHomeSections(sections: List<CatalogSection>): List<CatalogSection> =
    sections.map { section ->
        section.copy(
            all = section.all.take(24),
            movies = section.movies.take(24),
            series = section.series.take(24),
            popularSeries = section.popularSeries.take(12),
            curatedMovies = section.curatedMovies.take(48), // at least two provider pages on Home
            featured = section.featured.take(MAX_HOME_FEATURED) // every editorial pick goes into the Home slideshow
        )
    }

/** Provider editorial picks are a short list (about 6 to 12); the cap only guards against a broken page. */
private const val MAX_HOME_FEATURED = 40

internal const val HOME_PROJECTION = 2
