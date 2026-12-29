package com.amin.tvos.ui.spotlight

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.amin.tvos.AminTvApp
import com.amin.tvos.browser.BrowserActivity
import com.amin.tvos.data.ContentMetadataPolicy
import com.amin.tvos.data.EpisodeSourceFallback
import com.amin.tvos.data.PublicTitleMetadataEnricher
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.Episode
import com.amin.tvos.data.sourceOf
import com.amin.tvos.data.model.SeriesEdition
import com.amin.tvos.data.model.Season
import com.amin.tvos.data.model.SpotlightAction
import com.amin.tvos.data.model.SpotlightItem
import com.amin.tvos.data.model.SourceVariant
import com.amin.tvos.data.model.preferDubbedSource
import com.amin.tvos.data.model.TitleMetadata
import com.amin.tvos.data.model.defaultSpotlightAction
import com.amin.tvos.data.model.isDecisionComplete
import com.amin.tvos.data.model.withMetadata
import com.amin.tvos.data.model.withPlaybackSource
import com.amin.tvos.data.model.withFilmRoozInfo
import com.amin.tvos.ui.theme.AminTvTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Native, TV-first title page shared by Iranian and international movies/series.
 *
 * It is intentionally a separate Activity: Back restores the exact Home/Search rail and
 * scroll position, while Live TV remains on its existing one-click BrowserActivity path.
 */
class SpotlightActivity : ComponentActivity() {
    private val app get() = application as AminTvApp
    private var spotlightItem by mutableStateOf<SpotlightItem?>(null)
    private var metadataLoading by mutableStateOf(false)
    /** FilmRooz's record of this title: the info page reads it first, whatever source plays. */
    private var filmRoozInfo by mutableStateOf<TitleMetadata?>(null)
    private var metadataLoader: SpotlightMetadataLoader? = null
    private var sheydaMetadataLoader: SheydaMetadataLoader? = null
    private val publicMetadataEnricher = PublicTitleMetadataEnricher()
    private var showEpisodeNavigator by mutableStateOf(false)
    private var episodeNavLoading by mutableStateOf(false)
    private var episodeNavFailed by mutableStateOf(false)
    private var availableEditions by mutableStateOf<List<SeriesEdition>>(emptyList())
    private var episodeLoader: EpisodeLoader? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hideSystemUi()
        val decodedItem = intent.getStringExtra(EXTRA_ITEM)
            ?.let { encoded -> runCatching { json.decodeFromString<SpotlightItem>(encoded) }.getOrNull() }
        if (decodedItem == null) {
            finish()
            return
        }
        val initialItem = decodedItem
            .preferDubbedSource { id -> app.servicesRepository.findById(id)?.let { it.directPlay != null } }
            .withProviderCapabilities()
        spotlightItem = initialItem
        // Whatever page it was opened from, it is at hand on Home afterwards.
        if (savedInstanceState == null) app.backgroundScope.launch {
            app.shelfRepository.opened(initialItem, intent.getBooleanExtra(EXTRA_FROM_SEARCH, false))
        }
        if (supportsNativeEpisodeNavigator(initialItem)) {
            showEpisodeNavigator = true
            episodeNavLoading = true
        }

