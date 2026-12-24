package com.amin.tvos.ui.home

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.amin.tvos.AminTvApp
import com.amin.tvos.BuildConfig
import com.amin.tvos.data.ContentMetadataPolicy
import com.amin.tvos.data.PublicTitleMetadataEnricher
import com.amin.tvos.data.model.CatalogFilter
import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.CatalogSection
import com.amin.tvos.data.model.catalogKindFromUrl
import com.amin.tvos.data.model.MovieItem
import com.amin.tvos.data.model.PlaybackSession
import com.amin.tvos.data.model.StreamingService
import com.amin.tvos.data.model.SpotlightItem
import com.amin.tvos.data.model.TitleMetadata
import com.amin.tvos.update.ReleaseInfo
import com.amin.tvos.update.UpdateState
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import com.amin.tvos.diagnostics.StartupDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn

class HomeViewModel(app: Application) : AndroidViewModel(app) {

    private val tvApp = app as AminTvApp
    private val servicesRepo = tvApp.servicesRepository
    private val libraryRepo = tvApp.libraryRepository
    private val catalogRepo = tvApp.catalogRepository
    private val settingsRepo = tvApp.settingsRepository
    private val updateRepo = tvApp.updateRepository
    private val metadataEnricher = PublicTitleMetadataEnricher()
    private val metadataEnrichmentInFlight = mutableSetOf<String>()
    private var refreshJob: Job? = null

    val services: StateFlow<List<StreamingService>> = servicesRepo.services

    /** Rows Home already computed; survives opening another page. Main thread only. */
    val homeValues = HomeValueCache()

    // ---- "Latest" rows ----

    val catalogSections: StateFlow<List<CatalogSection>> = catalogRepo.homeSections
    // Library selectors must never treat the compact startup window as the full archive.
    val fullCatalogSections: StateFlow<List<CatalogSection>> = catalogRepo.sections
    val fullCatalogReady: StateFlow<Boolean> = catalogRepo.loaded
    val refreshingCatalogServices: StateFlow<Set<String>> =
        catalogRepo.refreshingServices

    val titleMetadata: StateFlow<Map<String, com.amin.tvos.data.model.TitleMetadata>> =
        catalogRepo.titleMetadata

    private val newEpisodesRepo = tvApp.newEpisodesRepository
    val newEpisodes: StateFlow<List<com.amin.tvos.data.NewEpisode>> = newEpisodesRepo.episodes

    fun refreshNewEpisodes(force: Boolean = false) = viewModelScope.launch {
        newEpisodesRepo.load()
        // Home's own first reads and pictures come first.
        if (!force) delay(NEW_EPISODES_DELAY_MS)
        val names = catalogRepo.section(IRANIAN_SERVICE_ID)?.let { it.series + it.all }.orEmpty()
            .filter { it.kind == CatalogKind.SERIES && it.title.any { c -> c in '\u0600'..'\u06ff' } }
            .associate { ContentMetadataPolicy.canonicalContentUrl(it.contentUrl) to it.title }
        newEpisodesRepo.refresh(names, force)
    }

    fun section(serviceId: String): CatalogSection? =
        catalogSections.value.firstOrNull { it.serviceId == serviceId }

    private fun filterFlow(serviceId: String): StateFlow<CatalogFilter> =
        settingsRepo.catalogFilter(serviceId)
            .stateIn(viewModelScope, SharingStarted.Eagerly, CatalogFilter.ALL)

    val iranianFilter: StateFlow<CatalogFilter> = filterFlow(IRANIAN_SERVICE_ID)
    val internationalFilter: StateFlow<CatalogFilter> = filterFlow(INTERNATIONAL_SERVICE_ID)

    fun setCatalogFilter(serviceId: String, filter: CatalogFilter) = viewModelScope.launch {
        settingsRepo.setCatalogFilter(serviceId, filter)
    }

    /** Used by the greeting's "show me movies / series" suggestion. */
    fun setAllCatalogFilters(filter: CatalogFilter) = viewModelScope.launch {
        settingsRepo.setCatalogFilter(IRANIAN_SERVICE_ID, filter)
        settingsRepo.setCatalogFilter(INTERNATIONAL_SERVICE_ID, filter)
    }

    /** One random title from the cached rows, for the greeting's "surprise me". */
    fun randomCatalogItem(): CatalogItem? =
        fullCatalogSections.value.ifEmpty { catalogSections.value }.flatMap { it.all }.randomOrNull()

    /** One random film (never a series) for the top bar's "random film" chip. */
    fun randomMovie(): CatalogItem? =
        fullCatalogSections.value.ifEmpty { catalogSections.value }.flatMap { it.all }
            .filter { it.kind == CatalogKind.MOVIE }.randomOrNull()

