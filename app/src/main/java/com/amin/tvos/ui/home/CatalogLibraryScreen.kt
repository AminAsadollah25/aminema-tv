package com.amin.tvos.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as columnItems
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import com.amin.tvos.data.CrossSourceDubbing
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.amin.tvos.data.ContentMetadataPolicy
import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.CatalogSection
import com.amin.tvos.ui.components.CatalogCard
import com.amin.tvos.ui.components.FocusableCard
import com.amin.tvos.ui.components.GlassBarDivider
import com.amin.tvos.ui.components.GlassBarItem
import com.amin.tvos.ui.components.GlassBarMenu
import com.amin.tvos.ui.components.LanguageBadge
import com.amin.tvos.ui.components.PageHeader
import com.amin.tvos.ui.components.authenticatedPosterModel
import com.amin.tvos.ui.theme.CinemaRed
import com.amin.tvos.ui.theme.Ink
import com.amin.tvos.ui.theme.SurfaceElevated
import com.amin.tvos.ui.theme.TextPrimary
import com.amin.tvos.ui.theme.TextSecondary
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.collectLatest
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amin.tvos.ui.theme.AminShapes
import com.amin.tvos.ui.metadata.toGenreNames

private enum class LibraryTypeFilter(val label: String) {
    ALL("همه"),
    MOVIES("فیلم"),
    SERIES("سریال")
}

private enum class LibrarySort(val label: String) {
    ORIGINAL("جدیدترین"),
    TITLE("عنوان"),
    YEAR("سال"),
    RATING("امتیاز")
}

private enum class LibraryViewMode {
    GRID,
    LIST
}

