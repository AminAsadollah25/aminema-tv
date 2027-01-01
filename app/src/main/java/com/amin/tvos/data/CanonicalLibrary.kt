package com.amin.tvos.data

import com.amin.tvos.data.model.CanonicalMatchConfidence
import com.amin.tvos.data.model.CanonicalMedia
import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.PersonRef
import com.amin.tvos.data.model.SearchResult
import com.amin.tvos.data.model.SourceVariant
import com.amin.tvos.data.model.TitleMetadata
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import java.util.IdentityHashMap

/**
 * Conservative, provider-agnostic identity matching for the canonical Aminema library.
 *
 * A title string alone is never enough to merge two providers. The matcher requires a stable
 * public id, title+year+kind, or title+kind plus verified credit overlap. Ambiguous records stay
 * separate, which is less pretty than a false merge but far safer on a TV library.
 */
object CanonicalLibrary {

    fun fromSearchResults(
        results: List<SearchResult>,
        metadataByUrl: Map<String, TitleMetadata> = emptyMap(),
        providerNames: Map<String, String> = emptyMap()
    ): List<CanonicalMedia> = canonicalize(
        items = results.map { result ->
            CatalogItem(
                title = CanonicalText.displayTitle(result.title),
                kind = result.kind,
                contentUrl = result.contentUrl,
                posterUrl = result.posterUrl,
                serviceId = result.serviceId,
                year = result.year.ifBlank { CanonicalText.extractYear(result.title) },
                imdbId = result.imdbId,
                hasPersianDub = result.hasPersianDub,
                hasPersianSubtitle = result.hasPersianSubtitle,
                maxQualityHeight = result.maxQualityHeight,
                qualityLabel = result.qualityLabel
            )
        },
        metadataByUrl = metadataByUrl,
        providerNames = providerNames
    )

    /**
     * Interleaves each provider's own latest order, then collapses verified duplicates.
     * Home therefore gives both providers a fair chance without claiming a cross-site
     * publication timestamp that neither catalogue exposes consistently.
     */
    fun mergeLatest(
        providerLists: List<List<CatalogItem>>,
        metadataByUrl: Map<String, TitleMetadata> = emptyMap(),
        providerNames: Map<String, String> = emptyMap(),
        limit: Int = 24,
        providerItemLimit: Int? = null,
        preferFilmRooz: Boolean = false
    ): List<CanonicalMedia> {
        if (limit <= 0) return emptyList()
        val windows = if (providerItemLimit != null) {
            providerLists.map { it.take(providerItemLimit.coerceAtLeast(0)) }
        } else providerLists
        val balanced = buildList {
            val maxSize = windows.maxOfOrNull(List<CatalogItem>::size) ?: 0
            for (index in 0 until maxSize) {
                windows.forEach { list -> list.getOrNull(index)?.let(::add) }
            }
        }
        return canonicalize(balanced, metadataByUrl, providerNames, preferFilmRooz).take(limit)
    }

    // Cached and fresh observations of a page carry complementary evidence.
    internal fun combinePages(items: List<CatalogItem>): List<CatalogItem> {
        val pages = linkedMapOf<Triple<String, CatalogKind, String>, CatalogItem>()
        for (item in items) {
            if (item.title.isBlank() || item.contentUrl.isBlank()) continue
            val key = Triple(item.serviceId, item.kind, ContentMetadataPolicy.canonicalContentUrl(item.contentUrl))
            val old = pages[key]
            pages[key] = if (old == null) item else old.mergeDisplay(item)
        }
        return pages.values.toList()
    }