    /**
     * Enrich only the currently visible Hero title. Results are cached in the same title
     * repository used by Spotlight, so carousel motion never starts duplicate requests.
     */
    fun enrichHeroMetadata(item: SpotlightItem) {
        val key = ContentMetadataPolicy.canonicalContentUrl(item.contentUrl)
        if (!metadataEnrichmentInFlight.add(key)) return
        viewModelScope.launch {
            try {
                val known = catalogRepo.metadataFor(item.contentUrl)
                if (!PublicTitleMetadataEnricher.shouldLookup(known, item)) return@launch
                val enriched = metadataEnricher.lookup(item, known) ?: TitleMetadata(
                    contentUrl = item.contentUrl,
                    externalLookupAt = System.currentTimeMillis(),
                    externalLookupVersion = PublicTitleMetadataEnricher.LOOKUP_VERSION
                )
                catalogRepo.saveTitleMetadata(enriched)
            } finally {
                metadataEnrichmentInFlight.remove(key)
            }
        }
    }

    val continueWatching: StateFlow<List<PlaybackSession>> =
        libraryRepo.playbackSessions
            .combine(servicesRepo.services) { sessions, configuredServices ->
                libraryRepo.continueWatching(sessions).map { session ->
                    session.copy(
                        // Its configured name is "Iranian films", which is wrong under a series.
                        serviceName = if (session.serviceId == IRANIAN_SERVICE_ID) "فارسی‌لند" else configuredServices.firstOrNull {
                            it.id == session.serviceId
                        }?.name ?: session.serviceName
                    )
                }
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * Title-level membership comes from the signed-in account Recent row plus local Aminema
     * sessions. Episode progress is intentionally not invented when the provider only knows the
     * title: Home shows release metadata until exact local playback is available.
     */
    val mySeries: StateFlow<List<PlaybackSession>> =
        libraryRepo.playbackSessions
            .combine(servicesRepo.services) { sessions, configuredServices ->
                com.amin.tvos.data.FollowedSeries.merge(sessions).asSequence()
                    .filter { session ->
                        catalogKindFromUrl(session.contentUrl) == CatalogKind.SERIES
                    }
                    .distinctBy { it.contentUrl.trimEnd('/') }
                    .sortedByDescending { it.lastPlayed }
                    .map { session ->
                        session.copy(
                            // Its configured name is "Iranian films", which is wrong under a series.
                        serviceName = if (session.serviceId == IRANIAN_SERVICE_ID) "فارسی‌لند" else configuredServices.firstOrNull {
                                it.id == session.serviceId
                            }?.name ?: session.serviceName
                        )
                    }
                    .take(20)
                    .toList()
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val recentlyOpened: StateFlow<List<MovieItem>> = combine(
        libraryRepo.items,
        servicesRepo.services,
        catalogRepo.sections
    ) { list, configuredServices, sections ->
            val catalogByUrl = sections
                .flatMap { it.all + it.movies + it.series + it.popularSeries + it.curatedMovies }
                .distinctBy {
                    ContentMetadataPolicy.canonicalContentUrl(it.contentUrl)
                }
                .associateBy {
                    ContentMetadataPolicy.canonicalContentUrl(it.contentUrl)
                }
            list.asSequence()
                .filterNot { item ->
                    val service = configuredServices.firstOrNull {
                        it.id == item.serviceId
                    }
                    when {
                        service == null -> genericExcluded(item.url)
                        isServiceRoot(item.url, service.url) -> true
                        service.playbackUrlPatterns.any { matches(it, item.url) } -> true
                        service.excludedUrlPatterns.any { matches(it, item.url) } -> true
                        service.contentUrlPatterns.isNotEmpty() ->
                            service.contentUrlPatterns.none { matches(it, item.url) }
                        else -> genericExcluded(item.url)
                    }
                }
                // A legacy SPA race could save the generic ParsiFlix shell under a real
                // movie URL. Keep the movie only when catalog metadata can repair it.
                .filter { item ->
                    !isGenericShellTitle(item) ||
                        catalogByUrl.containsKey(
                            ContentMetadataPolicy.canonicalContentUrl(item.url)
                        )
                }
                .map { item ->
                    val catalog = catalogByUrl[
                        ContentMetadataPolicy.canonicalContentUrl(item.url)
                    ]
                    item.copy(
                        title = if (isGenericShellTitle(item)) {
                            catalog?.title ?: item.title
                        } else {
                            item.title
                        },
                        posterUrl = catalog?.posterUrl.orEmpty().ifBlank {
                            item.posterUrl
                        },
                        serviceName = configuredServices.firstOrNull {
                            it.id == item.serviceId
                        }?.name ?: item.serviceName
                    )
                }
                .sortedByDescending { it.lastOpened }
                .take(20)
                .toList()
        }
        .flowOn(Dispatchers.Default)
        // The Home rail is hidden. Keep history and its projection available without
        // rebuilding a second full catalog index on cold start.
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), emptyList())

