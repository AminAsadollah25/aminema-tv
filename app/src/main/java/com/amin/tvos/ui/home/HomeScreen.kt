package com.amin.tvos.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.amin.tvos.R
import com.amin.tvos.browser.AccountSyncActivity
import com.amin.tvos.browser.BrowserActivity
import com.amin.tvos.data.CanonicalLibrary
import com.amin.tvos.data.GenreDiscovery
import com.amin.tvos.data.ContentMetadataPolicy
import com.amin.tvos.data.FilmRoozPromoPolicy
import com.amin.tvos.data.sourceOf
import com.amin.tvos.data.model.CanonicalMedia
import com.amin.tvos.data.model.CatalogFilter
import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.CatalogSection
import com.amin.tvos.data.model.catalogKindFromUrl
import com.amin.tvos.data.model.LiveChannel
import com.amin.tvos.data.model.MovieItem
import com.amin.tvos.data.model.PlaybackSession
import com.amin.tvos.data.model.QuickLink
import com.amin.tvos.data.model.ResumeStrategy
import com.amin.tvos.data.model.SpotlightAction
import com.amin.tvos.data.model.SpotlightItem
import com.amin.tvos.data.model.preferDubbedSource
import com.amin.tvos.data.model.StreamingService
import com.amin.tvos.ui.components.FeaturedBannerCard
import com.amin.tvos.ui.components.FocusableCard
import com.amin.tvos.ui.components.CatalogCard
import com.amin.tvos.ui.components.PosterCard
import com.amin.tvos.ui.components.SectionRow
import com.amin.tvos.ui.components.ServiceCard
import com.amin.tvos.ui.search.SearchActivity
import com.amin.tvos.ui.spotlight.SpotlightActivity
import com.amin.tvos.update.UpdateState
import com.amin.tvos.ui.theme.CinemaRed
import com.amin.tvos.ui.theme.TextSecondary
import java.util.Calendar
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.amin.tvos.data.trailer.IranianTrailers
import com.amin.tvos.data.trailer.TrailerCandidate
import com.amin.tvos.diagnostics.StartupDiagnostics
import com.amin.tvos.ui.theme.AminShapes