    fun canonicalize(
        items: List<CatalogItem>,
        metadataByUrl: Map<String, TitleMetadata> = emptyMap(),
        providerNames: Map<String, String> = emptyMap(),
        preferFilmRooz: Boolean = false
    ): List<CanonicalMedia> {
        val variants = combinePages(items)
            .filter { it.title.isNotBlank() && it.contentUrl.isNotBlank() }
            .map { raw ->
                val urlKey = ContentMetadataPolicy.canonicalContentUrl(raw.contentUrl)
                val metadata = metadataByUrl[urlKey]
                SourceVariant(
                    providerId = raw.serviceId,
                    providerName = providerNames[raw.serviceId].orEmpty(),
                    item = raw.withMetadata(metadata),
                    imdbId = raw.imdbId.ifBlank { metadata?.imdbId.orEmpty() }
                )
            }

        // Pairwise matching must not parse the same URL or normalise the same title
        // thousands of times. Facts live only for this pass, with no persistent cache.
        val facts = IdentityHashMap<SourceVariant, MatchFacts>()
        variants.forEach { facts[it] = MatchFacts(it) }
        val groups = mutableListOf<MutableGroup>()
        val index = HashMap<String, MutableList<Int>>()
        variants.forEach { candidate ->
            var bestGroup: MutableGroup? = null
            var bestConfidence = CanonicalMatchConfidence.INDEPENDENT
            // Preserve the first group on ties, as maxByOrNull did, without allocating
            // a temporary list and Pair for every candidate/group comparison.
            val f = facts.getValue(candidate)
            val keys = buildList {
                add("url:" + f.url)
                if (f.imdb.isNotBlank()) add("id:" + f.imdb)
                add("title:" + f.title)
                if (f.core.isNotBlank()) add("title:" + f.core)
                if (candidate.providerId == "parsiflix" || candidate.providerId == "farsiland") add("iran")
            }
            val candidates = sortedSetOf<Int>()
            keys.forEach { key -> index[key]?.let { candidates.addAll(it) } }
            var selectedIndex = groups.size
            candidates.forEach { i ->
                val group = groups[i]
                val confidence = group.bestConfidence(candidate, facts)
                if (confidence.rank > bestConfidence.rank) {
                    selectedIndex = i
                    bestGroup = group
                    bestConfidence = confidence
                }
            }
            keys.forEach { index.getOrPut(it) { mutableListOf() }.add(selectedIndex) }
            val selected = bestGroup
            if (selected == null) {
                groups += MutableGroup(mutableListOf(candidate))
            } else {
                selected.variants += candidate
                selected.confidence = maxConfidence(selected.confidence, bestConfidence)
            }
        }

        return groups.map { it.toCanonical(preferFilmRooz) }
    }

    private class MutableGroup(
        val variants: MutableList<SourceVariant>,
        var confidence: CanonicalMatchConfidence = CanonicalMatchConfidence.INDEPENDENT
    ) {
        fun bestConfidence(
            candidate: SourceVariant,
            facts: Map<SourceVariant, MatchFacts>
        ): CanonicalMatchConfidence {
            val candidateImdb = facts.getValue(candidate).imdb
            // Never allow a no-id bridge to transitively join two contradictory IMDb ids.
            if (candidateImdb.isNotBlank() && variants.any {
                val imdb = facts.getValue(it).imdb
                imdb.isNotBlank() && imdb != candidateImdb
            }) {
                return CanonicalMatchConfidence.INDEPENDENT
            }
            var best = CanonicalMatchConfidence.INDEPENDENT
            variants.forEach { existing ->
                best = maxConfidence(best, match(existing, candidate, facts))
            }
            return best
        }

        fun toCanonical(preferFilmRooz: Boolean): CanonicalMedia {
            val distinct = variants.distinctBy {
                ContentMetadataPolicy.canonicalContentUrl(it.item.contentUrl)
            }
            val preferred = distinct.maxWithOrNull(
                compareBy<SourceVariant>(
                    { if (it.providerId == "parsiflix") 1 else 0 },
                    { if (preferFilmRooz && it.providerId == FILMROOZ_ID) 1 else 0 },
                    // A dubbed series is just as important as a dubbed movie.  Keeping this
                    // rule at canonical selection time lets the same title card expose the
                    // dubbed series provider without changing the user's provider sessions.
                    { if (it.item.hasPersianDub) 1 else 0 },
                    { autoQualityRank(it.item.maxQualityHeight) },
                    { if (it.providerId == FILMROOZ_ID) 1 else 0 },
                    ::variantQuality
                )
            ) ?: variants.first()
            val representative = distinct
                .filterNot { it === preferred }
                .fold(preferred.item) { merged, variant -> merged.mergeDisplay(variant.item) }
            val imdbId = distinct.map { it.imdbId }.firstOrNull { it.isNotBlank() }.orEmpty()
            val year = representative.year.ifBlank {
                distinct.map { it.item.year }.firstOrNull { it.isNotBlank() }.orEmpty()
            }
            val normalized = CanonicalText.normalizeTitle(representative.title)
            val identity = when {
                imdbId.isNotBlank() -> "imdb:${representative.kind}:${imdbId.lowercase(Locale.ROOT)}"
                year.isNotBlank() -> "${representative.kind}:$normalized:$year"
                distinct.size > 1 -> "${representative.kind}:$normalized:${creditFingerprint(distinct)}"
                else -> ContentMetadataPolicy.canonicalContentUrl(preferred.item.contentUrl)
            }
            return CanonicalMedia(
                canonicalId = "aminema:${identity.sha1()}",
                representative = representative,
                normalizedTitle = normalized,
                year = year,
                imdbId = imdbId,
                variants = distinct,
                matchConfidence = confidence.takeIf { distinct.size > 1 }
                    ?: CanonicalMatchConfidence.INDEPENDENT
            )
        }
    }