    val favorites: StateFlow<List<MovieItem>> = libraryRepo.items
        .combine(servicesRepo.services) { list, configuredServices ->
            list.filter { it.isFavorite }.map { item ->
                item.copy(
                    serviceName = configuredServices.firstOrNull {
                        it.id == item.serviceId
                    }?.name ?: item.serviceName
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // ---- Self-update ----

    val updateState: StateFlow<UpdateState> = updateRepo.state

    init {
        refresh()
        viewModelScope.launch {
            // Home's own first reads and posters come first; the release check can wait.
            delay(UPDATE_CHECK_DELAY_MS)
            checkForUpdate()
        }
        viewModelScope.launch {
            catalogRepo.sections.collect { sections ->
                libraryRepo.repairMetadata(
                    sections.flatMap {
                        it.all + it.movies + it.series + it.popularSeries + it.curatedMovies
                    }
                )
            }
        }
    }

    fun refresh() {
        refreshNewEpisodes()
        // init and the first ON_RESUME can arrive together. Share that read rather than
        // decoding the entire catalogue twice before Home has even drawn.
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            StartupDiagnostics.mark("cache.load.start")
            coroutineScope {
                launch { servicesRepo.load(); StartupDiagnostics.mark("services.loaded") }
                launch { libraryRepo.load(); StartupDiagnostics.mark("library.loaded") }
                launch { catalogRepo.load(); StartupDiagnostics.mark("catalog.loaded") }
            }
            StartupDiagnostics.mark("cache.load.end")
        }
    }

    /** Cold-start check, silent unless a release newer than any previously skipped one exists. */
    fun checkForUpdate() = viewModelScope.launch {
        val release = updateRepo.checkForUpdate(
            BuildConfig.VERSION_CODE,
            BuildConfig.VERSION_NAME
        ) ?: return@launch
        val skipped = settingsRepo.skippedUpdateVersionCode.first()
        // The value is the identity of the one release the user skipped, not a permanent
        // minimum. A future release can use an explicit Android code after an older semantic
        // fallback, so equality is the only safe suppression rule.
        if (release.versionCode != skipped) {
            updateRepo.publishState(UpdateState.Available(release))
        }
    }

    /** Settings' manual "check now" — ignores any previously skipped version. */
    fun checkForUpdateManually() = viewModelScope.launch {
        updateRepo.publishState(UpdateState.Checking)
        val release = updateRepo.checkForUpdate(
            BuildConfig.VERSION_CODE,
            BuildConfig.VERSION_NAME
        )
        updateRepo.publishState(
            if (release != null) UpdateState.Available(release) else UpdateState.Idle
        )
    }

    fun skipUpdate(release: ReleaseInfo) = viewModelScope.launch {
        settingsRepo.setSkippedUpdateVersionCode(release.versionCode)
        updateRepo.publishState(UpdateState.Idle)
    }

    fun downloadAndInstall(release: ReleaseInfo, context: Context) = viewModelScope.launch {
        if (!updateRepo.canRequestInstalls()) {
            context.startActivity(
                updateRepo.unknownSourcesSettingsIntent()
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return@launch
        }
        updateRepo.publishState(UpdateState.Downloading(release, 0))
        val file: File = try {
            updateRepo.download(release) { percent ->
                updateRepo.publishState(UpdateState.Downloading(release, percent))
            }
        } catch (error: Exception) {
            updateRepo.publishState(
                UpdateState.Failed(release, error.message ?: "Download failed")
            )
            return@launch
        }
        context.startActivity(updateRepo.installIntent(file))
        updateRepo.publishState(UpdateState.Idle)
    }

    fun toggleFavorite(id: String) = viewModelScope.launch {
        libraryRepo.toggleFavorite(id)
    }

    private fun matches(pattern: String, value: String): Boolean =
        runCatching {
            Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(value)
        }.getOrDefault(false)

    private fun genericExcluded(url: String): Boolean =
        Regex(
            """(?:^|/)(?:login|signin|sign-in|auth|account|profile|settings)(?:/|$)""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(url)

    private fun isGenericShellTitle(item: MovieItem): Boolean {
        return ContentMetadataPolicy.isGenericShellTitle(
            item.title,
            item.serviceId,
            item.serviceName
        )
    }

    companion object {
        private const val UPDATE_CHECK_DELAY_MS = 6_000L
        private const val NEW_EPISODES_DELAY_MS = 4_000L
        /** Internal adapter ids; Home only ever shows «ایرانی» and «خارجی». */
        const val IRANIAN_SERVICE_ID = "farsiland"
        const val INTERNATIONAL_SERVICE_ID = "filmrooz"
        const val MYMOVIZ_SERVICE_ID = "mymoviz"
    }

    private fun isServiceRoot(current: String, home: String): Boolean =
        runCatching {
            val currentUri = android.net.Uri.parse(current)
            val homeUri = android.net.Uri.parse(home)
            currentUri.host.equals(homeUri.host, ignoreCase = true) &&
                currentUri.path.orEmpty().trimEnd('/').ifBlank { "/" } ==
                homeUri.path.orEmpty().trimEnd('/').ifBlank { "/" } &&
                currentUri.query.isNullOrBlank()
        }.getOrDefault(false)
}