        setContent {
            AminTvTheme {
                val spotlightViewModel: SpotlightViewModel = viewModel()
                val favoriteUrls by spotlightViewModel.favoriteUrls.collectAsState()
                val item = (spotlightItem ?: return@AminTvTheme).withFilmRoozInfo(filmRoozInfo)
                val isFavorite = ContentMetadataPolicy.canonicalContentUrl(item.contentUrl) in
                    favoriteUrls

                SpotlightScreen(
                    item = item,
                    isFavorite = isFavorite,
                    metadataLoading = metadataLoading,
                    showEpisodeNavigator = showEpisodeNavigator,
                    trailerServiceUrl = app.servicesRepository.findById("filmrooz")?.url.orEmpty(),
                    startAtEpisodes = intent.getBooleanExtra(EXTRA_START_AT_EPISODES, false),
                    fullScreenEpisodeContent = VERTICAL_EPISODE_PANEL,
                    onBack = { finish() },
                    onToggleFavorite = { spotlightViewModel.toggleFavorite(item) },
                    onSourceSelected = ::selectSource,
                    onOpenPerson = { person, director ->
                        startActivity(com.amin.tvos.ui.person.PersonActivity.intent(this, person, director, item.title))
                    },
                    onAction = { action ->
                        when (action) {
                            SpotlightAction.WATCH, SpotlightAction.CONTINUE -> {
                                if (item.kind == CatalogKind.SERIES) {
                                    // With the scrollable UI, 'Watch' will focus the episodes,
                                    // but if we want to play the latest/next episode, we can openBrowser.
                                    openBrowser(item)
                                } else {
                                    openBrowser(item)
                                }
                            }
                            SpotlightAction.SELECT_EPISODE -> {
                                // Handled implicitly by scrolling down in the UI now
                            }
                            SpotlightAction.LATEST_EPISODE -> openBrowser(item)
                        }
                    },
                    seriesActions = if (HERO_EPISODE_PICKER) { primaryModifier ->
                        val providerPage = EpisodeSourceFallback.titlePage(
                            item.contentUrl, app.servicesRepository.findById(item.serviceId)?.url
                        )?.takeIf { item.serviceId == "mymoviz" }
                        SeriesHeroActions(
                            contentKey = item.contentUrl,
                            editions = availableEditions,
                            isLoading = episodeNavLoading,
                            hasFailed = episodeNavFailed,
                            modifier = primaryModifier,
                            openOnLoad = intent.getBooleanExtra(EXTRA_START_AT_EPISODES, false),
                            onPlay = { episode, season, edition ->
                                openBrowserWithEpisode(item, episode, season, edition)
                            },
                            onUnavailable = providerPage?.let { page -> { openSeriesSource(item, page) } },
                            onRetry = { startEpisodeLoad(item) },
                            failureLabel = "تلاش دوباره",
                            resumeAction = if (item.primaryAction != SpotlightAction.CONTINUE) "" else
                                item.episodeAction.ifBlank {
                                    item.browserStartUrl.takeIf(com.amin.tvos.browser.FarsiLandPolicy::isEpisode).orEmpty()
                                },
                            onResume = { openBrowser(item) }
                        )
                    } else null,
                    episodeNavigatorContent = { focusRequest, onShowDetails ->
                        val providerPage = EpisodeSourceFallback.titlePage(
                            item.contentUrl, app.servicesRepository.findById(item.serviceId)?.url
                        )?.takeIf { item.serviceId == "mymoviz" }
                        if (VERTICAL_EPISODE_PANEL) {
                            SeriesPilotNavigator(
                                item = item, editions = availableEditions,
                                isLoading = episodeNavLoading, hasFailed = episodeNavFailed,
                                focusRequest = focusRequest, mode = LabSeriesMode.DARK,
                                onShowDetails = onShowDetails,
                                onSelectEpisode = { episode, season, edition ->
                                    openBrowserWithEpisode(item, episode, season, edition)
                                },
                                onRetry = { startEpisodeLoad(item) },
                                onOpenProvider = providerPage?.let { page -> { openSeriesSource(item, page) } }
                            )
                        } else EpisodeNavigatorInline(
                            editions = availableEditions,
                            isLoading = episodeNavLoading,
                            hasFailed = episodeNavFailed,
                            posterUrl = item.backdropUrl.ifEmpty { item.posterUrl },
                            contentUrl = item.contentUrl,
                            onEpisodeSelected = { episode, season, edition ->
                                openBrowserWithEpisode(item, episode, season, edition)
                            },
                            onRetry = { startEpisodeLoad(item) },
                            onOpenProvider = providerPage?.let { page -> { openSeriesSource(item, page) } },
                            focusRequest = focusRequest,
                            loadFailureMessage = if (item.serviceId == "mymoviz") "بارگذاری از مای‌موویز ممکن نشد"
                                else "فهرست قسمت‌ها بارگذاری نشد",
                            onUnavailableEpisode = providerPage?.takeIf { item.serviceId == "mymoviz" }
                                ?.let { page -> { openSeriesSource(item, page) } }
                        )
                    }
                )
            }
        }