/**
 * Full-screen, TV-friendly view of one Home catalog rail.
 *
 * The source list is already canonicalized by Home. Both presentations reveal the result in
 * small pages as the user approaches the end, so a large archive never creates every card at
 * once. The provider adapters currently hand this screen the verified cached window; extending
 * that window is deliberately separate from the UI and never touches cookies or login state.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CatalogLibraryScreen(
    title: String,
    itemsProvider: () -> List<CatalogItem>,
    catalogRevision: List<CatalogSection>,
    refreshingServices: Set<String>,
    providerIds: Set<String>,
    onRefresh: () -> Unit,
    onLoadMore: (Int, () -> Unit) -> Unit,
    onBack: () -> Unit,
    onOpen: (CatalogItem) -> Unit,
    catalogReady: Boolean = true,
    quickPreview: HomePreviewBinding? = null
) {
    val previewState = remember { HomeRailPreviewState() }
    val preview = remember(quickPreview) { quickPreview?.copy(state = previewState) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    HomeRailPreviewEffects(previewState, lifecycle == Lifecycle.State.RESUMED)
    // A focus/filter recomposition must not re-merge the entire archive. Resolve one
    // immutable snapshot per catalogue revision, away from the TV's drawing thread.
    val resolvedItems by androidx.compose.runtime.produceState<List<CatalogItem>?>(
        initialValue = null,
        key1 = catalogRevision, key2 = title, key3 = providerIds to catalogReady
    ) {
        if (!catalogReady) {
            value = null
            return@produceState
        }
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            // The list may come from one site while the dub of a title is on the other.
            CrossSourceDubbing.mark(itemsProvider(), catalogRevision)
        }
    }
    val items = resolvedItems.orEmpty()
    val allowRemoteLoading = providerIds.isNotEmpty()
    var typeFilter by remember { mutableStateOf(LibraryTypeFilter.ALL) }
    // Nearly every title has Persian subtitles, so the one useful choice is "dubbed only".
    var dubbedOnly by remember { mutableStateOf(false) }
    var genreFilter by remember { mutableStateOf(ALL_GENRES) }
    var sort by remember { mutableStateOf(LibrarySort.ORIGINAL) }
    var viewMode by remember { mutableStateOf(LibraryViewMode.GRID) }
    var visibleCount by remember { mutableStateOf(PAGE_SIZE) }
    val loadedPageLimit = catalogRevision
        .filter { it.serviceId in providerIds }
        .maxOfOrNull(CatalogSection::loadedPageLimit)
        ?.coerceAtLeast(DEFAULT_PAGE_LIMIT)
        ?: DEFAULT_PAGE_LIMIT
    var requestedPageLimit by remember(providerIds) {
        mutableStateOf(loadedPageLimit + PAGE_STEP)
    }
    var isLoadingMore by remember { mutableStateOf(false) }
    var noMoreItems by remember { mutableStateOf(false) }
    var itemCountBeforeLoad by remember { mutableStateOf(-1) }
    var loadCompletionToken by remember { mutableStateOf(0) }
    val isRefreshing = providerIds.any { it in refreshingServices }
    // A provider can finish a deeper background request while this route is open. Keep the
    // next request ahead of the cache instead of re-fetching an already-loaded page window.
    LaunchedEffect(loadedPageLimit) {
        if (!isLoadingMore && loadedPageLimit > requestedPageLimit) {
            requestedPageLimit = loadedPageLimit + PAGE_STEP
        }
    }
    val providerHasMore = catalogRevision.any { section ->
        section.serviceId in providerIds && (
            section.hasMoreAll ||
                section.hasMoreMovies ||
                section.hasMoreSeries ||
                section.hasMorePopularSeries ||
                section.hasMoreCuratedMovies
            )
    }
    val genresByUrl = remember(items) {
        items.associate { it.contentUrl to it.genres.flatMap(String::toGenreNames).distinct() }
    }
    // Most common first, so the useful ones are next to each other on a remote.
    val genres = remember(genresByUrl) {
        listOf(ALL_GENRES) + genresByUrl.values.flatten()
            // A stray untranslated label is one title's tag, not a genre anybody browses by.
            .filter { name -> name.any { it in '\u0600'..'\u06FF' } }
            .groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(MAX_GENRE_FILTERS).map { it.key }
    }
    val syncLabel = remember(catalogRevision, providerIds) {
        catalogRevision.filter { it.serviceId in providerIds }.maxOfOrNull(CatalogSection::syncedAt)
            ?.takeIf { it > 0L }?.let(::lastSyncLabel)
    }
    // Only offer a choice that can change something in this list.
    val hasBothKinds = remember(items) {
        items.any { it.kind == CatalogKind.MOVIE } && items.any { it.kind == CatalogKind.SERIES }
    }
    val hasDubbed = remember(items) { items.any { it.hasPersianDub } }
    LaunchedEffect(genres, genreFilter) {
        if (genreFilter !in genres) genreFilter = ALL_GENRES
    }
    val visibleItems = remember(items, typeFilter, dubbedOnly, genreFilter, sort) {
        items
            .asSequence()
            .distinctBy { ContentMetadataPolicy.canonicalContentUrl(it.contentUrl) }
            .filter { item ->
                typeFilter == LibraryTypeFilter.ALL ||
                    (typeFilter == LibraryTypeFilter.MOVIES && item.kind == CatalogKind.MOVIE) ||
                    (typeFilter == LibraryTypeFilter.SERIES && item.kind == CatalogKind.SERIES)
            }
            .filter { item -> !dubbedOnly || item.hasPersianDub }
            .filter { item -> genreFilter == ALL_GENRES || genreFilter in genresByUrl[item.contentUrl].orEmpty() }
            .let { sequence ->
                when (sort) {
                    LibrarySort.ORIGINAL -> sequence
                    LibrarySort.TITLE -> sequence.sortedBy { it.title.lowercase() }
                    LibrarySort.YEAR -> sequence.sortedByDescending { it.year.toIntOrNull() ?: 0 }
                    LibrarySort.RATING -> sequence.sortedByDescending {
                        it.rating.replace('٫', '.').toDoubleOrNull() ?: 0.0
                    }
                }
            }
            .toList()
    }
    val gridState = rememberLazyListState()
    val listState = rememberLazyListState()
    val filterKey = listOf(typeFilter, dubbedOnly, genreFilter, sort, viewMode)
    LaunchedEffect(filterKey) {
        visibleCount = PAGE_SIZE
    }
    LaunchedEffect(loadCompletionToken) {
        if (loadCompletionToken == 0) return@LaunchedEffect
        // Give the repository-backed selector one frame before deciding whether the archive
        // actually grew.
        kotlinx.coroutines.delay(250L)
        val latestItems = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            itemsProvider()
        }
        val latestProviderHasMore = catalogRevision.any { section ->
            section.serviceId in providerIds && (
                section.hasMoreAll || section.hasMoreMovies ||
                    section.hasMoreSeries || section.hasMorePopularSeries ||
                    section.hasMoreCuratedMovies
                )
        }
        noMoreItems = latestItems.size <= itemCountBeforeLoad && !latestProviderHasMore
        isLoadingMore = false
    }
    val displayedItems = remember(visibleItems, visibleCount) {
        visibleItems.take(visibleCount)
    }
    val viewport = LocalConfiguration.current.screenWidthDp
    val columns = ((viewport - 76) / 200).coerceAtLeast(1)
    val gridRows = remember(displayedItems, columns) { displayedItems.chunked(columns) }
    val hasMoreItems = displayedItems.size < visibleItems.size

    fun requestMore() {
        // A worker is still building the cached index: an empty viewport is not evidence
        // that another provider page is needed. Avoid booting a WebView on library entry.
        if (resolvedItems == null) return
        when {
            displayedItems.size < visibleItems.size -> {
                visibleCount = (visibleCount + PAGE_SIZE).coerceAtMost(visibleItems.size)
            }
            // The first library window may come from an older cache without the new hasMore
            // flags. Allow one probe refresh; the provider result then decides whether to stop.
            allowRemoteLoading && !noMoreItems && !isRefreshing && !isLoadingMore && loadedPageLimit < MAX_PAGE_LIMIT -> {
                requestedPageLimit = (loadedPageLimit + PAGE_STEP).coerceAtMost(MAX_PAGE_LIMIT)
                itemCountBeforeLoad = items.size
                isLoadingMore = true
                onLoadMore(requestedPageLimit) {
                    loadCompletionToken += 1
                }
            }
        }
    }

    LaunchedEffect(gridState, gridRows.size, displayedItems.size, visibleItems.size, viewMode, isRefreshing, resolvedItems == null) {
        if (viewMode != LibraryViewMode.GRID) return@LaunchedEffect
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .filter { lastIndex ->
                lastIndex >= 0 && lastIndex >= gridRows.lastIndex - LOAD_AHEAD / columns
            }
            .collectLatest {
                requestMore()
            }
    }
    LaunchedEffect(listState, displayedItems.size, visibleItems.size, viewMode, isRefreshing, resolvedItems == null) {
        if (viewMode != LibraryViewMode.LIST) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .filter { lastIndex ->
                lastIndex >= 0 && lastIndex >= displayedItems.lastIndex - LOAD_AHEAD
            }
            .collectLatest {
                requestMore()
            }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Ink)
            .trackRailPreviewPointer(previewState)
    ) {
        PageHeader(
            title = title,
            subtitle = when {
                isRefreshing -> "در حال بروزرسانی…"
                resolvedItems == null -> "در حال آماده‌سازی…"
                allowRemoteLoading -> listOfNotNull("${visibleItems.size} عنوان", syncLabel).joinToString(" · ")
                else -> "${visibleItems.size} عنوان از آرشیو ذخیره‌شده"
            },
            onBack = onBack,
            modifier = Modifier.padding(start = 48.dp, end = 48.dp, top = 28.dp, bottom = 14.dp)
        ) {
            if (hasBothKinds) GlassBarMenu(
                "نوع", LibraryTypeFilter.entries.map { it.label }, typeFilter.label,
                { label -> typeFilter = LibraryTypeFilter.entries.first { it.label == label } }
            )
            if (genres.size > 2) GlassBarMenu(
                "ژانر", genres, genreFilter, { genreFilter = it }, columns = 4
            )
            if (hasDubbed || dubbedOnly) GlassBarItem(
                if (dubbedOnly) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                if (dubbedOnly) "نمایش همهٔ نسخه‌ها" else "فقط دوبله فارسی",
                text = "دوبله فارسی",
                iconTint = if (dubbedOnly) CinemaRed else null,
                textColor = if (dubbedOnly) CinemaRed else null
            ) { dubbedOnly = !dubbedOnly }
            GlassBarMenu(
                LibrarySort.ORIGINAL.label, LibrarySort.entries.map { it.label }, sort.label,
                { label -> sort = LibrarySort.entries.first { it.label == label } }
            )
            GlassBarDivider()
            val grid = viewMode == LibraryViewMode.GRID
            GlassBarItem(
                if (grid) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView,
                if (grid) "نمای فهرست" else "نمای کاشی"
            ) { viewMode = if (grid) LibraryViewMode.LIST else LibraryViewMode.GRID }
            if (allowRemoteLoading) GlassBarItem(
                Icons.Filled.Sync, "بروزرسانی", enabled = !isRefreshing,
                iconTint = if (isRefreshing) CinemaRed else null, onClick = onRefresh
            )
        }

        if (visibleItems.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (resolvedItems == null) {
                    CircularProgressIndicator(color = CinemaRed)
                } else {
                    Text(if (allowRemoteLoading) "با این فیلتر عنوانی پیدا نشد." else
                        "در آرشیو ذخیره‌شده عنوانی با این دسته پیدا نشد؛ کاتالوگ را از خانه بروزرسانی کن.",
                        color = TextSecondary, modifier = Modifier.padding(48.dp))
                }
            }
        } else {
            if (viewMode == LibraryViewMode.GRID) {
                // Minimal focus scrolling: the TV pivot would push an opened card's top under the
                // header as soon as one of its buttons takes focus.
                CompositionLocalProvider(LocalBringIntoViewSpec provides ArchiveGridFocusScroll) {
                LazyColumn(
                    state = gridState,
                    contentPadding = PaddingValues(top = 16.dp, bottom = 48.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    columnItems(items = gridRows, key = { ContentMetadataPolicy.canonicalContentUrl(it.first().contentUrl) }) { row ->
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            columnItems(row, key = { ContentMetadataPolicy.canonicalContentUrl(it.contentUrl) }) { item ->
                                // The opened card takes the full height of its portrait neighbours
                                // (poster + title), so the row keeps one clean bottom edge.
                                QuickPreviewSlot(item, preview, 180.dp, 280.dp, reserveHeight = false,
                                    revealWhole = true) { target ->
                                    CatalogCard(item = item, modifier = target, showKind = hasBothKinds, onClick = {
                                        previewState.dismiss()
                                        onOpen(item)
                                    })
                                }
                            }
                        }
                    }
                    if (hasMoreItems || isLoadingMore || (allowRemoteLoading && !noMoreItems && loadedPageLimit < MAX_PAGE_LIMIT)) {
                        item {
                            Box(Modifier.padding(horizontal = 48.dp)) {
                                LoadingMoreLabel(loading = isLoadingMore, onClick = ::requestMore)
                            }
                        }
                    }
                }
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(48.dp, 22.dp, 48.dp, 48.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    columnItems(
                        items = displayedItems,
                        key = { ContentMetadataPolicy.canonicalContentUrl(it.contentUrl) }
                    ) { item ->
                        QuickPreviewSlot(item, preview, (viewport - 96).coerceAtLeast(1).dp, 216.dp,
                            reserveHeight = false, fullWidth = true) { target ->
                            CatalogListItem(item = item, modifier = target, onClick = {
                                previewState.dismiss()
                                onOpen(item)
                            })
                        }
                    }
                    if (hasMoreItems || isLoadingMore || (allowRemoteLoading && !noMoreItems && loadedPageLimit < MAX_PAGE_LIMIT)) {
                        item {
                            LoadingMoreLabel(
                                loading = isLoadingMore,
                                onClick = ::requestMore
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingMoreLabel(loading: Boolean, onClick: () -> Unit) {
    FocusableCard(
        shape = AminShapes.Control,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)
        ) {
            Text(
                if (loading) "در حال دریافت ادامه فهرست…" else "نمایش ادامه فهرست",
                color = TextSecondary
            )
            Spacer(Modifier.width(10.dp))
            if (loading) {
                CircularProgressIndicator(
                    color = CinemaRed,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun CatalogListItem(item: CatalogItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val posterModel = authenticatedPosterModel(item.posterUrl, item.contentUrl)
    FocusableCard(
        modifier = modifier.fillMaxWidth(),
        shape = AminShapes.Card,
        focusedScale = 1.015f,
        onClick = onClick
    ) { focused ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(14.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.End,
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        item.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = if (focused) Color.White else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Right,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(
                        if (item.kind == CatalogKind.SERIES) "سریال" else "فیلم",
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item.year.takeIf(String::isNotBlank)?.let { MetaPill(it) }
                    item.rating.takeIf(String::isNotBlank)?.let { MetaPill("IMDb ${it}") }
                    item.episodeLabel.takeIf(String::isNotBlank)?.let { MetaPill(it) }
                    MetaPill(sourceLabel(item.serviceId))
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (item.hasPersianDub) LanguageBadge("دوبله فارسی", Color(0xFF138A57))
                    if (item.hasPersianSubtitle) {
                        LanguageBadge("زیرنویس فارسی", Color(0xFF2E6F9E))
                    }
                }
                Text(
                    item.summary.ifBlank { "برای مشاهده جزئیات و تماشا انتخاب کنید." },
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Right,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.width(22.dp))
            // Explicitly keep the poster last so it stays on the right in the Persian TV layout.
            Box(
                modifier = Modifier
                    .size(width = 112.dp, height = 168.dp)
                    .clip(AminShapes.Control)
                    .background(SurfaceElevated)
            ) {
                if (item.posterUrl.isNotBlank()) {
                    AsyncImage(
                        model = posterModel,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        "بدون پوستر",
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }
    }
}

@Composable
private fun MetaPill(text: String) {
    Text(
        text,
        color = TextSecondary,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier
            .clip(AminShapes.Tag)
            .background(Color.Black.copy(alpha = 0.24f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

private fun sourceLabel(serviceId: String): String = when (serviceId) {
    "filmrooz" -> "فیلم‌روز"
    "mymoviz" -> "مای‌موویز"
    "farsiland" -> "فارسی‌لند"
    else -> serviceId
}

private const val ALL_GENRES = "همه ژانرها"
private const val MAX_GENRE_FILTERS = 23
private const val PAGE_SIZE = 24
private const val LOAD_AHEAD = 5
private const val DEFAULT_PAGE_LIMIT = 4
private const val PAGE_STEP = 4
private const val MAX_PAGE_LIMIT = 200

@OptIn(ExperimentalFoundationApi::class)
private object ArchiveGridFocusScroll : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        when {
            offset < 0 && offset + size > containerSize -> 0f
            offset < 0 -> offset
            offset + size > containerSize -> offset + size - containerSize
            else -> 0f
        }
}