    private val editionSuffix = Regex("""[\s(\[–—|-]+(?:نسخه\s+)?(?:دوبله|زیرنویس)\s+فارسی[\s)\]]*$""")

    private class MatchFacts(variant: SourceVariant) {
        val imdb = variant.imdbId.lowercase(Locale.ROOT)
        val url = ContentMetadataPolicy.canonicalContentUrl(variant.item.contentUrl)
        val title = CanonicalText.normalizeTitle(
            if (yearKnown(variant)) variant.item.title.replace(editionSuffix, "") else variant.item.title
        )
        private fun yearKnown(v: SourceVariant) = v.item.year.isNotBlank() &&
            (v.providerId == "mymoviz" || v.providerId == FILMROOZ_ID)
        val core = CanonicalText.subtitleCore(variant.item.title)
        val year = CanonicalText.normalizeYear(variant.item.year)
    }

    private fun match(
        first: SourceVariant,
        second: SourceVariant,
        facts: Map<SourceVariant, MatchFacts>
    ): CanonicalMatchConfidence {
        val firstFacts = facts.getValue(first)
        val secondFacts = facts.getValue(second)
        val firstUrl = firstFacts.url
        val secondUrl = secondFacts.url
        if (first.item.kind != second.item.kind) return CanonicalMatchConfidence.INDEPENDENT
        if (firstUrl == secondUrl) return CanonicalMatchConfidence.SAME_SOURCE_PAGE

        val firstImdb = firstFacts.imdb
        val secondImdb = secondFacts.imdb
        if (firstImdb.isNotBlank() && secondImdb.isNotBlank()) {
            return if (firstImdb == secondImdb) {
                CanonicalMatchConfidence.IMDb
            } else {
                CanonicalMatchConfidence.INDEPENDENT
            }
        }
        if (IranianVerifiedPairs.matches(first.item, second.item)) {
            return CanonicalMatchConfidence.VERIFIED_IRANIAN_PAIR
        }
        // Different pages from the same provider can represent remakes, cuts or duplicates;
        // title/year alone is not enough to collapse a provider's own distinct records.
        if (first.providerId == second.providerId) {
            return CanonicalMatchConfidence.INDEPENDENT
        }

        val firstTitle = firstFacts.title
        val secondTitle = secondFacts.title
        val titleAlias = firstTitle.isNotBlank() && secondTitle.isNotBlank() &&
            firstTitle != secondTitle && firstFacts.core.isNotBlank() &&
            secondFacts.core.isNotBlank() &&
            (firstFacts.core == secondTitle || secondFacts.core == firstTitle)
        if (firstTitle.isBlank() || (firstTitle != secondTitle && !titleAlias)) {
            return CanonicalMatchConfidence.INDEPENDENT
        }

        val firstYear = firstFacts.year
        val secondYear = secondFacts.year
        if (firstTitle == secondTitle && firstYear.isBlank() != secondYear.isBlank()) {
            // Search pages are often intentionally lightweight: one provider may omit the
            // year while another exposes it.  Do not turn that into a title-only merge; only
            // accept it when the other record already carries a verified public IMDb id.
            if (hasStrongCreditOverlap(first.item, second.item)) {
                return CanonicalMatchConfidence.TITLE_CREDITS_KIND
            }
            if (first.imdbId.isNotBlank() || second.imdbId.isNotBlank()) {
                return CanonicalMatchConfidence.TITLE_KIND_PUBLIC_ID
            }
            return CanonicalMatchConfidence.INDEPENDENT
        }
        if (firstYear.isNotBlank() && secondYear.isNotBlank()) {
            val firstYearNumber = firstYear.toIntOrNull()
            val secondYearNumber = secondYear.toIntOrNull()
            if (firstYearNumber == null || secondYearNumber == null) {
                return CanonicalMatchConfidence.INDEPENDENT
            }
            val yearDifference = kotlin.math.abs(firstYearNumber - secondYearNumber)
            return when {
                !titleAlias && yearDifference == 0 -> CanonicalMatchConfidence.TITLE_YEAR_KIND
                !titleAlias && yearDifference == 1 -> CanonicalMatchConfidence.TITLE_YEAR_DRIFT
                titleAlias && yearDifference == 0 -> CanonicalMatchConfidence.TITLE_ALIAS_YEAR
                titleAlias && yearDifference == 1 ->
                    CanonicalMatchConfidence.TITLE_ALIAS_YEAR_DRIFT
                else -> CanonicalMatchConfidence.INDEPENDENT
            }
        }

        return if (hasStrongCreditOverlap(first.item, second.item)) {
            CanonicalMatchConfidence.TITLE_CREDITS_KIND
        } else {
            CanonicalMatchConfidence.INDEPENDENT
        }
    }