@Composable
internal fun HomeScreen(
    onOpenSettings: () -> Unit,
    onOpenGenreArchive: ((com.amin.tvos.data.DiscoveryCategory) -> Unit)? = null,
    onOpenJourney: (Boolean) -> Unit = {},
    onOpenLibrary: (
        String,
        (List<CatalogSection>) -> List<CatalogItem>,
        (CatalogItem) -> Unit,
        Set<String>,
        HomePreviewBinding
    ) -> Unit,
    onRefreshCatalog: (String) -> Unit,
    viewModel: HomeViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val homeLifecycle by lifecycleOwner.lifecycle.currentStateFlow
        .collectAsStateWithLifecycle(minActiveState = Lifecycle.State.CREATED)
    val services by viewModel.services.collectAsStateWithLifecycle()
    val continueWatching by viewModel.continueWatching.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val mySeries by viewModel.mySeries.collectAsStateWithLifecycle()
    val catalogSections by viewModel.catalogSections.collectAsStateWithLifecycle()
    val newEpisodes by viewModel.newEpisodes.collectAsStateWithLifecycle()
    LaunchedEffect(catalogSections) {
        if (catalogSections.any { it.all.isNotEmpty() || it.movies.isNotEmpty() || it.series.isNotEmpty() }) {
            androidx.compose.runtime.withFrameNanos { }
            StartupDiagnostics.mark("home.catalog.frame")
        }
    }
    val refreshingCatalogServices by viewModel.refreshingCatalogServices.collectAsStateWithLifecycle()
    val titleMetadata by viewModel.titleMetadata.collectAsStateWithLifecycle()
    val homeServices = remember(services) { services.filter { it.showOnHome }.sortedBy { if (it.id == "parsiflix") 0 else 1 } }
    val providerDoorways = remember(services) {
        services.filter {
            it.id == "parsiflix" || it.id == HomeViewModel.IRANIAN_SERVICE_ID ||
                it.id == HomeViewModel.INTERNATIONAL_SERVICE_ID ||
                it.id == HomeViewModel.MYMOVIZ_SERVICE_ID
        }.sortedBy { if (it.id == "parsiflix") 0 else 1 }
    }
    val catalogByUrl by rememberHomeValue(
        viewModel.homeValues, "catalogByUrl", emptyMap<String, CatalogItem>(), catalogSections
    ) {
        StartupDiagnostics.mark("catalog.index.start")
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val byUrl = LinkedHashMap<String, CatalogItem>()
            for (section in catalogSections) {
                for (items in listOf(section.all, section.movies, section.series, section.popularSeries, section.curatedMovies, section.featured)) {
                    for (item in items) {
                        val key = ContentMetadataPolicy.canonicalContentUrl(item.contentUrl)
                        byUrl[key] = byUrl[key]?.let { mergeCatalogVariants(it, item) } ?: item
                    }
                }
            }
            byUrl
        }.also { StartupDiagnostics.mark("catalog.index.end") }
    }
    val parsiSection = catalogSections.firstOrNull { it.serviceId == "parsiflix" }
    val farsiLandSection = catalogSections.firstOrNull { it.serviceId == HomeViewModel.IRANIAN_SERVICE_ID }
    val iranianSection by rememberHomeValue<CatalogSection?>(
        viewModel.homeValues, "iranianSection", null, parsiSection, farsiLandSection
    ) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.amin.tvos.data.IranianCatalogMerge.section(parsiSection, farsiLandSection)
        }
    }
    val filmRoozSection = catalogSections.firstOrNull {
        it.serviceId == HomeViewModel.INTERNATIONAL_SERVICE_ID
    }
    val myMovizSection = catalogSections.firstOrNull {
        it.serviceId == HomeViewModel.MYMOVIZ_SERVICE_ID
    }
    val providerNames = remember(services) {
        services.associate { service ->
            service.id to service.sourceLabel.ifBlank { service.name }
        }
    }
    val internationalCanonical by rememberHomeValue(
        viewModel.homeValues, "internationalCanonical",
        Triple(emptyList<CanonicalMedia>(), emptyList<CanonicalMedia>(), emptyList<CanonicalMedia>()),
        filmRoozSection, myMovizSection, titleMetadata, services
    ) {
        StartupDiagnostics.mark("canonical.home.start")
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            fun merged(
                filmRoozItems: List<CatalogItem>,
                myMovizItems: List<CatalogItem>
            ): List<CanonicalMedia> = CanonicalLibrary.mergeLatest(
                providerLists = listOf(filmRoozItems, myMovizItems),
                metadataByUrl = titleMetadata,
                providerNames = providerNames,
                // Only Home is bounded; View All retains the complete cached library.
                limit = 288,
                providerItemLimit = 288,
                preferFilmRooz = true
            )
            Triple(
                merged(filmRoozSection?.all.orEmpty(), myMovizSection?.all.orEmpty()),
                merged(filmRoozSection?.movies.orEmpty(), myMovizSection?.movies.orEmpty()),
                merged(filmRoozSection?.series.orEmpty(), myMovizSection?.series.orEmpty())
            )
        }.also { StartupDiagnostics.mark("canonical.home.end") }
    }
    val internationalCanonicalAll = internationalCanonical.first
    val internationalCanonicalMovies = internationalCanonical.second
    val internationalCanonicalSeries = internationalCanonical.third
    val canonicalMediaByUrl by rememberHomeValue(
        viewModel.homeValues, "canonicalMediaByUrl", emptyMap<String, CanonicalMedia>(), internationalCanonical
    ) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            buildMap {
                for (row in listOf(internationalCanonicalAll, internationalCanonicalMovies, internationalCanonicalSeries)) {
                    for (media in row) {
                        for (variant in media.variants) {
                            put(ContentMetadataPolicy.canonicalContentUrl(variant.item.contentUrl), media)
                        }
                        put(ContentMetadataPolicy.canonicalContentUrl(media.representative.contentUrl), media)
                    }
                }
            }
        }
    }

    val internationalSection = remember(
        filmRoozSection,
        myMovizSection,
        internationalCanonicalAll,
        internationalCanonicalMovies,
        internationalCanonicalSeries
    ) {
        val bothUnavailable = filmRoozSection?.all.isNullOrEmpty() &&
            myMovizSection?.all.isNullOrEmpty()
        CatalogSection(
            serviceId = HomeViewModel.INTERNATIONAL_SERVICE_ID,
            all = internationalCanonicalAll.map(CanonicalMedia::representative),
            movies = internationalCanonicalMovies.map(CanonicalMedia::representative),
            series = internationalCanonicalSeries.map(CanonicalMedia::representative),
            popularSeries = filmRoozSection?.popularSeries.orEmpty(),
            curatedMovies = filmRoozSection?.curatedMovies.orEmpty(),
            featured = filmRoozSection?.featured.orEmpty(),
            syncedAt = maxOf(
                filmRoozSection?.syncedAt ?: 0L,
                myMovizSection?.syncedAt ?: 0L
            ),
            error = if (bothUnavailable) {
                listOfNotNull(
                    filmRoozSection?.error?.takeIf(String::isNotBlank),
                    myMovizSection?.error?.takeIf(String::isNotBlank)
                ).joinToString(" • ")
            } else {
                ""
            }
        )
    }

    // A library route can stay open while provider pages are appended in the background.
    // Pass a selector over the current repository snapshot instead of capturing the compact
    // Home rail. Otherwise View All remains frozen at the item count that existed on click.
    fun libraryItems(
        sections: List<CatalogSection>,
        kind: CatalogKind,
        international: Boolean
    ): List<CatalogItem> {
        if (!international) {
            fun items(id: String): List<CatalogItem> {
                val section = sections.firstOrNull { it.serviceId == id }
                return when (kind) {
                    CatalogKind.MOVIE -> section?.movies.orEmpty()
                    CatalogKind.SERIES -> section?.series.orEmpty()
                }
            }
            return com.amin.tvos.data.IranianCatalogMerge.latest(
                items("parsiflix"), items(HomeViewModel.IRANIAN_SERVICE_ID)
            )
        }

        val filmRooz = sections.firstOrNull {
            it.serviceId == HomeViewModel.INTERNATIONAL_SERVICE_ID
        }
        val myMoviz = sections.firstOrNull {
            it.serviceId == HomeViewModel.MYMOVIZ_SERVICE_ID
        }
        val providerLists = when (kind) {
            CatalogKind.MOVIE -> listOf(
                filmRooz?.movies.orEmpty(),
                myMoviz?.movies.orEmpty()
            )
            CatalogKind.SERIES -> listOf(
                filmRooz?.series.orEmpty(),
                myMoviz?.series.orEmpty()
            )
        }
        return CanonicalLibrary.mergeLatest(
            providerLists = providerLists,
            metadataByUrl = titleMetadata,
            providerNames = providerNames,
            limit = 2048,
            preferFilmRooz = true
        ).map(CanonicalMedia::representative)
    }
    fun previewFor(item: MovieItem): CatalogItem {
        val key = ContentMetadataPolicy.canonicalContentUrl(item.url)
        return catalogByUrl[key] ?: CatalogItem(
            title = item.title,
            kind = catalogKindFromUrl(item.url) ?: CatalogKind.MOVIE,
            contentUrl = item.url,
            posterUrl = item.posterUrl,
            serviceId = item.serviceId
        )
    }

    fun serviceName(serviceId: String): String =
        services.firstOrNull { it.id == serviceId }?.name.orEmpty()

    fun openSpotlight(item: SpotlightItem) =
        context.startActivity(SpotlightActivity.intent(context, item))

    // Trailers for Iranian titles: Home's titles are searched first, then new titles elsewhere.
    val iranianTrailers by IranianTrailers.pages.collectAsStateWithLifecycle()
    val fullSections by viewModel.fullCatalogSections.collectAsStateWithLifecycle()
    LaunchedEffect(catalogSections, fullSections) {
        if (catalogSections.isEmpty()) return@LaunchedEffect
        delay(4_000)
        val (onHome, rest) = withContext(Dispatchers.Default) {
            fun candidates(sections: List<CatalogSection>): List<TrailerCandidate> {
                val groups = LinkedHashMap<String, MutableList<CatalogItem>>()
                for (section in sections) {
                    for (list in listOf(section.featured, section.all, section.movies, section.series, section.popularSeries)) {
                        for (entry in list) {
                            val one = TrailerCandidate.of(listOf(entry)) ?: continue
                            groups.getOrPut(one.key) { mutableListOf() }.add(entry)
                        }
                    }
                }
                return groups.values.mapNotNull { TrailerCandidate.of(it) }
            }
            val home = candidates(catalogSections)
            val homeKeys = home.mapTo(HashSet()) { it.key }
            home to candidates(fullSections).filter { it.key !in homeKeys }
        }
        IranianTrailers.request(context, onHome, rest)
    }

    val filmRoozPromoSource = services.firstOrNull { it.id == HomeViewModel.INTERNATIONAL_SERVICE_ID }
    val filmRoozPromos = remember(filmRoozSection) {
        (filmRoozSection?.featured.orEmpty() + filmRoozSection?.movies.orEmpty())
            .mapNotNull { item -> FilmRoozPromoPolicy.filmKey(item.contentUrl)?.let { it to item } }
            .groupBy({ it.first }, { it.second })
    }

    // Lists like FilmRooz's picks hold one site's records; the title page should still offer
    // the same title on the other site. Home's own sections are a bounded window, so the index
    // reads the full cached catalogue, built on first open and reused until it changes.
    val crossSourceCache = remember {
        arrayOfNulls<Pair<List<CatalogSection>, Map<String, List<CatalogItem>>>>(1)
    }
    fun crossSourceIndex(): Map<String, List<CatalogItem>> {
        val sections = viewModel.fullCatalogSections.value.ifEmpty { catalogSections }
        crossSourceCache[0]?.takeIf { it.first === sections }?.let { return it.second }
        return com.amin.tvos.data.CrossSourceTitles.index(sections).also { crossSourceCache[0] = sections to it }
    }

    // Without this only a series opened from Search got FarsiLand's newer episodes.
    fun withSecondIranianSource(item: SpotlightItem): SpotlightItem =
        com.amin.tvos.data.IranianSecondSource.attach(
            item, viewModel.fullCatalogSections.value.ifEmpty { catalogSections }, providerNames
        )

    fun spotlightForCatalog(item: CatalogItem): SpotlightItem {
        val known = canonicalMediaByUrl[
            ContentMetadataPolicy.canonicalContentUrl(item.contentUrl)
        ]
        val canonical = com.amin.tvos.data.CrossSourceTitles.widen(
            item, known, crossSourceIndex(), titleMetadata, providerNames
        ) ?: known
        val representative = canonical?.representative ?: item
        val selectedVariant = canonical?.variants?.firstOrNull {
            ContentMetadataPolicy.isSameTopLevelPage(
                it.item.contentUrl,
                representative.contentUrl
            )
        }
        val selected = selectedVariant?.item ?: representative
        val meta = titleMetadata[ContentMetadataPolicy.canonicalContentUrl(selected.contentUrl)]
        val filmRoozSourceUrl = filmRoozPromoSource?.url.orEmpty()
        val promoItems = (listOf(item) + canonical?.variants.orEmpty().map { it.item })
            .filter { it.serviceId == HomeViewModel.INTERNATIONAL_SERVICE_ID && it.kind == CatalogKind.MOVIE }
            .flatMap { candidate ->
                listOf(candidate) + filmRoozPromos[FilmRoozPromoPolicy.filmKey(candidate.contentUrl)].orEmpty()
            }
        val featuredArt = promoItems.firstNotNullOfOrNull { candidate ->
            FilmRoozPromoPolicy.backdropUrl(candidate.backdropUrl, filmRoozSourceUrl)
                ?.let { it to candidate.contentUrl }
        }
        val trailer = promoItems.firstNotNullOfOrNull { candidate ->
            FilmRoozPromoPolicy.trailerUrl(candidate.trailerPageUrl, filmRoozSourceUrl)
        }.orEmpty().ifBlank {
            // Iranian titles: a public teaser found in the background (IranianTrailers).
            TrailerCandidate.of(listOf(item) + canonical?.variants.orEmpty().map { it.item })
                ?.let { iranianTrailers[it.key] }.orEmpty()
        }
        return SpotlightItem(
            title = representative.title,
            kind = representative.kind,
            contentUrl = selected.contentUrl,
            posterUrl = representative.posterUrl.ifBlank { meta?.posterUrl.orEmpty() },
            detailPosterUrl = meta?.detailPosterUrl.orEmpty(),
            backdropUrl = featuredArt?.first ?: representative.backdropUrl.ifBlank { meta?.backdropUrl.orEmpty() },
            backdropPageUrl = featuredArt?.second.orEmpty(),
            trailerPageUrl = trailer,
            serviceId = selected.serviceId,
            serviceName = selectedVariant?.providerName.orEmpty().ifBlank {
                serviceName(selected.serviceId)
            },
            summary = meta?.summary?.takeIf { it.isNotBlank() } ?: representative.summary,
            year = meta?.year?.takeIf { it.isNotBlank() } ?: representative.year,
            genres = meta?.genres?.takeIf { it.isNotEmpty() } ?: representative.genres,
            rating = meta?.rating?.takeIf { it.isNotBlank() } ?: representative.rating,
            runtime = meta?.runtime?.takeIf { it.isNotBlank() } ?: representative.runtime,
            episodeLabel = representative.episodeLabel,
            country = meta?.country?.takeIf { it.isNotBlank() } ?: representative.country,
            language = meta?.language?.takeIf { it.isNotBlank() } ?: representative.language,
            hasPersianDub = meta?.hasPersianDub == true || representative.hasPersianDub,
            hasPersianSubtitle = meta?.hasPersianSubtitle == true ||
                representative.hasPersianSubtitle,
            directors = meta?.directors?.takeIf { it.isNotEmpty() }
                ?: representative.directors,
            cast = meta?.cast?.takeIf { it.isNotEmpty() } ?: representative.cast,
            directPlay = representative.kind == CatalogKind.MOVIE &&
                services.firstOrNull { it.id == selected.serviceId }?.directPlay != null,
            canonicalId = canonical?.canonicalId.orEmpty(),
            sourceVariants = canonical?.variants.orEmpty()
        ).preferDubbedSource { id -> services.firstOrNull { it.id == id }?.let { it.directPlay != null } }
            .let(::withSecondIranianSource)
    }

    fun spotlightForMovie(item: MovieItem): SpotlightItem {
        val baseMeta = previewFor(item)
        val fetchedMeta = titleMetadata[ContentMetadataPolicy.canonicalContentUrl(item.url)]
        return SpotlightItem(
            title = item.title,
            kind = baseMeta.kind,
            contentUrl = item.url,
            detailPosterUrl = fetchedMeta?.detailPosterUrl.orEmpty(),
            posterUrl = baseMeta.posterUrl.ifBlank {
                fetchedMeta?.posterUrl.orEmpty().ifBlank { item.posterUrl }
            },
            backdropUrl = baseMeta.backdropUrl.ifBlank {
                fetchedMeta?.backdropUrl.orEmpty()
            },
            serviceId = item.serviceId,
            serviceName = item.serviceName.ifBlank { serviceName(item.serviceId) },
            summary = fetchedMeta?.summary?.takeIf { it.isNotBlank() } ?: baseMeta.summary,
            year = fetchedMeta?.year?.takeIf { it.isNotBlank() } ?: baseMeta.year,
            genres = fetchedMeta?.genres?.takeIf { it.isNotEmpty() } ?: baseMeta.genres,
            rating = fetchedMeta?.rating?.takeIf { it.isNotBlank() } ?: baseMeta.rating,
            runtime = fetchedMeta?.runtime?.takeIf { it.isNotBlank() } ?: baseMeta.runtime,
            episodeLabel = baseMeta.episodeLabel,
            country = fetchedMeta?.country?.takeIf { it.isNotBlank() } ?: baseMeta.country,
            language = fetchedMeta?.language?.takeIf { it.isNotBlank() } ?: baseMeta.language,
            hasPersianDub = fetchedMeta?.hasPersianDub ?: baseMeta.hasPersianDub,
            hasPersianSubtitle = fetchedMeta?.hasPersianSubtitle ?: baseMeta.hasPersianSubtitle,
            directors = fetchedMeta?.directors?.takeIf { it.isNotEmpty() } ?: baseMeta.directors,
            cast = fetchedMeta?.cast?.takeIf { it.isNotEmpty() } ?: baseMeta.cast,
            primaryAction = if (item.resumePosition > 0L) {
                SpotlightAction.CONTINUE
            } else {
                SpotlightAction.WATCH
            },
            resumePosition = item.resumePosition,
            duration = item.duration,
            directPlay = baseMeta.kind == CatalogKind.MOVIE
        )
    }

    fun openService(service: StreamingService) =
        context.startActivity(BrowserActivity.intent(context, service.id, service.url))

    // Opens a named secondary page the site itself already builds.
    fun openQuickLink(service: StreamingService, quickLink: QuickLink) =
        context.startActivity(
            BrowserActivity.intent(
                context,
                service.id,
                service.url.trimEnd('/') + quickLink.path
            )
        )

    val secondaryQuickLinks = remember(services) {
        services.flatMap { service -> service.quickLinks.filterNot { it.prominent }.map { service to it } }
    }

    fun spotlightForPlayback(
        session: PlaybackSession,
        releaseOverride: CatalogItem? = null
    ): SpotlightItem {
        // Some inline website players report the detail URL as their page URL.
        // It is not a reusable player destination unless it differs from content.
        val hasDedicatedPlaybackPage =
            session.playbackUrl.isNotBlank() &&
                session.playbackUrl.trimEnd('/') != session.contentUrl.trimEnd('/')
        val startUrl = when (session.resumeStrategy) {
            ResumeStrategy.OPEN_PLAYBACK_PAGE ->
                session.playbackUrl.takeIf { hasDedicatedPlaybackPage }
                    ?: session.contentUrl
            ResumeStrategy.CLICK_SITE_CONTINUE -> session.contentUrl
        }
        val useDirectResolver =
            !hasDedicatedPlaybackPage &&
                catalogKindFromUrl(session.contentUrl) == CatalogKind.MOVIE &&
                services.firstOrNull { it.id == session.serviceId }?.directPlay != null &&
                (
                    session.resumeStrategy == ResumeStrategy.OPEN_PLAYBACK_PAGE ||
                        // Account imports with Play-online labels need the same resolver.
                        session.actionButtonTextPatterns.isNotEmpty()
                    )
        val metadata = releaseOverride ?: catalogByUrl[
            ContentMetadataPolicy.canonicalContentUrl(session.contentUrl)
        ]
        val fetchedMetadata = titleMetadata[
            ContentMetadataPolicy.canonicalContentUrl(session.contentUrl)
        ]
        return SpotlightItem(
            title = session.title,
            kind = metadata?.kind ?: catalogKindFromUrl(session.contentUrl)
                ?: CatalogKind.MOVIE,
            contentUrl = session.contentUrl,
            detailPosterUrl = fetchedMetadata?.detailPosterUrl.orEmpty(),
            posterUrl = metadata?.posterUrl.orEmpty().ifBlank {
                fetchedMetadata?.posterUrl.orEmpty().ifBlank { session.posterUrl }
            },
            backdropUrl = metadata?.backdropUrl.orEmpty().ifBlank {
                fetchedMetadata?.backdropUrl.orEmpty()
            },
            serviceId = session.serviceId,
            serviceName = session.serviceName.ifBlank { serviceName(session.serviceId) },
            summary = fetchedMetadata?.summary?.takeIf { it.isNotBlank() }
                ?: metadata?.summary.orEmpty(),
            year = fetchedMetadata?.year?.takeIf { it.isNotBlank() }
                ?: metadata?.year.orEmpty(),
            genres = fetchedMetadata?.genres?.takeIf { it.isNotEmpty() }
                ?: metadata?.genres.orEmpty(),
            rating = fetchedMetadata?.rating?.takeIf { it.isNotBlank() }
                ?: metadata?.rating.orEmpty(),
            runtime = fetchedMetadata?.runtime?.takeIf { it.isNotBlank() }
                ?: metadata?.runtime.orEmpty(),
            episodeLabel = com.amin.tvos.data.EpisodeResumePolicy.episode(session.episodeAction)
                .ifBlank { com.amin.tvos.data.EpisodePage.parse(session.playbackUrl)?.number?.toString().orEmpty() }
                .takeIf { it.isNotBlank() }?.let { "ادامهٔ قسمت $it" }
                ?: metadata?.episodeLabel.orEmpty(),
            country = fetchedMetadata?.country?.takeIf { it.isNotBlank() }
                ?: metadata?.country.orEmpty(),
            language = fetchedMetadata?.language?.takeIf { it.isNotBlank() }
                ?: metadata?.language.orEmpty(),
            hasPersianDub = fetchedMetadata?.hasPersianDub == true ||
                metadata?.hasPersianDub == true,
            hasPersianSubtitle = fetchedMetadata?.hasPersianSubtitle == true ||
                metadata?.hasPersianSubtitle == true,
            directors = fetchedMetadata?.directors?.takeIf { it.isNotEmpty() }
                ?: metadata?.directors.orEmpty(),
            cast = fetchedMetadata?.cast?.takeIf { it.isNotEmpty() }
                ?: metadata?.cast.orEmpty(),
            primaryAction = if (session.serviceId == "parsiflix" &&
                catalogKindFromUrl(session.contentUrl) == CatalogKind.SERIES &&
                session.episodeAction.isBlank()) SpotlightAction.SELECT_EPISODE
                else SpotlightAction.CONTINUE,
            browserStartUrl = startUrl,
            resumePosition = session.resumePosition,
            duration = session.duration,
            autoResume = true,
            episodeAction = session.episodeAction,
            episodeSeason = session.episodeSeason,
            episodeQuality = session.episodeQuality,
            // Only account-synced movies with normal quality choices need the resolver.
            // ParsiFlix Continue remains the source of truth for episode/progress state.
            directPlay = useDirectResolver,
            resumeStrategy = session.resumeStrategy,
            actionButtonTextPatterns = session.actionButtonTextPatterns
        ).let(::withSecondIranianSource)
    }

    /**
     * Slider entries are allowed to contain only a 16:9 banner. A Hero title is eligible
     * only when the same normal content URL also resolves to a genuine portrait poster.
     * The banner stays as ambient key art and is never stretched into the poster slot.
     */
    fun featuredWithPortrait(section: CatalogSection?): CatalogItem? {
        if (section == null) return null
        val portraitByUrl = (
            section.all + section.movies + section.series + section.popularSeries + section.curatedMovies
            ).associateBy { ContentMetadataPolicy.canonicalContentUrl(it.contentUrl) }
        return section.featured.firstNotNullOfOrNull { featured ->
            (
                portraitByUrl[ContentMetadataPolicy.canonicalContentUrl(featured.contentUrl)]
                    ?: featured.takeIf {
                        it.posterUrl.isNotBlank() && it.posterUrl != it.backdropUrl
                    }
                )
                ?.takeIf { it.posterUrl.isNotBlank() }
                ?.let { portrait ->
                    portrait.copy(
                        backdropUrl = featured.backdropUrl.ifBlank { portrait.backdropUrl },
                        summary = portrait.summary.ifBlank { featured.summary }
                    )
                }
        }
    }

    // Home is content-first: Continue, a followed series and fresh titles become one
    // rotating cinematic moment. Provider doorways stay available near the bottom.
    val heroSlides = remember(
        iranianTrailers,
        continueWatching,
        mySeries,
        iranianSection,
        internationalSection,
        services,
        catalogByUrl,
        titleMetadata
    ) {
        buildList {
            continueWatching.firstOrNull()?.let { session ->
                add(
                    HomeHeroSlide(
                        id = "continue:${session.contentUrl}",
                        eyebrow = "ادامه تماشا",
                        actionLabel = "ادامه تماشا",
                        item = spotlightForPlayback(session)
                    )
                )
            }
            mySeries.firstOrNull()?.let { session ->
                val release = catalogByUrl[ContentMetadataPolicy.canonicalContentUrl(session.contentUrl)]
                add(
                    HomeHeroSlide(
                        id = "series:${session.contentUrl}",
                        eyebrow = "سریال‌های من",
                        actionLabel = "مشاهده سریال",
                        item = spotlightForPlayback(session, release)
                    )
                )
            }
            (featuredWithPortrait(iranianSection)
                ?: iranianSection?.all?.firstOrNull())?.let { item ->
                add(
                    HomeHeroSlide(
                        id = "iranian:${item.contentUrl}",
                        eyebrow = if (item.backdropUrl.isNotBlank()) {
                            "برگزیده سینمای ایران"
                        } else {
                            "تازه از سینمای ایران"
                        },
                        actionLabel = if (item.kind == CatalogKind.SERIES) {
                            "مشاهده سریال"
                        } else {
                            "مشاهده فیلم"
                        },
                        item = spotlightForCatalog(item)
                    )
                )
            }
            (featuredWithPortrait(internationalSection)
                ?: internationalSection?.all?.firstOrNull())?.let { item ->
                add(
                    HomeHeroSlide(
                        id = "international:${item.contentUrl}",
                        eyebrow = if (item.backdropUrl.isNotBlank()) {
                            "برگزیده سینمای جهان"
                        } else {
                            "تازه از جهان"
                        },
                        actionLabel = if (item.kind == CatalogKind.SERIES) {
                            "مشاهده سریال"
                        } else {
                            "مشاهده فیلم"
                        },
                        item = spotlightForCatalog(item)
                    )
                )
            }
            internationalSection?.popularSeries?.firstOrNull()?.let { item ->
                add(
                    HomeHeroSlide(
                        id = "featured:${item.contentUrl}",
                        eyebrow = "سریال پیشنهادی امشب",
                        actionLabel = "جزئیات سریال",
                        item = spotlightForCatalog(item)
                    )
                )
            }
        }.distinctBy {
            ContentMetadataPolicy.canonicalContentUrl(it.item.contentUrl)
        }.take(5)
    }

    val fallbackBackdrop = remember(heroSlides, iranianSection, internationalSection) {
        (iranianSection?.featured?.firstOrNull()
            ?: internationalSection?.featured?.firstOrNull())?.let {
            it.backdropUrl.ifBlank { it.posterUrl } to it.contentUrl
        } ?: heroSlides.firstOrNull()?.item?.let {
            it.backdropUrl.ifBlank { it.posterUrl } to it.contentUrl
        }
            ?: ("" to "")
    }
    var requestedBackdrop by remember { mutableStateOf(fallbackBackdrop) }
    var visibleBackdrop by remember { mutableStateOf(fallbackBackdrop) }
    LaunchedEffect(fallbackBackdrop) {
        if (requestedBackdrop.first.isBlank()) requestedBackdrop = fallbackBackdrop
    }
    // Dwell before changing the backdrop: fast DPAD sweeps do not start needless decodes.
    LaunchedEffect(requestedBackdrop) {
        delay(220L)
        visibleBackdrop = requestedBackdrop
    }
    fun previewBackdrop(posterUrl: String, pageUrl: String) {
        if (posterUrl.isNotBlank()) requestedBackdrop = posterUrl to pageUrl
    }

    // The lower hero only takes over the backdrop while the user is browsing it.
    var heroOwnsBackdrop by remember { mutableStateOf(false) }
    fun previewFromRail(posterUrl: String, pageUrl: String) {
        heroOwnsBackdrop = false
        previewBackdrop(posterUrl, pageUrl)
    }

    // Recomputed every minute so the greeting keeps up with the clock on a TV that is
    // left running, and again whenever the underlying data changes.
    var minuteTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Refresh immediately on return; no hidden Home clock/hero work in playback.
            minuteTick++
            while (true) {
                delay(60_000L)
                minuteTick++
            }
        }
    }
    val greeting = remember(
        minuteTick, continueWatching.size, catalogSections
    ) {
        buildSmartGreeting(
            now = Calendar.getInstance(),
            variant = 0,
            hasContinue = continueWatching.isNotEmpty(),
            hasCatalog = catalogSections.any { it.all.isNotEmpty() }
        ).let {
            // The top bar's chip is always the same simple thing: one random film.
            val hasMovies = catalogSections.any { s -> s.all.any { c -> c.kind == CatalogKind.MOVIE } }
            it.copy(actionLabel = "یک فیلم تصادفی", action = if (hasMovies) GreetingAction.SURPRISE else GreetingAction.NONE)
        }
    }

    val scrollState = rememberLazyListState()
    // The slideshow runs (clock, trailer, loaders) only while most of it is on screen.
    val showcaseVisible by remember {
        derivedStateOf {
            scrollState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == SHOWCASE_KEY }
                ?.let { it.offset > -it.size / 3 } == true
        }
    }
    val libraryReturn = rememberReturnFocus()
    val coroutineScope = rememberCoroutineScope()
    // Local, unpublished interaction pilot for the featured and four primary catalog rails.
    val railPreview = remember { HomeRailPreviewState() }
    val previewBinding = HomePreviewBinding(
        state = railPreview,
        resolve = ::spotlightForCatalog,
        onDetails = ::openSpotlight,
        trailerServiceUrl = filmRoozPromoSource?.url.orEmpty(),
        onPlay = { item ->
            if (item.kind == CatalogKind.SERIES) {
                context.startActivity(SpotlightActivity.intent(context, item, startAtEpisodes = true))
            } else {
                context.startActivity(
                    BrowserActivity.intent(
                        context = context,
                        serviceId = item.serviceId,
                        url = item.contentUrl,
                        contentUrl = item.contentUrl,
                        contentTitle = item.title,
                        contentPoster = item.posterUrl,
                        contentBackdrop = item.backdropUrl,
                        directPlay = item.directPlay
                    )
                )
            }
        }
    )
    // World and Iranian picks, alternating (world first), for the framed slideshow at the top of Home.
    val showcaseSlides = remember(iranianSection, internationalSection, services, iranianTrailers) {
        val iranian = iranianSection?.featured.orEmpty()
        val world = internationalSection?.featured.orEmpty()
        val mixed = buildList {
            for (i in 0 until maxOf(iranian.size, world.size)) {
                world.getOrNull(i)?.let { add(it to "برگزیده سینمای جهان") }
                iranian.getOrNull(i)?.let { add(it to "برگزیده سینمای ایران") }
            }
        }
        mixed.distinctBy { ContentMetadataPolicy.canonicalContentUrl(it.first.contentUrl) }.map { (item, eyebrow) ->
            ShowcaseSlide(id = item.contentUrl, eyebrow = eyebrow,
                item = spotlightForCatalog(item).let { it.copy(backdropUrl = it.backdropUrl.ifBlank { item.backdropUrl }) })
        }
    }
    // FilmRooz's own curated films lead the international films; the full, release-ordered
    // «فیلم خارجی» list follows the Iranian series.
    fun cinemaRowItems(title: String, section: CatalogSection?, kind: CatalogKind): List<CatalogItem> = when {
        title == CURATED_MOVIES_TITLE -> section?.curatedMovies.orEmpty()
        kind == CatalogKind.MOVIE -> section?.movies.orEmpty()
        else -> section?.series.orEmpty()
    }
    val cinemaRows = remember(iranianSection, internationalSection) {
        listOf(
            Triple("فیلم ایرانی", iranianSection, CatalogKind.MOVIE),
            Triple(CURATED_MOVIES_TITLE, internationalSection, CatalogKind.MOVIE),
            Triple("سریال ایرانی", iranianSection, CatalogKind.SERIES),
            Triple("فیلم خارجی", internationalSection, CatalogKind.MOVIE),
            Triple("سریال خارجی", internationalSection, CatalogKind.SERIES)
        ).filter { (title, section, kind) -> cinemaRowItems(title, section, kind).isNotEmpty() }
    }
    val showColdStartDoorways = heroSlides.isEmpty() && homeServices.isNotEmpty()
    // Header and Hero both occupy a keyed slot, even without slides.
    // brand bar or showcase, self-update, cinema rows, hero
    val newEpisodeRows = if (newEpisodes.isNotEmpty()) 1 else 0
    val continueRowIndex = 3 + newEpisodeRows + cinemaRows.size +
        if (showColdStartDoorways) 1 else 0
    fun jumpToCinema(kind: CatalogKind) {
        val index = cinemaRows.indexOfFirst { it.third == kind }
        if (index >= 0) coroutineScope.launch {
            scrollState.animateScrollToItem(2 + newEpisodeRows + index)
        }
    }
    // Saved, so the entrance only plays once: replaying it on return from another page would
    // change the heights above the saved scroll position.
    var headerEntered by rememberSaveable { mutableStateOf(false) }
    var heroEntered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        headerEntered = true
        delay(120L)
        heroEntered = true
    }

    Box(Modifier.fillMaxSize().trackRailPreviewPointer(railPreview)) {
    // While the slideshow is on screen it is the only picture: a second copy of the same art
    // as the page backdrop read as two identical images stacked on each other.
    CinematicBackground(
        posterUrl = if (showcaseVisible) "" else visibleBackdrop.first,
        pageUrl = if (showcaseVisible) "" else visibleBackdrop.second
    )

    val hasShowcase = showcaseSlides.isNotEmpty()
    LazyColumn(
        Modifier.fillMaxSize(),
        state = scrollState,
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        // ---------- Compact brand bar ----------
        val topBar: @Composable () -> Unit = {
        AnimatedVisibility(
            visible = headerEntered,
            enter = fadeIn(tween(420)) +
                slideInVertically(tween(480, easing = FastOutSlowInEasing)) { -it / 3 }
        ) {
            HomeTopBar(
                greeting = greeting,
                onAction = { action ->
                    when (action) {
                        // Scroll to the row rather than launching straight into the last
                        // title: the user still gets to choose which one to resume.
                        GreetingAction.CONTINUE_LAST -> coroutineScope.launch {
                            if (continueWatching.isNotEmpty()) {
                                scrollState.animateScrollToItem(continueRowIndex)
                            }
                        }
                        GreetingAction.PICK_MOVIE -> jumpToCinema(CatalogKind.MOVIE)
                        GreetingAction.PICK_SERIES -> jumpToCinema(CatalogKind.SERIES)
                        GreetingAction.SURPRISE ->
                            viewModel.randomMovie()?.let {
                                openSpotlight(spotlightForCatalog(it))
                            }
                        GreetingAction.NONE -> Unit
                    }
                },
                onSearch = {
                    context.startActivity(android.content.Intent(context, SearchActivity::class.java))
                },
                onLiveTv = {
                    context.startActivity(
                        android.content.Intent(context, com.amin.tvos.ui.livetv.LiveTvActivity::class.java)
                    )
                },
                syncing = refreshingCatalogServices.isNotEmpty(),
                onSync = {
                    viewModel.refreshNewEpisodes(force = true)
                    onRefreshCatalog(HomeViewModel.IRANIAN_SERVICE_ID)
                    onRefreshCatalog("parsiflix")
                    onRefreshCatalog(HomeViewModel.INTERNATIONAL_SERVICE_ID)
                    onRefreshCatalog(HomeViewModel.MYMOVIZ_SERVICE_ID)
                },
                onSettings = onOpenSettings
            )
        }

        }
        if (!hasShowcase) item(key = "home-header", contentType = "header") {
            Column(Modifier.padding(top = 28.dp)) { topBar(); Spacer(Modifier.height(18.dp)) }
        }
        if (hasShowcase) item(key = SHOWCASE_KEY, contentType = "showcase") {
            Box {
            HomeShowcase(
                slides = showcaseSlides,
                trailerServiceUrl = filmRoozPromoSource?.url.orEmpty(),
                active = showcaseVisible && homeLifecycle == Lifecycle.State.RESUMED,
                onDetails = { railPreview.dismiss(); openSpotlight(it) },
                onPlayMovie = { previewBinding.onPlay(it) },
                onPlayEpisode = { item, episode, season, edition ->
                    val source = item.sourceOf(episode)
                    context.startActivity(
                        BrowserActivity.intent(
                            context = context, serviceId = source.serviceId, url = source.contentUrl,
                            resumePosition = 0L, contentUrl = source.contentUrl, contentTitle = item.title,
                            contentPoster = item.posterUrl, contentBackdrop = item.backdropUrl,
                            autoResume = false, directPlay = true, smSeason = season.id,
                            smQuality = edition.resolution, smEpisode = episode.actionPayload,
                            episodeLabel = episode.title
                        )
                    )
                },
                onOpenEpisodes = { context.startActivity(SpotlightActivity.intent(context, it, startAtEpisodes = true)) },
                // The slideshow carries its own picture; the page backdrop stays out of it.
                onSlideChanged = { },
                // The whole frame stays in view while it has focus.
                onFocused = {
                    railPreview.dismiss()
                    coroutineScope.launch { delay(60); scrollState.animateScrollToItem(0) }
                }
            )
            // The brand bar floats over the picture, as on the big streaming apps.
            Box(Modifier.padding(top = 28.dp)) { topBar() }
            }
        }

        // ---------- Self-update ----------
        item(key = "home-update", contentType = "header") {
        Column {

        val updateState by viewModel.updateState.collectAsStateWithLifecycle()
        UpdateBanner(
            state = updateState,
            onInstall = { release -> viewModel.downloadAndInstall(release, context) },
            onSkip = { release -> viewModel.skipUpdate(release) }
        )
        if (updateState is UpdateState.Available ||
            updateState is UpdateState.Downloading ||
            updateState is UpdateState.Failed
        ) {
            Spacer(Modifier.height(20.dp))
        }
        }
        }

        // ---------- New episodes of Iranian series ----------
        if (newEpisodes.isNotEmpty()) item(key = "new-episodes", contentType = "episode-rail") {
            NewEpisodesRow(
                episodes = newEpisodes,
                onPlay = { episode ->
                    context.startActivity(
                        BrowserActivity.intent(
                            context = context, serviceId = HomeViewModel.IRANIAN_SERVICE_ID, url = episode.seriesUrl,
                            contentUrl = episode.seriesUrl, contentTitle = episode.title,
                            contentPoster = episode.posterUrl, contentBackdrop = episode.imageUrl,
                            directPlay = true, smEpisode = episode.pageUrl, episodeLabel = episode.label
                        )
                    )
                },
                onOpenSeries = { episode ->
                    val known = catalogByUrl[ContentMetadataPolicy.canonicalContentUrl(episode.seriesUrl)]
                    openSpotlight(spotlightForCatalog(known ?: CatalogItem(
                        title = episode.title, kind = CatalogKind.SERIES, contentUrl = episode.seriesUrl,
                        posterUrl = episode.posterUrl, serviceId = HomeViewModel.IRANIAN_SERVICE_ID
                    )))
                },
                onFocused = { previewFromRail(it.imageUrl.ifBlank { it.posterUrl }, it.seriesUrl) }
            )
        }

        // ---------- Four explicit cinema categories ----------
        // TV users should not have to open a tiny filter and remember its state. Each
        // destination is now a first-class rail and is rendered only when it has content.
        cinemaRows.forEach { (title, section, kind) ->
                val items = cinemaRowItems(title, section, kind)
                val curated = title == CURATED_MOVIES_TITLE
                item(key = "catalog:$title", contentType = "catalog-rail") {
                Column {
                val isInternational = curated || title == "سریال خارجی" || title == "فیلم خارجی"
                CatalogSectionRow(
                    title = title,
                    section = section,
                    filter = if (kind == CatalogKind.MOVIE) {
                        CatalogFilter.MOVIE
                    } else {
                        CatalogFilter.SERIES
                    },
                    onFilterChange = {},
                    onRefresh = {
                        section?.serviceId?.let { serviceId ->
                            onRefreshCatalog(serviceId)
                            if (!isInternational) {
                                onRefreshCatalog("parsiflix")
                                onRefreshCatalog(HomeViewModel.IRANIAN_SERVICE_ID)
                            }
                            if (serviceId == HomeViewModel.INTERNATIONAL_SERVICE_ID) {
                                onRefreshCatalog(HomeViewModel.MYMOVIZ_SERVICE_ID)
                            }
                        }
                    },
                    onOpen = { openSpotlight(spotlightForCatalog(it)) },
                    openAllModifier = libraryReturn.target(title),
                    onOpenAll = {
                        libraryReturn.title = title
                        onOpenLibrary(
                            title,
                            { latestSections ->
                                if (curated) {
                                    latestSections.firstOrNull {
                                        it.serviceId == HomeViewModel.INTERNATIONAL_SERVICE_ID
                                    }?.curatedMovies.orEmpty()
                                } else libraryItems(
                                    sections = latestSections,
                                    kind = kind,
                                    international = isInternational
                                )
                            },
                            { selected -> openSpotlight(spotlightForCatalog(selected)) },
                            if (curated) {
                                setOf(HomeViewModel.INTERNATIONAL_SERVICE_ID)
                            } else if (isInternational) {
                                setOf(
                                    HomeViewModel.INTERNATIONAL_SERVICE_ID,
                                    HomeViewModel.MYMOVIZ_SERVICE_ID
                                )
                            } else {
                                setOf("parsiflix", HomeViewModel.IRANIAN_SERVICE_ID)
                            },
                            previewBinding
                        )
                    },
                    onPreview = { previewFromRail(it.posterUrl, it.contentUrl) },
                    quickPreview = previewBinding,
                    itemsOverride = items,
                    showFilters = false,
                    isRefreshing = section?.serviceId?.let { serviceId ->
                        serviceId in refreshingCatalogServices ||
                            (!isInternational && ("parsiflix" in refreshingCatalogServices ||
                                HomeViewModel.IRANIAN_SERVICE_ID in refreshingCatalogServices)) ||
                            (
                                serviceId == HomeViewModel.INTERNATIONAL_SERVICE_ID &&
                                    HomeViewModel.MYMOVIZ_SERVICE_ID in
                                    refreshingCatalogServices
                            )
                    } == true
                )
                Spacer(Modifier.height(16.dp))
                }
                }
        }

        // ---------- Content-first cinematic hero ----------
        item(key = "home-hero", contentType = "hero") {
        Column {
        AnimatedVisibility(
            visible = heroEntered && heroSlides.isNotEmpty(),
            enter = fadeIn(tween(620)) +
                slideInVertically(tween(680, easing = FastOutSlowInEasing)) { it / 8 }
        ) {
            CinematicHero(
                slides = heroSlides,
                onOpen = { slide ->
                    if (slide.item.primaryAction == SpotlightAction.CONTINUE) {
                        // Continue follows the same native Spotlight route as every other title.
                        // This prevents a provider shell from flashing before the actual action
                        // and gives the user one stable place to confirm the title.
                        openSpotlight(slide.item)
                    } else {
                        openSpotlight(slide.item)
                    }
                },
                onVisibleSlideChanged = { slide ->
                    viewModel.enrichHeroMetadata(slide.item)
                    if (heroOwnsBackdrop) {
                        previewBackdrop(
                            slide.item.backdropUrl.ifBlank { slide.item.posterUrl },
                            slide.item.contentUrl
                        )
                    }
                },
                onHeroFocused = { focused -> if (focused) heroOwnsBackdrop = true },
                allowAutoAdvance = heroOwnsBackdrop && homeLifecycle == Lifecycle.State.RESUMED
            )
        }
        if (heroSlides.isNotEmpty()) {
            Spacer(Modifier.height(22.dp))
        }
        }
        }

        // On a truly cold start there is no catalogue yet, so keep the two playful
        // cinema doorways close at hand until Home has enough content to build a Hero.
        if (showColdStartDoorways) {
            item(key = "cold-start-doorways", contentType = "doorways") {
            Column {
            SectionRow(
                title = "از اینجا شروع کن",
                items = homeServices,
                key = { it.id },
                showNavigation = false
            ) { service ->
                ServiceCard(service = service, onClick = { openService(service) })
            }
            Spacer(Modifier.height(16.dp))
            }
            }
        }

        // ---------- Continue Watching ----------
        if (continueWatching.isNotEmpty()) {
            item(key = "continue-watching", contentType = "poster-rail") {
            Column {
            SectionRow(
                title = "ادامه تماشا",
                items = continueWatching,
                key = { it.id }
            ) { session ->
                    val catalogPoster = catalogByUrl[
                        ContentMetadataPolicy.canonicalContentUrl(session.contentUrl)
                    ]?.posterUrl.orEmpty()
                    val item = MovieItem(
                        id = session.id,
                        title = session.title,
                        posterUrl = catalogPoster.ifBlank { session.posterUrl },
                        serviceId = session.serviceId,
                        serviceName = session.serviceName,
                        url = session.contentUrl,
                        lastOpened = session.lastPlayed,
                        resumePosition = session.resumePosition,
                        duration = session.duration,
                        isPlayable = true,
                        isFavorite = favorites.any { it.id == session.id }
                    )
                    PosterCard(
                        item = item,
                        showContinueBadge = true,
                        onClick = {
                            val spotlightItem = spotlightForPlayback(session)
                            // Keep Continue consistent with Home/Search: native Spotlight first,
                            // then the provider's normal authenticated playback action.
                            openSpotlight(spotlightItem)
                        },
                        onLongClick = { viewModel.toggleFavorite(item.id) },
                        onFocused = { focused ->
                            if (focused) previewFromRail(item.posterUrl, item.url)
                        }
                    )
            }
            Spacer(Modifier.height(16.dp))
            }
            }
        }

        // ---------- My Series ----------
        if (mySeries.isNotEmpty()) {
            item(key = "my-series", contentType = "catalog-rail") {
            Column {
            SectionRow(
                title = "سریال‌های من",
                items = mySeries,
                key = { it.id }
            ) { session ->
                    val release = catalogByUrl[ContentMetadataPolicy.canonicalContentUrl(session.contentUrl)]
                    CatalogCard(
                        item = CatalogItem(
                            title = session.title,
                            kind = CatalogKind.SERIES,
                            contentUrl = session.contentUrl,
                            posterUrl = release?.posterUrl.orEmpty().ifBlank {
                                session.posterUrl
                            },
                            serviceId = session.serviceId,
                            // Publication status only — never claim "unwatched" without
                            // exact episode evidence from this Aminema device.
                            episodeLabel = release?.episodeLabel.orEmpty(),
                            summary = release?.summary.orEmpty(),
                            year = release?.year.orEmpty(),
                            genres = release?.genres.orEmpty(),
                            rating = release?.rating.orEmpty(),
                            runtime = release?.runtime.orEmpty()
                        ),
                        onClick = {
                            openSpotlight(
                                spotlightForPlayback(
                                    session = session,
                                    releaseOverride = release
                                )
                            )
                        },
                        onFocused = { focused ->
                            if (focused) {
                                previewFromRail(
                                    release?.posterUrl.orEmpty().ifBlank {
                                        session.posterUrl
                                    },
                                    session.contentUrl
                                )
                            }
                        }
                    )
            }
            Spacer(Modifier.height(16.dp))
            }
            }
        }

        item(key = "genre-discovery", contentType = "genre-rail") {
            GenreDiscoveryRow(
                onSelect = { category ->
                    if (category == com.amin.tvos.data.DiscoveryCategory.MARATHON) {
                        onOpenJourney(false)
                    } else if (com.amin.tvos.data.ArchiveGenre.forCategory(category) != null && onOpenGenreArchive != null) {
                        onOpenGenreArchive(category)
                    } else {
                    onOpenLibrary(
                        category.libraryTitle,
                        { sections -> GenreDiscovery.select(category, sections, titleMetadata) },
                        { item -> openSpotlight(spotlightForCatalog(item)) },
                        emptySet(), // Cache-only discovery; no background provider pagination.
                        previewBinding
                    )
                    }
                },
                onFocused = { heroOwnsBackdrop = false }
            )
        }

        // Kept separate from episode-release ordering: these are provider-curated titles,
        // not necessarily recently updated shows.
        item(key = "curated-series", contentType = "catalog-rail") {
        Column {
        CatalogSectionRow(
            title = "سریال‌های برگزیده",
            section = internationalSection,
            filter = CatalogFilter.SERIES,
            onFilterChange = {},
            onRefresh = { onRefreshCatalog(HomeViewModel.INTERNATIONAL_SERVICE_ID) },
            onOpen = { openSpotlight(spotlightForCatalog(it)) },
            openAllModifier = libraryReturn.target("سریال‌های برگزیده"),
            onOpenAll = {
                libraryReturn.title = "سریال‌های برگزیده"
                onOpenLibrary(
                    "سریال‌های برگزیده",
                    { latestSections ->
                        latestSections.firstOrNull {
                            it.serviceId == HomeViewModel.INTERNATIONAL_SERVICE_ID
                        }?.popularSeries.orEmpty()
                    },
                    { selected -> openSpotlight(spotlightForCatalog(selected)) },
                    setOf(HomeViewModel.INTERNATIONAL_SERVICE_ID),
                    previewBinding
                )
            },
            onPreview = { previewFromRail(it.posterUrl, it.contentUrl) },
            itemsOverride = internationalSection?.popularSeries.orEmpty(),
            showFilters = false,
            isRefreshing = HomeViewModel.INTERNATIONAL_SERVICE_ID in refreshingCatalogServices
        )
        Spacer(Modifier.height(16.dp))
        }
        }

        // Journey entry points follow BOTH providers' editorial picks, not the Hero.
        item(key = "journey-entries", contentType = "journey-entries") {
            JourneyEntryRow(onOpen = onOpenJourney, onFocused = { heroOwnsBackdrop = false })
        }

        // ---------- Native Live TV removed (Moved to dedicated tab) ----------

        // ---------- Secondary quick links (e.g. YouTube tab) — lower priority, lower down ----------
        if (secondaryQuickLinks.isNotEmpty()) {
            item(key = "secondary-links", contentType = "quick-links") {
            Column {
            SectionRow(
                title = "بیشتر",
                items = secondaryQuickLinks,
                key = { (service, quickLink) -> "${service.id}:${quickLink.id}" }
            ) { (service, quickLink) ->
                    FocusableCard(
                        shape = AminShapes.Card,
                        onClick = { openQuickLink(service, quickLink) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)
                        ) {
                            Icon(
                                Icons.Filled.SmartDisplay,
                                contentDescription = null,
                                tint = CinemaRed,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(quickLink.label, style = MaterialTheme.typography.titleMedium)
                        }
                    }
            }
            Spacer(Modifier.height(16.dp))
            }
            }
        }

        // ---------- Favorites ----------
        if (favorites.isNotEmpty()) {
            item(key = "favorites", contentType = "poster-rail") {
            Column {
            SectionRow(
                title = "موردعلاقه‌ها",
                items = favorites,
                key = { it.id }
            ) { item ->
                    PosterCard(
                        item = item,
                        onClick = { openSpotlight(spotlightForMovie(item)) },
                        onLongClick = { viewModel.toggleFavorite(item.id) },
                        onFocused = { focused ->
                            if (focused) previewFromRail(item.posterUrl, item.url)
                        }
                    )
            }
            Spacer(Modifier.height(16.dp))
            }
            }
        }

        // ---------- Provider doorways — deliberately last, useful but no longer dominant ----------
        if (providerDoorways.isNotEmpty() && heroSlides.isNotEmpty()) {
            item(key = "provider-doorways", contentType = "doorways") {
            SectionRow(
                title = "ورود مستقیم به سینماها",
                items = providerDoorways,
                key = { it.id },
                showNavigation = false
            ) { service ->
                ServiceCard(service = service, onClick = { openService(service) })
            }
            }
        } else if (providerDoorways.isEmpty()) {
            item(key = "no-services", contentType = "message") {
            Text(
                "هنوز سینمایی تنظیم نشده؛ از تنظیمات یک سرویس اضافه کن.",
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 48.dp, vertical = 20.dp)
            )
            }
        }

        if (continueWatching.isEmpty() && cinemaRows.isEmpty()) {
            item(key = "first-watch-help", contentType = "message") {
            Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                Text(
                    "یک عنوان را جستجو کن یا از ورودی سینماها شروع کن.\n" +
                        "آمینما کم‌کم این صفحه را برای خودت می‌چیند.",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            }
        }
        item(key = "bottom-spacing", contentType = "spacing") { Spacer(Modifier.height(32.dp)) }
    }
    HomeRailPreviewEffects(
        preview = railPreview,
        isActive = homeLifecycle == Lifecycle.State.RESUMED
    )
    }
}

