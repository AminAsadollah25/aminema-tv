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
import com.amin.tvos.data.Shelf
import com.amin.tvos.data.Shelves
import com.amin.tvos.ui.metadata.compactEpisodeLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn

class HomeViewModel(app: Application) : AndroidViewModel(app) {

    private val tvApp = app as AminTvApp
    private val servicesRepo = tvApp.servicesRepository
    private val libraryRepo = tvApp.libraryRepository
    private val catalogRepo = tvApp.catalogRepository
    private val settingsRepo = tvApp.settingsRepository
    private val updateRepo = tvApp.updateRepository
    private val shelfRepo = tvApp.shelfRepository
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

    val playbackSessions: StateFlow<List<PlaybackSession>> = libraryRepo.playbackSessions

    /** «دم دستت» and «تاریخچه», re-sorted when something is played, opened or published. */
    val shelves: StateFlow<Shelves> = combine(
        shelfRepo.data, catalogRepo.sections, newEpisodesRepo.episodes
    ) { data, sections, episodes ->
        val wanted = data.titles.filter { it.kind == CatalogKind.SERIES }.mapTo(HashSet()) { Shelf.key(it.kind, it.title) }
        val latest = HashMap<String, Pair<Int, Int>>()
        fun add(title: String, season: Int, episode: Int) {
            val key = Shelf.key(CatalogKind.SERIES, title)
            if (key !in wanted || episode <= 0) return
            val old = latest[key]
            if (old == null || compareValuesBy(season to episode, old, { it.first }, { it.second }) > 0) latest[key] = season to episode
        }
        if (wanted.isNotEmpty()) {
            for (section in sections) for (list in listOf(section.series, section.all, section.popularSeries)) for (item in list) {
                if (item.kind != CatalogKind.SERIES || item.episodeLabel.isBlank()) continue
                val label = compactEpisodeLabel(item.episodeLabel)
                fun number(word: String) = Regex("$word (\\d+)").find(label.map { if (it in '۰'..'۹') '0' + (it - '۰') else it }
                    .joinToString(""))?.groupValues?.get(1)?.toIntOrNull() ?: 0
                add(item.title, number("فصل"), number("قسمت"))
            }
            // FarsiLand writes no season for a series that has only one.
            for (episode in episodes) add(episode.title, episode.season.coerceAtLeast(1), episode.number)
        }
        Shelf.arrange(data, latest, System.currentTimeMillis())
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, Shelves())

    fun putAway(key: String, away: Boolean) = viewModelScope.launch { shelfRepo.putAway(key, away) }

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
            shelfRepo.load()
            libraryRepo.playbackSessions.collect { shelfRepo.observe(it) }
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

    companion object {
        private const val UPDATE_CHECK_DELAY_MS = 6_000L
        private const val NEW_EPISODES_DELAY_MS = 4_000L
        /** Internal adapter ids; Home only ever shows «ایرانی» and «خارجی». */
        const val IRANIAN_SERVICE_ID = "farsiland"
        const val INTERNATIONAL_SERVICE_ID = "filmrooz"
        const val MYMOVIZ_SERVICE_ID = "mymoviz"
    }
}
