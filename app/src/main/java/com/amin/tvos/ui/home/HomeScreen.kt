package com.amin.tvos.ui.home

import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.filled.Star
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import com.amin.tvos.data.ShelfEntry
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

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun HomeScreen(
    foreground: Boolean = true,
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
    val shelves by viewModel.shelves.collectAsStateWithLifecycle()
    val sessions by viewModel.playbackSessions.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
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

    /** From «دم دستت» or the history: playback state when there is some, else the plain page. */
    fun openShelfEntry(entry: ShelfEntry) {
        val url = entry.title.url
        val session = sessions.firstOrNull { ContentMetadataPolicy.canonicalContentUrl(it.contentUrl) == url }
        val cached = catalogByUrl[url]
        openSpotlight(when {
            session != null -> spotlightForPlayback(session.copy(
                // Its configured name is "Iranian films", which is wrong under a series.
                serviceName = if (session.serviceId == HomeViewModel.IRANIAN_SERVICE_ID) "فارسی‌لند"
                    else serviceName(session.serviceId).ifBlank { session.serviceName }))
            cached != null -> spotlightForCatalog(cached)
            else -> entry.title.item ?: spotlightForCatalog(CatalogItem(
                title = entry.title.title, kind = entry.title.kind, contentUrl = entry.title.contentUrl,
                posterUrl = entry.title.posterUrl, serviceId = entry.title.serviceId))
        })
    }
    fun shelfPoster(entry: ShelfEntry): String {
        val key = ContentMetadataPolicy.canonicalContentUrl(entry.title.url)
        val meta = titleMetadata[key]
        return catalogByUrl[key]?.posterUrl.orEmpty()
            .ifBlank { entry.title.posterUrl }
            .ifBlank { meta?.posterUrl.orEmpty() }
            .ifBlank { meta?.detailPosterUrl.orEmpty() }
            .ifBlank { canonicalMediaByUrl[key]?.representative?.posterUrl.orEmpty() }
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
        minuteTick, catalogSections
    ) {
        buildSmartGreeting(
            now = Calendar.getInstance(),
            variant = 0,
            hasContinue = false,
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
                ?.let { it.offset > -it.size / 4 } == true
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
    fun playNewEpisode(episode: com.amin.tvos.data.NewEpisode) = context.startActivity(
        BrowserActivity.intent(
            context = context, serviceId = HomeViewModel.IRANIAN_SERVICE_ID, url = episode.seriesUrl,
            contentUrl = episode.seriesUrl, contentTitle = episode.title,
            contentPoster = episode.posterUrl, contentBackdrop = episode.imageUrl,
            directPlay = true, smEpisode = episode.pageUrl, episodeLabel = episode.label
        )
    )

    /**
     * The series behind a new episode. ParsiFlix's own record is preferred: it has the wide art,
     * the synopsis and the trailer, and its page offers FarsiLand's newer episodes too.
     */
    fun seriesOf(episode: com.amin.tvos.data.NewEpisode): CatalogItem {
        val known = catalogByUrl[ContentMetadataPolicy.canonicalContentUrl(episode.seriesUrl)] ?: CatalogItem(
            title = episode.title, kind = CatalogKind.SERIES, contentUrl = episode.seriesUrl,
            posterUrl = episode.posterUrl, serviceId = HomeViewModel.IRANIAN_SERVICE_ID
        )
        return com.amin.tvos.data.IranianSecondSource.mainPage(known, catalogSections) ?: known
    }

    // The newest Iranian episodes stand where ParsiFlix's own picks were, one after each world
    // pick. The picks return only when there is no list of episodes at all.
    val episodeSlides = remember(newEpisodes, iranianSection, catalogByUrl, services, iranianTrailers) {
        val now = System.currentTimeMillis()
        newEpisodes.mapNotNull { episode ->
            val item = spotlightForCatalog(seriesOf(episode))
            val art = item.backdropUrl.ifBlank { episode.imageUrl.takeIf { episode.hasWideImage }.orEmpty() }
            if (art.isBlank()) return@mapNotNull null
            ShowcaseSlide(
                id = episode.pageUrl,
                eyebrow = (if (episode.isFinal) "قسمت آخر" else "قسمت تازه") + "  •  " + publishedDay(episode.publishedAt, now),
                item = item.copy(title = episode.title, backdropUrl = art, episodeLabel = newEpisodeLabel(episode)),
                newEpisode = episode
            )
        }.take(EPISODE_SLIDES)
    }
    val showcaseSlides = remember(iranianSection, internationalSection, services, iranianTrailers, episodeSlides) {
        val world = internationalSection?.featured.orEmpty()
        if (episodeSlides.isNotEmpty()) return@remember buildList {
            val picks = world.distinctBy { ContentMetadataPolicy.canonicalContentUrl(it.contentUrl) }
            for (i in 0 until maxOf(episodeSlides.size, picks.size)) {
                episodeSlides.getOrNull(i)?.let(::add)
                picks.getOrNull(i)?.let { item ->
                    add(ShowcaseSlide(id = item.contentUrl, eyebrow = "برگزیده سینمای جهان",
                        item = spotlightForCatalog(item).let { it.copy(backdropUrl = it.backdropUrl.ifBlank { item.backdropUrl }) }))
                }
            }
        }
        val iranian = iranianSection?.featured.orEmpty()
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
    // The sites' own picks lead the foreign rows, then the newest releases, each title once.
    fun picksFirst(picks: List<CatalogItem>, latest: List<CatalogItem>): List<CatalogItem> {
        fun id(item: CatalogItem) = ContentMetadataPolicy.canonicalContentUrl(item.contentUrl)
            .let { canonicalMediaByUrl[it]?.canonicalId ?: it }
        return (picks.take(LEADING_PICKS) + latest).distinctBy(::id)
    }
    val cinemaRows = remember(iranianSection, internationalSection, canonicalMediaByUrl) {
        listOf(
            CinemaRow("فیلم ایرانی", iranianSection, CatalogKind.MOVIE, false, iranianSection?.movies.orEmpty()),
            CinemaRow("سریال ایرانی", iranianSection, CatalogKind.SERIES, false, iranianSection?.series.orEmpty()),
            CinemaRow("فیلم خارجی", internationalSection, CatalogKind.MOVIE, true,
                picksFirst(internationalSection?.curatedMovies.orEmpty(), internationalSection?.movies.orEmpty())),
            CinemaRow("سریال خارجی", internationalSection, CatalogKind.SERIES, true,
                picksFirst(internationalSection?.popularSeries.orEmpty(), internationalSection?.series.orEmpty()))
        ).filter { it.items.isNotEmpty() }
    }
    // «بیشتر» lies over Home inside the same screen, so its lists open like the rows' own.
    var moreOpen by rememberSaveable { mutableStateOf(false) }
    // Home opens with the remote on the main button; the top bar is one press up. Kept here,
    // above the «بیشتر» branch, so coming back from there does not place it a second time.
    var remotePlaced by rememberSaveable { mutableStateOf(false) }
    var moreClosed by remember { mutableIntStateOf(0) }
    val moreFocus = remember { FocusRequester() }
    LaunchedEffect(moreClosed) {
        if (moreClosed > 0) repeat(20) {
            androidx.compose.runtime.withFrameNanos { }
            if (runCatching { moreFocus.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    // Saved, so the entrance only plays once: replaying it on return from another page would
    // change the heights above the saved scroll position.
    var headerEntered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        headerEntered = true
    }

    Box(Modifier.fillMaxSize().trackRailPreviewPointer(railPreview)) {
    // The rows stand on a plain dark ground; only the slideshow brings a picture.
    CinematicBackground(posterUrl = "", pageUrl = "")

    if (moreOpen) {
        fun openPicks(title: String, select: (CatalogSection) -> List<CatalogItem>) = onOpenLibrary(
            title,
            { sections -> sections.firstOrNull { it.serviceId == HomeViewModel.INTERNATIONAL_SERVICE_ID }?.let(select).orEmpty() },
            { selected -> openSpotlight(spotlightForCatalog(selected)) },
            setOf(HomeViewModel.INTERNATIONAL_SERVICE_ID),
            previewBinding
        )
        HomeMorePage(
            history = shelves.history,
            favorites = favorites,
            links = listOf(
                MoreLink("picks-movies", "فیلم‌های برگزیده", Icons.Filled.Star) { openPicks("فیلم‌های برگزیده") { it.curatedMovies } },
                MoreLink("picks-series", "سریال‌های برگزیده", Icons.Filled.Star) { openPicks("سریال‌های برگزیده") { it.popularSeries } }
            ) + secondaryQuickLinks.map { (service, link) ->
                MoreLink("${service.id}:${link.id}", link.label, Icons.Filled.SmartDisplay) { openQuickLink(service, link) }
            },
            doorways = providerDoorways,
            poster = ::shelfPoster,
            onBack = { moreOpen = false; moreClosed++ },
            onOpenEntry = ::openShelfEntry,
            onReturnToShelf = { viewModel.putAway(it.key, false) },
            onOpenFavorite = { openSpotlight(spotlightForMovie(it)) },
            onToggleFavorite = { viewModel.toggleFavorite(it.id) },
            onOpenService = ::openService
        )
        return@Box
    }

    val hasShowcase = showcaseSlides.isNotEmpty()
    val screenHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp
    val showcaseEntry = remember { FocusRequester() }
    LaunchedEffect(hasShowcase, foreground) {
        if (!foreground || !hasShowcase || remotePlaced) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        if (runCatching { showcaseEntry.requestFocus() }.isSuccess) remotePlaced = true
    }
    // The row in use sits high on the screen, so the whole next row is visible below it. The
    // rows themselves keep the TV's own sideways behaviour.
    val sideways = LocalBringIntoViewSpec.current
    val rowTop = with(LocalDensity.current) { ROW_CARD_TOP.toPx() }
    val rowsHigh = remember(rowTop) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                if (size >= containerSize * 0.8f) offset else offset - rowTop
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides rowsHigh) {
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
                    if (action == GreetingAction.SURPRISE) viewModel.randomMovie()?.let {
                        openSpotlight(spotlightForCatalog(it))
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
                onSettings = onOpenSettings,
                onMore = { railPreview.dismiss(); moreOpen = true },
                moreModifier = Modifier.focusRequester(moreFocus)
            )
        }

        }
        if (!hasShowcase) item(key = "home-header", contentType = "header") {
            Column(Modifier.padding(top = 28.dp)) { topBar(); Spacer(Modifier.height(18.dp)) }
        }
        if (hasShowcase) item(key = SHOWCASE_KEY, contentType = "showcase") {
            var inShelf by remember { mutableStateOf(false) }
            val shelfFocus = remember { FocusRequester() }
            val wholeScreen = remember { WholeFrameResponder() }
            val hasShelf = shelves.ready.isNotEmpty()
            Box(Modifier.fillParentMaxWidth()
                // Without the row, the first list peeks out below instead.
                .height(screenHeight * if (hasShelf) 1f else 0.86f)
                .bringIntoViewResponder(wholeScreen).onSizeChanged { wholeScreen.size = it }) {
            HomeShowcase(
                slides = showcaseSlides,
                trailerServiceUrl = filmRoozPromoSource?.url.orEmpty(),
                active = foreground && showcaseVisible && homeLifecycle == Lifecycle.State.RESUMED,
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
                onPlayNewEpisode = ::playNewEpisode,
                // The slideshow carries its own picture; the page backdrop stays out of it.
                onSlideChanged = { },
                // The whole frame stays in view while it has focus.
                onFocused = {
                    railPreview.dismiss()
                    coroutineScope.launch { delay(60); scrollState.animateScrollToItem(0) }
                },
                foot = if (hasShelf) SHELF_HEIGHT else 0.dp,
                dimmed = inShelf,
                entry = showcaseEntry,
                modifier = Modifier.onPreviewKeyEvent {
                    // The row's first card, not whichever card happens to lie under the button.
                    if (!hasShelf || it.key != Key.DirectionDown) false
                    else {
                        if (it.type == KeyEventType.KeyDown) runCatching { shelfFocus.requestFocus() }
                        true
                    }
                }
            )
            if (hasShelf) CompositionLocalProvider(LocalBringIntoViewSpec provides sideways) { ShelfRow(
                entries = shelves.ready,
                firstFocus = shelfFocus,
                poster = ::shelfPoster,
                onOpen = ::openShelfEntry,
                onPutAway = {
                    // The last card takes the whole row with it.
                    if (shelves.ready.size == 1) runCatching { showcaseEntry.requestFocus() }
                    viewModel.putAway(it.key, true)
                },
                modifier = Modifier.align(Alignment.BottomStart)
                    .onFocusChanged {
                        if (it.hasFocus && !inShelf) {
                            railPreview.dismiss()
                            coroutineScope.launch { delay(60); scrollState.animateScrollToItem(0) }
                        }
                        inShelf = it.hasFocus
                    }
                    .onPreviewKeyEvent {
                        if (it.key != Key.DirectionUp) false
                        else {
                            if (it.type == KeyEventType.KeyDown) runCatching { showcaseEntry.requestFocus() }
                            true
                        }
                    }
            ) }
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
            CompositionLocalProvider(LocalBringIntoViewSpec provides sideways) { NewEpisodesRow(
                episodes = newEpisodes,
                onPlay = ::playNewEpisode,
                onOpenSeries = { openSpotlight(spotlightForCatalog(seriesOf(it))) },
                onFocused = { railPreview.dismiss() }
            ) }
        }

        // ---------- Four explicit cinema categories ----------
        // TV users should not have to open a tiny filter and remember its state. Each
        // destination is now a first-class rail and is rendered only when it has content.
        cinemaRows.forEach { (title, section, kind, isInternational, items) ->
                item(key = "catalog:$title", contentType = "catalog-rail") {
                CompositionLocalProvider(LocalBringIntoViewSpec provides sideways) { Column {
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
                                libraryItems(
                                    sections = latestSections,
                                    kind = kind,
                                    international = isInternational
                                )
                            },
                            { selected -> openSpotlight(spotlightForCatalog(selected)) },
                            if (isInternational) {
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
                Spacer(Modifier.height(4.dp))
                } }
                }
        }

        // On a truly cold start there is no catalogue yet, so keep the
        // cinema doorways close at hand until there is.
        if (cinemaRows.isEmpty() && homeServices.isNotEmpty()) {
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

        item(key = "genre-discovery", contentType = "genre-rail") {
            CompositionLocalProvider(LocalBringIntoViewSpec provides sideways) { GenreDiscoveryRow(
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
                onOpenJourney = onOpenJourney,
                onFocused = { railPreview.dismiss() }
            ) }
        }

        if (providerDoorways.isEmpty()) {
            item(key = "no-services", contentType = "message") {
            Text(
                "هنوز سینمایی تنظیم نشده؛ از تنظیمات یک سرویس اضافه کن.",
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 48.dp, vertical = 20.dp)
            )
            }
        }

        if (cinemaRows.isEmpty()) {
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

/** One film or series row of Home. */
private data class CinemaRow(
    val title: String, val section: CatalogSection?, val kind: CatalogKind, val international: Boolean,
    val items: List<CatalogItem>
)

/** Where the cards of the row in use start: just below its own title. */
private val ROW_CARD_TOP = 62.dp

/** How many of a site's own picks stand before the newest releases in a foreign row. */
private const val LEADING_PICKS = 8
private const val SHOWCASE_KEY = "featured-showcase"
/** With the world picks between them; the row below lists every series. */
private const val EPISODE_SLIDES = 8
