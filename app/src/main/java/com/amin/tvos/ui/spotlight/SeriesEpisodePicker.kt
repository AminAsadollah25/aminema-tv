package com.amin.tvos.ui.spotlight

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.amin.tvos.data.model.Episode
import com.amin.tvos.data.model.Season
import com.amin.tvos.data.model.SeriesEdition
import kotlinx.coroutines.delay
import com.amin.tvos.ui.theme.AminShapes

private val PickerInk = Color(0xFF111319)
private val PickerAccent = Color(0xFFE50914)

/** The episode a series page offers first: the one after the last watched, else the first. */
internal fun nextEpisodeToWatch(seasons: List<Season>): Pair<Season, Episode>? {
    val flat = seasons.flatMap { season -> season.episodes.map { season to it } }
    val lastWatched = flat.indexOfLast { it.second.isWatched }
    return flat.getOrNull(lastWatched + 1) ?: flat.getOrNull(lastWatched) ?: flat.firstOrNull()
}

internal fun episodeByAction(seasons: List<Season>, action: String): Pair<Season, Episode>? {
    val wanted = action.trimEnd('/').ifBlank { return null }
    return seasons.firstNotNullOfOrNull { season ->
        season.episodes.firstOrNull { it.actionPayload.trimEnd('/') == wanted }?.let { season to it }
    }
}

/**
 * Series actions for the Hero: one play button for the chosen episode and one compact
 * «فصل · قسمت» pill that opens an upward dropdown (seasons beside episodes). Everything
 * stays in the first screen, so choosing an episode never needs a scroll.
 */
@Composable
internal fun SeriesHeroActions(
    contentKey: String,
    editions: List<SeriesEdition>,
    isLoading: Boolean,
    hasFailed: Boolean,
    modifier: Modifier,
    openOnLoad: Boolean,
    onPlay: (Episode, Season, SeriesEdition) -> Unit,
    onUnavailable: (() -> Unit)?,
    onRetry: () -> Unit,
    failureLabel: String,
    /** The unfinished episode (its action or page); it is offered first and continues where it stopped. */
    resumeAction: String = "",
    onResume: () -> Unit = {}
) {
    val available = remember(editions) {
        editions.filter { edition -> edition.seasons.any { it.episodes.isNotEmpty() } }
    }
    var editionId by rememberSaveable(contentKey) { mutableStateOf("") }
    var seasonId by rememberSaveable(contentKey) { mutableStateOf("") }
    var episodeId by rememberSaveable(contentKey) { mutableStateOf("") }
    val edition = available.firstOrNull { it.id == editionId }
        ?: available.firstOrNull { it.isDefault } ?: available.firstOrNull()
    val seasons = remember(edition) { edition?.seasons.orEmpty().filter { it.episodes.isNotEmpty() } }
    val unfinished = remember(seasons, resumeAction) { episodeByAction(seasons, resumeAction) }
    val fallback = remember(seasons, unfinished) { unfinished ?: nextEpisodeToWatch(seasons) }
    val season = seasons.firstOrNull { it.id == seasonId } ?: fallback?.first
    val episode = season?.episodes?.firstOrNull { it.id == episodeId }
        ?: fallback?.second?.takeIf { fallback.first == season } ?: season?.episodes?.firstOrNull()
    var open by remember(contentKey) { mutableStateOf(false) }
    var wasOpen by remember(contentKey) { mutableStateOf(false) }
    val pillFocus = remember { FocusRequester() }
    // Closing the dropdown (Back, or outside) hands focus back to its pill, never to nothing.
    LaunchedEffect(open) {
        if (open) wasOpen = true
        else if (wasOpen) {
            withFrameNanos {}
            runCatching { pillFocus.requestFocus() }
        }
    }
    var autoOpened by rememberSaveable(contentKey) { mutableStateOf(false) }
    LaunchedEffect(openOnLoad, isLoading, edition) {
        if (openOnLoad && !autoOpened && !isLoading && edition != null) {
            autoOpened = true
            delay(250)
            open = true
        }
    }

    fun play(target: Episode, inSeason: Season) {
        val chosen = edition ?: return
        seasonId = inSeason.id
        episodeId = target.id
        if (unfinished?.second == target && unfinished.first == inSeason) onResume()
        else if (target.isAvailableOnline) onPlay(target, inSeason, chosen) else onUnavailable?.invoke()
    }

    // One button through every phase. Separate buttons for "loading" and "play" took the focus
    // away when the list arrived, and it landed on Back: OK then left the page.
    val ready = !isLoading && edition != null && season != null && episode != null
    SpotlightButton(
        text = when {
            isLoading -> "آماده‌سازی قسمت‌ها…"
            season == null || episode == null -> if (onUnavailable != null) "باز کردن در منبع" else failureLabel
            else -> (if (unfinished?.second == episode) "ادامهٔ " else "پخش ") + episode.title.persianDigits()
        },
        icon = {
            when {
                isLoading -> CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                ready -> Icon(Icons.Filled.PlayArrow, null, Modifier.size(24.dp))
                else -> Icon(Icons.Filled.Refresh, null, Modifier.size(24.dp))
            }
        },
        primary = true,
        modifier = modifier.widthIn(max = 250.dp),
        onClick = {
            when {
                isLoading -> Unit
                season == null || episode == null -> (onUnavailable ?: onRetry)()
                else -> play(episode, season)
            }
        }
    )
    if (ready && edition != null && season != null && episode != null) {
        Box {
            SpotlightButton(
                text = if (seasons.size > 1) labSeasonLabel(season) + "  ·  " + episode.title.persianDigits()
                else episode.title.persianDigits(),
                icon = { Icon(Icons.AutoMirrored.Filled.List, null, Modifier.size(22.dp)) },
                trailing = { Icon(Icons.Filled.KeyboardArrowUp, null, Modifier.size(22.dp)) },
                modifier = Modifier.focusRequester(pillFocus),
                onClick = { open = true }
            )
            if (open) EpisodeDropdown(
                editions = available,
                edition = edition,
                seasons = seasons,
                current = season to episode,
                onEdition = { editionId = it.id; seasonId = ""; episodeId = "" },
                onPick = { picked, inSeason -> open = false; play(picked, inSeason) },
                onDismiss = { open = false }
            )
        }
    }
}