/**
 * The same title can be present in `all`, release-ordered series and curated series. One
 * list may carry the episode label while another carries synopsis/credits; keeping only
 * the first one silently erased that richer metadata (the real The Hawk bug).
 */
private fun mergeCatalogVariants(base: CatalogItem, richer: CatalogItem): CatalogItem =
    base.copy(
        posterUrl = base.posterUrl.ifBlank { richer.posterUrl },
        backdropUrl = base.backdropUrl.ifBlank { richer.backdropUrl },
        episodeLabel = base.episodeLabel.ifBlank { richer.episodeLabel },
        summary = listOf(base.summary, richer.summary).maxByOrNull { it.length }.orEmpty(),
        year = base.year.ifBlank { richer.year },
        genres = base.genres.ifEmpty { richer.genres },
        rating = base.rating.ifBlank { richer.rating },
        runtime = base.runtime.ifBlank { richer.runtime },
        country = base.country.ifBlank { richer.country },
        language = base.language.ifBlank { richer.language },
        hasPersianDub = base.hasPersianDub || richer.hasPersianDub,
        hasPersianSubtitle = base.hasPersianSubtitle || richer.hasPersianSubtitle,
        directors = base.directors.ifEmpty { richer.directors },
        cast = base.cast.ifEmpty { richer.cast }
    )

private const val CURATED_MOVIES_TITLE = "فیلم‌های برگزیده"
private const val SHOWCASE_KEY = "featured-showcase"
