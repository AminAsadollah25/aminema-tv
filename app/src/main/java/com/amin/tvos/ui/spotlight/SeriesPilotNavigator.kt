package com.amin.tvos.ui.spotlight

import android.view.ViewTreeObserver
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.amin.tvos.data.model.Episode
import com.amin.tvos.data.model.Season
import com.amin.tvos.data.model.SeriesEdition
import com.amin.tvos.data.model.SpotlightItem
import com.amin.tvos.ui.components.authenticatedPosterModel
import kotlinx.coroutines.delay

/** Uses the existing episode loader and player callbacks, with no synthetic metadata. */
@Composable
internal fun SeriesPilotNavigator(
    item: SpotlightItem,
    editions: List<SeriesEdition>,
    isLoading: Boolean,
    hasFailed: Boolean,
    focusRequest: Int,
    mode: LabSeriesMode,
    onShowDetails: () -> Unit,
    onSelectEpisode: (Episode, Season, SeriesEdition) -> Unit,
    onRetry: () -> Unit,
    onOpenProvider: (() -> Unit)?
) {
    val availableEditions = remember(editions) {
        editions.filter { edition -> edition.seasons.any { it.episodes.isNotEmpty() } }
    }
    var editionId by rememberSaveable(item.contentUrl) { mutableStateOf("") }
    var seasonId by rememberSaveable(item.contentUrl) { mutableStateOf("") }
    var focusedEpisodeId by rememberSaveable(item.contentUrl) { mutableStateOf("") }
    val edition = availableEditions.firstOrNull { it.id == editionId }
        ?: availableEditions.firstOrNull { it.isDefault } ?: availableEditions.firstOrNull()
    val seasons = remember(edition) { edition?.seasons.orEmpty().filter { it.episodes.isNotEmpty() } }
    val season = seasons.firstOrNull { it.id == seasonId } ?: seasons.firstOrNull()
    val episodes = season?.episodes.orEmpty()
    val entryId = episodes.firstOrNull()?.id.orEmpty()
    val currentEpisodeId = focusedEpisodeId.takeIf { id -> episodes.any { it.id == id } } ?: entryId
    val error = !isLoading && (hasFailed || episodes.isEmpty())
    val seriesSourceAction = onOpenProvider?.takeIf { item.serviceId == "mymoviz" }
    val failureText = if (item.serviceId == "mymoviz") "بارگذاری از مای‌موویز ممکن نشد"
                      else "فهرست قسمت‌ها بارگذاری نشد"
    val artUrl = item.backdropUrl.ifBlank { item.detailPosterUrl }.ifBlank { item.posterUrl }
    var artworkReady by remember(artUrl) { mutableStateOf(false) }
    var artworkFailed by remember(artUrl) { mutableStateOf(artUrl.isBlank()) }
    val colors = mode.colors()
    val modeFocus = remember { LabSeriesMode.entries.associateWith { FocusRequester() } }
    val episodeFocus = remember(item.contentUrl) { FocusRequester() }
    val seasonFocus = remember(item.contentUrl) { FocusRequester() }
    val editionFocus = remember(item.contentUrl) { FocusRequester() }
    val firstSelectorFocus = if (seasons.size > 1 && !error) seasonFocus else episodeFocus
    val multipleEditions = !isLoading && !error && availableEditions.size > 1
    var retryRevision by remember(item.contentUrl) { mutableIntStateOf(0) }
    var handled by remember(item.contentUrl) { mutableStateOf<Triple<Int, Int, LabSeriesMode>?>(null) }
    val request = Triple(focusRequest, retryRevision, mode)
    val view = LocalView.current
    var hasWindowFocus by remember(view) { mutableStateOf(view.hasWindowFocus()) }
    DisposableEffect(view) {
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { hasWindowFocus = it }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose {
            if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnWindowFocusChangeListener(listener)
        }
    }
    LaunchedEffect(request, hasWindowFocus, isLoading) {
        if (focusRequest == 0 || !hasWindowFocus || isLoading || handled == request ||
            mode == LabSeriesMode.CLASSIC) return@LaunchedEffect
        repeat(5) {
            withFrameNanos {}
            if (handled == request) return@LaunchedEffect
            runCatching { (if (multipleEditions) editionFocus else firstSelectorFocus).requestFocus() }
            delay(65)
        }
    }

    Column(Modifier.fillMaxSize().background(colors.background)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 38.dp, vertical = 7.dp)) {
            LabChip(
                label = "جزئیات سریال", active = false, colors = colors,
                modifier = Modifier.heightIn(min = 48.dp)
                    .focusRequester(modeFocus.getValue(mode))
                    .focusProperties {
                        if (!isLoading) down = if (multipleEditions) editionFocus else firstSelectorFocus
                    },
                onClick = onShowDetails
            )
        }
        Box(Modifier.weight(1f)) {
            if (mode == LabSeriesMode.CLASSIC) {
                Box(Modifier.fillMaxSize().padding(horizontal = 38.dp)) {
                    EpisodeNavigatorInline(
                        editions = editions, isLoading = isLoading, hasFailed = hasFailed,
                        posterUrl = artUrl, contentUrl = item.contentUrl,
                        onEpisodeSelected = { ep, selectedSeason, selectedEdition ->
                            if (ep.isAvailableOnline) onSelectEpisode(ep, selectedSeason, selectedEdition)
                        },
                        onRetry = onRetry, onOpenProvider = onOpenProvider, focusRequest = focusRequest,
                        onUnavailableEpisode = seriesSourceAction,
                        loadFailureMessage = failureText
                    )
                }
            } else {
                SeriesEpisodePanel(
                    colors = colors, title = item.title, seasons = seasons,
                    currentSeasonId = season?.id.orEmpty(), currentEpisodeId = currentEpisodeId,
                    onSeason = { next ->
                        if (next.id != season?.id) { seasonId = next.id; focusedEpisodeId = "" }
                    },
                    onEpisodeFocus = { focusedEpisodeId = it.id },
                    onPlay = { ep, selectedSeason ->
                        if (ep.isAvailableOnline && edition != null) {
                            focusedEpisodeId = ep.id
                            onSelectEpisode(ep, selectedSeason, edition)
                        }
                    },
                    activeModeFocus = modeFocus.getValue(mode),
                    aboveSeasonFocus = if (multipleEditions) editionFocus else modeFocus.getValue(mode),
                    seasonFocus = seasonFocus, episodeFocus = episodeFocus,
                    entryEpisodeId = entryId, isLoading = isLoading, showFailure = error,
                    artwork = { _, _, modifier ->
                        Box(modifier.background(colors.surface), contentAlignment = Alignment.Center) {
                            if (!artworkReady) {
                                Icon(Icons.Filled.Movie, null, Modifier.size(48.dp), tint = colors.quiet)
                            }
                            if (artUrl.isNotBlank()) AsyncImage(
                                model = authenticatedPosterModel(artUrl, item.contentUrl, 960, 540),
                                contentDescription = if (artworkReady) "تصویر سریال" else null,
                                contentScale = if (item.backdropUrl.isBlank()) ContentScale.Fit else ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                onSuccess = { artworkReady = true; artworkFailed = false },
                                onError = { artworkReady = false; artworkFailed = true }
                            )
                        }
                    },
                    showThumbnails = false,
                    previewInfo = {
                        EpisodePanelInfo(artworkCaption = when {
                            artworkReady -> "تصویر سریال"
                            artworkFailed -> "تصویر سریال در دسترس نیست"
                            else -> ""
                        })
                    },
                    extraActions = {
                        if (multipleEditions) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                itemsIndexed(availableEditions, key = { index, value -> "$index:${value.id}" }) { _, candidate ->
                                    val active = candidate == edition
                                    val label = listOf(candidate.label, candidate.language, candidate.resolution)
                                        .filter { it.isNotBlank() }.distinct().joinToString(" • ").ifBlank { "نسخهٔ پخش" }
                                    LabChip(
                                        label, active, colors,
                                        modifier = (if (active) Modifier.focusRequester(editionFocus) else Modifier)
                                            .focusProperties {
                                                up = modeFocus.getValue(mode)
                                                down = firstSelectorFocus
                                            }
                                            .widthIn(max = 224.dp)
                                            .onFocusChanged { if (it.isFocused) handled = request },
                                        onClick = {
                                            if (!active) {
                                                editionId = candidate.id
                                                seasonId = ""
                                                focusedEpisodeId = ""
                                            }
                                        }
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    },
                    onEntryFocused = { handled = request },
                    onRetry = { retryRevision++; onRetry() },
                    onOpenProvider = onOpenProvider,
                    loadFailureMessage = failureText,
                    onUnavailableEpisode = seriesSourceAction?.let { open ->
                        { episode -> focusedEpisodeId = episode.id; open() }
                    }
                )
            }
        }
    }
}