/** Opens above its anchor, aligned to the anchor's reading start. */
private class AboveAnchor(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val x = if (layoutDirection == LayoutDirection.Rtl) anchorBounds.right - popupContentSize.width
        else anchorBounds.left
        val y = anchorBounds.top - popupContentSize.height - gap
        return IntOffset(
            x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            y.coerceAtLeast(0)
        )
    }
}

@Composable
private fun EpisodeDropdown(
    editions: List<SeriesEdition>,
    edition: SeriesEdition,
    seasons: List<Season>,
    current: Pair<Season, Episode>,
    onEdition: (SeriesEdition) -> Unit,
    onPick: (Episode, Season) -> Unit,
    onDismiss: () -> Unit
) {
    val gap = with(LocalDensity.current) { 12.dp.roundToPx() }
    // Focusing a season shows its episodes right away; nothing plays until an episode is chosen.
    var shownSeasonId by remember(edition) { mutableStateOf(current.first.id) }
    val shownSeason = seasons.firstOrNull { it.id == shownSeasonId } ?: current.first
    val currentEpisodeFocus = remember { FocusRequester() }
    val firstEpisodeFocus = remember { FocusRequester() }
    var focusPass by remember { mutableIntStateOf(0) }
    val appear = remember { MutableTransitionState(false).apply { targetState = true } }
    Popup(
        popupPositionProvider = remember(gap) { AboveAnchor(gap) },
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        androidx.compose.animation.AnimatedVisibility(
            visibleState = appear,
            enter = fadeIn(tween(160)) + slideInVertically(tween(200)) { it / 12 }
        ) {
            Column(
                Modifier
                    .width(if (seasons.size > 1) 430.dp else 300.dp)
                    .clip(AminShapes.Card)
                    .background(PickerInk)
                    .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)), AminShapes.Card)
                    .padding(10.dp)
            ) {
                if (editions.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(editions, key = { index, value -> "$index:${value.id}" }) { _, candidate ->
                            val label = listOf(candidate.label, candidate.language, candidate.resolution)
                                .filter { it.isNotBlank() }.distinct().joinToString(" • ").ifBlank { "نسخهٔ پخش" }
                            PickerItem(
                                label = label,
                                selected = candidate.id == edition.id,
                                modifier = Modifier.widthIn(max = 200.dp),
                                onClick = { if (candidate.id != edition.id) onEdition(candidate) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.1f)))
                    Spacer(Modifier.height(8.dp))
                }
                Row(Modifier.heightIn(max = 296.dp)) {
                    if (seasons.size > 1) {
                        LazyColumn(
                            Modifier.width(118.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            itemsIndexed(seasons, key = { index, value -> "$index:${value.id}" }) { _, candidate ->
                                PickerItem(
                                    label = labSeasonLabel(candidate),
                                    selected = candidate.id == shownSeason.id,
                                    onFocus = { shownSeasonId = candidate.id },
                                    onClick = { shownSeasonId = candidate.id; focusPass++ }
                                )
                            }
                        }
                        Box(
                            Modifier.padding(horizontal = 8.dp).width(1.dp).fillMaxHeight()
                                .background(Color.White.copy(alpha = 0.1f))
                        )
                    }
                    val listState = rememberLazyListState(
                        initialFirstVisibleItemIndex = shownSeason.episodes.indexOf(current.second).coerceAtLeast(0)
                    )
                    LazyColumn(
                        Modifier.weight(1f),
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(shownSeason.episodes, key = { index, value -> "${shownSeason.id}:$index:${value.id}" }) { index, candidate ->
                            val isCurrent = shownSeason.id == current.first.id && candidate.id == current.second.id
                            PickerItem(
                                label = candidate.title.persianDigits(),
                                selected = isCurrent,
                                watched = candidate.isWatched,
                                note = if (candidate.isAvailableOnline) candidate.sourceName else "فقط در منبع",
                                modifier = when {
                                    isCurrent -> Modifier.focusRequester(currentEpisodeFocus)
                                    index == 0 -> Modifier.focusRequester(firstEpisodeFocus)
                                    else -> Modifier
                                },
                                onClick = { onPick(candidate, shownSeason) }
                            )
                        }
                    }
                }
            }
        }
        // Open on the episode being offered; after a season click, its first episode.
        LaunchedEffect(focusPass) {
            repeat(4) {
                withFrameNanos {}
                val target = if (focusPass == 0) currentEpisodeFocus else firstEpisodeFocus
                if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
                delay(40)
            }
        }
    }
}

@Composable
private fun PickerItem(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    watched: Boolean = false,
    note: String = "",
    onFocus: () -> Unit = {},
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = AminShapes.Control
    val content = if (focused) Color(0xFF0B0B0F) else Color.White
    Row(
        modifier
            .fillMaxWidth()
            .height(42.dp)
            .onFocusChanged {
                if (it.isFocused && !focused) onFocus()
                focused = it.isFocused
            }
            .clip(shape)
            .background(
                when {
                    focused -> Color.White
                    selected -> Color.White.copy(alpha = 0.12f)
                    else -> Color.Transparent
                }
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            Modifier.size(6.dp).clip(RoundedCornerShape(50))
                .background(if (selected) PickerAccent else Color.Transparent)
        )
        Text(
            label,
            color = content,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (note.isNotBlank()) Text(
            note, color = content.copy(alpha = 0.6f), style = MaterialTheme.typography.labelMedium, maxLines = 1
        )
        if (watched) Icon(Icons.Filled.Check, contentDescription = "دیده‌شده", tint = content.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
    }
}