    private fun hasStrongCreditOverlap(first: CatalogItem, second: CatalogItem): Boolean {
        val firstDirectors = first.directors.normalizedNames()
        val secondDirectors = second.directors.normalizedNames()
        if (firstDirectors.isNotEmpty() && (firstDirectors intersect secondDirectors).isNotEmpty()) {
            return true
        }
        val sharedCast = first.cast.normalizedNames() intersect second.cast.normalizedNames()
        return sharedCast.size >= 2
    }

    private fun List<PersonRef>.normalizedNames(): Set<String> =
        map { CanonicalText.normalizeTitle(it.name) }.filter { it.isNotBlank() }.toSet()

    private fun CatalogItem.withMetadata(metadata: TitleMetadata?): CatalogItem {
        if (metadata == null) return copy(
            title = CanonicalText.displayTitle(title),
            year = year.ifBlank { CanonicalText.extractYear(title) }
        )
        return copy(
            title = CanonicalText.displayTitle(title),
            posterUrl = posterUrl.ifBlank { metadata.posterUrl },
            backdropUrl = backdropUrl.ifBlank { metadata.backdropUrl },
            summary = metadata.summary.ifBlank { summary },
            year = metadata.year.ifBlank { year.ifBlank { CanonicalText.extractYear(title) } },
            genres = metadata.genres.ifEmpty { genres },
            rating = metadata.rating.ifBlank { rating },
            runtime = metadata.runtime.ifBlank { runtime },
            country = metadata.country.ifBlank { country },
            language = metadata.language.ifBlank { language },
            hasPersianDub = hasPersianDub || metadata.hasPersianDub,
            hasPersianSubtitle = hasPersianSubtitle || metadata.hasPersianSubtitle,
            directors = metadata.directors.ifEmpty { directors },
            cast = metadata.cast.ifEmpty { cast }
        )
    }

    private fun CatalogItem.mergeDisplay(other: CatalogItem): CatalogItem = copy(
        imdbId = imdbId.ifBlank { other.imdbId },
        posterUrl = posterUrl.ifBlank { other.posterUrl },
        backdropUrl = backdropUrl.ifBlank { other.backdropUrl },
        episodeLabel = episodeLabel.ifBlank { other.episodeLabel },
        summary = listOf(summary, other.summary).maxByOrNull(String::length).orEmpty(),
        year = year.ifBlank { other.year },
        genres = genres.ifEmpty { other.genres },
        rating = rating.ifBlank { other.rating },
        runtime = runtime.ifBlank { other.runtime },
        country = country.ifBlank { other.country },
        language = language.ifBlank { other.language },
        hasPersianDub = hasPersianDub || other.hasPersianDub,
        hasPersianSubtitle = hasPersianSubtitle || other.hasPersianSubtitle,
        maxQualityHeight = maxOf(maxQualityHeight, other.maxQualityHeight),
        qualityLabel = qualityLabel.ifBlank { other.qualityLabel },
        directors = directors.ifEmpty { other.directors },
        cast = cast.ifEmpty { other.cast }
    )

    private fun variantQuality(variant: SourceVariant): Int = with(variant.item) {
        (if (posterUrl.isNotBlank()) 2 else 0) +
            (if (backdropUrl.isNotBlank()) 2 else 0) +
            (if (summary.isNotBlank()) 3 else 0) +
            (if (year.isNotBlank()) 1 else 0) +
            (if (directors.isNotEmpty()) 2 else 0) +
            minOf(cast.size, 3) +
            (if (hasPersianDub) 1 else 0)
    }

    private fun autoQualityRank(height: Int): Int = when {
        height >= 2160 -> 1080 // 4K remains manual; ordinary 1080 is the auto ceiling.
        height >= 1080 -> 1080
        height >= 720 -> 720
        height >= 480 -> 480
        else -> 0
    }