        if (supportsNativeEpisodeNavigator(initialItem)) {
            startEpisodeLoad(initialItem)
        }
        enrichMetadata(initialItem)
    }

    private fun enrichMetadata(initial: SpotlightItem) {
        val app = application as AminTvApp
        lifecycleScope.launch {
            app.servicesRepository.load()
            app.catalogRepository.load()
            filmRoozInfo = initial.sourceVariants
                .filter { it.providerId == "filmrooz" && it.item.kind == initial.kind }
                .firstNotNullOfOrNull { app.catalogRepository.metadataFor(it.item.contentUrl) }
            val cached = app.catalogRepository.metadataFor(initial.contentUrl)
            if (cached != null && isCurrentSource(initial)) {
                spotlightItem = (spotlightItem ?: initial).withMetadata(cached)
            }
            if (!isCurrentSource(initial)) return@launch
            // A fresh synopsis-only record is not complete. Retry the provider's ordinary
            // title metadata so newly supported credits can appear without clearing app data.
            val cacheIsFresh = cached?.isDecisionComplete() == true &&
                cached.peopleImageVersion >= 1 &&
                cached.artworkLookupVersion >= 4 &&
                System.currentTimeMillis() - cached.fetchedAt < METADATA_MAX_AGE_MS
            if (isFinishing || isDestroyed) return@launch
            if (cacheIsFresh) {
                if (PublicTitleMetadataEnricher.shouldLookup(cached, initial)) {
                    completeFromPublicSource(initial, cached)
                }
                return@launch
            }

            metadataLoading = true
            metadataLoader = SpotlightMetadataLoader(
                activity = this@SpotlightActivity,
                app = app,
                onLoaded = { metadata ->
                    lifecycleScope.launch {
                        app.catalogRepository.saveTitleMetadata(metadata)
                        if (!isCurrentSource(initial)) return@launch
                        val merged = app.catalogRepository.metadataFor(initial.contentUrl)
                            ?: metadata
                        spotlightItem = (spotlightItem ?: initial).withMetadata(merged)
                        if (!PublicTitleMetadataEnricher.shouldLookup(merged, initial)) {
                            metadataLoading = false
                        } else {
                            completeFromPublicSource(initial, merged)
                        }
                    }
                },
                onFailed = {
                    lifecycleScope.launch {
                        if (!isCurrentSource(initial)) return@launch
                        completeFromPublicSource(initial, cached)
                    }
                }
            ).also { it.load(initial) }
        }
    }

    /** Provider-first; public metadata fills only fields that are still absent. */
    private suspend fun completeFromPublicSource(
        initial: SpotlightItem,
        known: TitleMetadata?
    ) {
        if (isFinishing || isDestroyed || !isCurrentSource(initial)) return
        if (!PublicTitleMetadataEnricher.shouldLookup(known, initial)) {
            metadataLoading = false
            return
        }
        metadataLoading = true
        val external = publicMetadataEnricher.lookup(initial, known)
        if (!isCurrentSource(initial)) return
        val attempted = external ?: TitleMetadata(
            contentUrl = initial.contentUrl,
            externalLookupAt = System.currentTimeMillis(),
            externalLookupVersion = PublicTitleMetadataEnricher.LOOKUP_VERSION
        )
        val app = application as AminTvApp
        app.catalogRepository.saveTitleMetadata(attempted)
        val merged = app.catalogRepository.metadataFor(initial.contentUrl) ?: known
        if (merged != null && !isFinishing && !isDestroyed) {
            spotlightItem = (spotlightItem ?: initial).withMetadata(merged)
        }
        if (needsIranianCompletion(initial, merged)) {
            completeFromSheyda(initial)
        } else {
            metadataLoading = false
        }
    }

    /**
     * Iranian provider pages are often synopsis-only. Sheyda's public title UI is a second,
     * exact-match source for Persian directors/cast and never affects the watch destination.
     */
    private fun completeFromSheyda(initial: SpotlightItem) {
        sheydaMetadataLoader?.destroy()
        sheydaMetadataLoader = SheydaMetadataLoader(
            activity = this,
            onLoaded = { metadata ->
                lifecycleScope.launch {
                    val app = application as AminTvApp
                    app.catalogRepository.saveTitleMetadata(metadata)
                    if (!isCurrentSource(initial)) return@launch
                    app.catalogRepository.metadataFor(initial.contentUrl)?.let { merged ->
                        spotlightItem = (spotlightItem ?: initial).withMetadata(merged)
                        // Credits may only become available after Sheyda's fallback.
                        // Give these newly identified people one bounded portrait lookup;
                        // do not recurse into the metadata fallback chain.
                        if ((merged.cast + merged.directors).any { it.imageUrl.isBlank() }) {
                            val portraits = publicMetadataEnricher.lookup(initial, merged)
                            if (!isCurrentSource(initial)) return@launch
                            if (portraits != null) {
                                app.catalogRepository.saveTitleMetadata(portraits)
                                app.catalogRepository.metadataFor(initial.contentUrl)?.let { complete ->
                                    spotlightItem = (spotlightItem ?: initial).withMetadata(complete)
                                }
                            }
                        }
                    }
                    metadataLoading = false
                }
            },
            onFailed = {
                if (isCurrentSource(initial)) metadataLoading = false
            }
        ).also { it.load(initial) }
    }

    /**
     * Switches only the ordinary provider title page behind the canonical card.
     * Existing cookies, provider sessions and persistent library files are untouched.
     */
    private fun selectSource(source: SourceVariant) {
        val current = spotlightItem ?: return
        if (ContentMetadataPolicy.isSameTopLevelPage(current.contentUrl, source.item.contentUrl)) {
            return
        }

        metadataLoader?.destroy()
        metadataLoader = null
        sheydaMetadataLoader?.destroy()
        sheydaMetadataLoader = null
        episodeLoader?.destroy()
        episodeLoader = null
        metadataLoading = false
        availableEditions = emptyList()
        episodeNavLoading = false
        episodeNavFailed = false

        val switched = current.withPlaybackSource(
            source = source,
            // A provider becomes eligible for one-click playback only after its ordinary
            // signed-in watch flow has been inspected and shipped as adapter capability.
            providerSupportsDirectPlay =
                app.servicesRepository.findById(source.providerId)?.directPlay != null
        ).withProviderCapabilities()
        spotlightItem = switched
        showEpisodeNavigator = supportsNativeEpisodeNavigator(switched)
        if (showEpisodeNavigator) startEpisodeLoad(switched)
        // Source selection is only a playback decision. Re-loading that provider's metadata here
        // made the entire canonical panel (notably IMDb rating and language badges) visibly jump.
    }

    private fun SpotlightItem.withProviderCapabilities(): SpotlightItem {
        // Native series have a real in-app season/episode navigator.  A catalog item can still
        // arrive here with WATCH as its legacy/default action; leaving that action unchanged
        // sends the first click back to the provider's detail page and defeats the TV flow.
        if (kind == CatalogKind.SERIES && supportsNativeEpisodeNavigator(this) &&
            primaryAction == SpotlightAction.WATCH
        ) {
            return copy(primaryAction = SpotlightAction.SELECT_EPISODE)
        }
        if (kind != CatalogKind.SERIES || supportsNativeEpisodeNavigator(this)) return this
        // Unknown providers keep the normal one-click website flow until their
        // season/episode DOM has been characterized and added to the native navigator.
        return copy(
            primaryAction = SpotlightAction.WATCH,
            directPlay = app.servicesRepository.findById(serviceId)?.directPlay != null
        )
    }

    private fun supportsNativeEpisodeNavigator(item: SpotlightItem): Boolean =
        item.kind == CatalogKind.SERIES && item.serviceId in NATIVE_EPISODE_PROVIDERS

    private fun isCurrentSource(candidate: SpotlightItem): Boolean =
        spotlightItem?.let { current ->
            ContentMetadataPolicy.isSameTopLevelPage(current.contentUrl, candidate.contentUrl)
        } == true

    private fun needsIranianCompletion(
        initial: SpotlightItem,
        metadata: TitleMetadata?
    ): Boolean = (
        initial.serviceId.equals("parsiflix", true) ||
            initial.country.contains("ایران") || initial.country.contains("Iran", true)
        ) && (
        metadata?.summary.isNullOrBlank() ||
            metadata?.directors.isNullOrEmpty() || metadata?.cast.isNullOrEmpty()
        )

    private fun openBrowserWithEpisode(
        item: SpotlightItem,
        episode: Episode,
        season: Season,
        edition: SeriesEdition
    ) {
        val source = item.sourceOf(episode)
        startActivity(
            com.amin.tvos.browser.BrowserActivity.intent(
                context = this,
                serviceId = source.serviceId,
                // Episode selection always starts from the stable title page, never
                // from a previously saved player page belonging to another episode.
                url = source.contentUrl,
                resumePosition = 0L,
                contentUrl = source.contentUrl,
                contentTitle = item.title,
                contentPoster = item.posterUrl,
                contentBackdrop = item.backdropUrl,
                autoResume = false,
                directPlay = true,
                smSeason = season.id,
                smQuality = edition.resolution,
                smEpisode = episode.actionPayload,
                episodeLabel = episode.title
            )
        )
    }

    private fun openSeriesSource(item: SpotlightItem, titlePage: String) {
        // This is a manual way out, not a playback or resume request.
        startActivity(
            BrowserActivity.intent(
                context = this,
                serviceId = item.serviceId,
                url = titlePage,
                contentUrl = titlePage,
                contentTitle = item.title,
                contentPoster = item.posterUrl,
                contentBackdrop = item.backdropUrl
            )
        )
    }

    private fun openBrowser(item: SpotlightItem) {
        startActivity(
            BrowserActivity.intent(
                context = this,
                serviceId = item.serviceId,
                url = if (item.episodeAction.isNotBlank()) item.contentUrl
                    else item.browserStartUrl.ifBlank { item.contentUrl },
                resumePosition = item.resumePosition,
                contentUrl = item.contentUrl,
                contentTitle = item.title,
                contentPoster = item.posterUrl,
                contentBackdrop = item.backdropUrl,
                autoResume = item.autoResume,
                directPlay = item.directPlay,
                resumeStrategyOverride = item.resumeStrategy,
                actionButtonTextPatterns = item.actionButtonTextPatterns,
                smEpisode = item.episodeAction.takeIf { it.isNotBlank() },
                smSeason = item.episodeSeason.takeIf { it.isNotBlank() },
                smQuality = item.episodeQuality.takeIf { it.isNotBlank() }
            )
        )
    }

    private fun hideSystemUi() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    override fun onDestroy() {
        metadataLoader?.destroy()
        metadataLoader = null
        sheydaMetadataLoader?.destroy()
        sheydaMetadataLoader = null
        episodeLoader?.destroy()
        episodeLoader = null
        super.onDestroy()
    }

    private fun startEpisodeLoad(item: SpotlightItem) {
        val app = application as AminTvApp
        episodeNavLoading = true
        episodeNavFailed = false
        episodeLoader?.destroy()
        episodeLoader = EpisodeLoader(
            activity = this,
            app = app,
            onLoaded = { editions ->
                availableEditions = editions
                episodeNavLoading = false
            },
            onFailed = {
                episodeNavLoading = false
                episodeNavFailed = true
            }
        ).also { it.load(item) }
    }

    companion object {
        private const val VERTICAL_EPISODE_PANEL = true
        /** Season/episode choice lives in the Hero as an upward dropdown (no scrolling). */
        private const val HERO_EPISODE_PICKER = true
        private val NATIVE_EPISODE_PROVIDERS = setOf("parsiflix", "farsiland", "filmrooz", "mymoviz")
        private const val EXTRA_ITEM = "spotlight_item"
        private const val EXTRA_START_AT_EPISODES = "spotlight_start_at_episodes"
        private const val METADATA_MAX_AGE_MS = 14L * 24L * 60L * 60L * 1_000L
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        private const val EXTRA_FROM_SEARCH = "fromSearch"

        fun intent(context: Context, item: SpotlightItem, startAtEpisodes: Boolean = false, fromSearch: Boolean = false): Intent =
            Intent(context, SpotlightActivity::class.java)
                .putExtra(EXTRA_ITEM, json.encodeToString(item))
                .putExtra(EXTRA_START_AT_EPISODES, startAtEpisodes)
                .putExtra(EXTRA_FROM_SEARCH, fromSearch)
    }
}