    private fun creditFingerprint(variants: List<SourceVariant>): String = variants
        .flatMap { it.item.directors + it.item.cast.take(2) }
        .map { CanonicalText.normalizeTitle(it.name) }
        .filter { it.isNotBlank() }
        .distinct()
        .sorted()
        .joinToString("|")

    private val CanonicalMatchConfidence.rank: Int
        get() = when (this) {
            CanonicalMatchConfidence.IMDb -> 4
            CanonicalMatchConfidence.VERIFIED_IRANIAN_PAIR -> 4
            CanonicalMatchConfidence.TITLE_YEAR_KIND -> 3
            CanonicalMatchConfidence.TITLE_KIND_PUBLIC_ID -> 3
            CanonicalMatchConfidence.TITLE_ALIAS_YEAR -> 3
            CanonicalMatchConfidence.TITLE_YEAR_DRIFT -> 2
            CanonicalMatchConfidence.TITLE_ALIAS_YEAR_DRIFT -> 2
            CanonicalMatchConfidence.TITLE_CREDITS_KIND -> 2
            CanonicalMatchConfidence.SAME_SOURCE_PAGE -> 1
            CanonicalMatchConfidence.INDEPENDENT -> 0
        }

    private fun maxConfidence(
        first: CanonicalMatchConfidence,
        second: CanonicalMatchConfidence
    ): CanonicalMatchConfidence = if (first.rank >= second.rank) first else second

    private fun String.sha1(): String = MessageDigest.getInstance("SHA-1")
        .digest(toByteArray(Charsets.UTF_8))
        .let { digest ->
            val hex = "0123456789abcdef"
            val chars = CharArray(digest.size * 2)
            digest.forEachIndexed { index, byte ->
                val value = byte.toInt() and 0xff
                chars[index * 2] = hex[value ushr 4]
                chars[index * 2 + 1] = hex[value and 0x0f]
            }
            String(chars)
        }

    private const val FILMROOZ_ID = "filmrooz"
}

/** Text-only utilities shared by matching and search presentation. */
object CanonicalText {
    private val whitespace = Regex("""\s+""")
    private val subtitleDelimiter = Regex("\\s*[:：]\\s*|\\s+[–—-]\\s+")
    private val trailingYear = Regex("""\s*[\[(（]\s*([۱۲۳۴۵۶۷۸۹۰١٢٣٤٥٦٧٨٩٠0-9]{4})\s*[\])）]\s*$""")

    fun displayTitle(value: String): String = value
        .replace(trailingYear, "")
        .replace(whitespace, " ")
        .trim()

    fun extractYear(value: String): String = trailingYear.find(value)
        ?.groupValues?.getOrNull(1)
        .orEmpty()
        .toLatinDigits()

    fun normalizeYear(value: String): String = value.toLatinDigits()
        .filter(Char::isDigit)
        .take(4)

    fun normalizeTitle(value: String): String {
        val folded = Normalizer.normalize(displayTitle(value), Normalizer.Form.NFKD)
            .lowercase(Locale.ROOT)
            .toLatinDigits()
            .replace("&", " and ")
            .replace('ي', 'ی')
            .replace('ى', 'ی')
            .replace('ك', 'ک')
            .replace('ة', 'ه')
            .replace('ۀ', 'ه')
        return folded.filter { it.isLetterOrDigit() }
    }

    /**
     * Detects a clear editorial subtitle alias such as
     * `Young Washington: A Founder's Story` vs `Young Washington`.
     *
     * This intentionally avoids fuzzy similarity: only an explicit subtitle delimiter may
     * be removed, and the shorter title must be the complete prefix of the longer one.
     */
    fun isClearSubtitleAlias(first: String, second: String): Boolean {
        val firstTitle = normalizeTitle(first)
        val secondTitle = normalizeTitle(second)
        if (firstTitle.isBlank() || secondTitle.isBlank() || firstTitle == secondTitle) {
            return false
        }
        val firstCore = subtitleCore(first)
        val secondCore = subtitleCore(second)
        return firstCore.isNotBlank() && secondCore.isNotBlank() &&
            (firstCore == secondTitle || secondCore == firstTitle)
    }

    internal fun subtitleCore(value: String): String {
        val core = value.trim().split(
            subtitleDelimiter
        ).firstOrNull().orEmpty()
        return normalizeTitle(core)
    }

    private fun String.toLatinDigits(): String = map { character ->
        when (character) {
            in '۰'..'۹' -> ('0'.code + character.code - '۰'.code).toChar()
            in '٠'..'٩' -> ('0'.code + character.code - '٠'.code).toChar()
            else -> character
        }
    }.joinToString("")
}
