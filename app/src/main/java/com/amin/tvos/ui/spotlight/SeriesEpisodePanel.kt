package com.amin.tvos.ui.spotlight

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amin.tvos.data.model.Episode
import com.amin.tvos.data.model.Season

internal enum class LabSeriesMode(val label: String) {
    DARK("تیره"), LIGHT("روشن"), CLASSIC("کلاسیک")
}

internal data class LabSeriesColors(
    val background: Color, val surface: Color, val raised: Color,
    val text: Color, val quiet: Color, val edge: Color,
    val accent: Color, val focus: Color, val track: Color
)

internal fun LabSeriesMode.colors() = if (this == LabSeriesMode.LIGHT) {
    LabSeriesColors(
        Color(0xFFF4F2EE), Color(0xFFFFFCF8), Color(0xFFEDE8E1),
        Color(0xFF18191D), Color(0xFF56535A), Color(0xFFCAC2B8),
        Color(0xFFB4122C), Color(0xFF18191D), Color(0xFFD8D0CB)
    )
} else {
    LabSeriesColors(
        Color(0xFF0B0B0F), Color(0xFF16161D), Color(0xFF202029),
        Color(0xFFF5F5F7), Color(0xFFADACB5), Color(0xFF393945),
        Color(0xFFE50914), Color(0xFFF5F5F7), Color(0xFF464650)
    )
}

internal fun String.persianDigits(): String = map { ch ->
    when (ch) {
        in '0'..'9' -> '۰' + (ch - '0')
        in '٠'..'٩' -> '۰' + (ch - '٠')
        else -> ch
    }
}.joinToString("")

internal fun Int.persianDigits(): String = toString().persianDigits()

internal fun labSeasonLabel(season: Season): String =
    season.name.ifBlank { "فصل" }.persianDigits()

@Composable
internal fun LabModeBar(
    mode: LabSeriesMode,
    onChange: (LabSeriesMode) -> Unit,
    modeFocus: Map<LabSeriesMode, FocusRequester>,
    firstContentFocus: FocusRequester?,
    caption: String = "آزمایشگاه طراحی",
    modifier: Modifier = Modifier
) {
    val colors = mode.colors()
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 38.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LabType("AMINEMA", colors.text, 18, FontWeight.Bold)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.width(1.dp).height(18.dp).background(colors.edge))
        Spacer(Modifier.width(10.dp))
        LabType(caption, colors.quiet, 14)
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LabSeriesMode.entries.forEach { option ->
                LabChip(
                    label = option.label,
                    active = option == mode,
                    colors = colors,
                    modifier = Modifier.focusRequester(modeFocus.getValue(option)).focusProperties {
                        if (firstContentFocus != null) down = firstContentFocus
                    },
                    onClick = { onChange(option) }
                )
            }
        }
    }
}

@Composable
internal fun SeriesEpisodePanel(
    colors: LabSeriesColors,
    title: String,
    seasons: List<Season>,
    currentSeasonId: String,
    currentEpisodeId: String,
    onSeason: (Season) -> Unit,
    onEpisodeFocus: (Episode) -> Unit,
    onPlay: (Episode, Season) -> Unit,
    activeModeFocus: FocusRequester,
    aboveSeasonFocus: FocusRequester = activeModeFocus,
    seasonFocus: FocusRequester,
    episodeFocus: FocusRequester,
    entryEpisodeId: String,
    isLoading: Boolean = false,
    showFailure: Boolean,
    artwork: @Composable (Episode?, Boolean, Modifier) -> Unit,
    showThumbnails: Boolean = true,
    previewInfo: (Episode) -> EpisodePanelInfo = { EpisodePanelInfo() },
    extraActions: @Composable () -> Unit = {},
    onEntryFocused: () -> Unit,
    onRetry: () -> Unit,
    onOpenProvider: (() -> Unit)?,
    onUnavailableEpisode: ((Episode) -> Unit)? = null,
    loadFailureMessage: String = "فهرست قسمت‌ها بارگذاری نشد"
) {
    val season = seasons.firstOrNull { it.id == currentSeasonId } ?: seasons.firstOrNull()
    val viewedEpisode = season?.episodes?.let { episodes ->
        episodes.firstOrNull { it.id == currentEpisodeId } ?: episodes.firstOrNull()
    }
    val listReference = if (seasons.size > 1) seasonFocus else episodeFocus
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 380.dp
        val side = if (maxWidth < 750.dp) 24.dp else 38.dp
        Row(
            Modifier.fillMaxSize().padding(start = side, end = side, top = 14.dp, bottom = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 18.dp else 26.dp)
        ) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                LabType(title, colors.quiet, if (compact) 16 else 18, FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                LabType("فصل و قسمت", colors.text, if (compact) 28 else 36, FontWeight.Bold)
                Spacer(Modifier.height(if (compact) 7.dp else 13.dp))
                extraActions()
                if (!isLoading && !showFailure && seasons.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        itemsIndexed(seasons, key = { _, value -> value.id }) { _, candidate ->
                            val active = candidate.id == season?.id
                            LabChip(
                                label = labSeasonLabel(candidate),
                                active = active,
                                colors = colors,
                                modifier = (if (active) Modifier.focusRequester(seasonFocus) else Modifier)
                                    .focusProperties {
                                        up = aboveSeasonFocus
                                        down = episodeFocus
                                    }
                                    .onFocusChanged { if (it.isFocused) onEntryFocused() }
                                    .widthIn(min = 88.dp),
                                onClick = { onSeason(candidate) }
                            )
                        }
                    }
                    Spacer(Modifier.height(if (compact) 8.dp else 13.dp))
                }
                if (isLoading) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), color = colors.accent)
                            LabType("در حال بارگذاری قسمت‌ها…", colors.quiet, 18)
                        }
                    }
                } else if (showFailure || season == null || season.episodes.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                        Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
                            LabType(loadFailureMessage, colors.text, 21, FontWeight.SemiBold)
                            LabChip(if (onOpenProvider != null) "باز کردن صفحهٔ سریال در منبع" else "تلاش دوباره", false, colors,
                                modifier = Modifier.focusRequester(episodeFocus).focusProperties {
                                    up = activeModeFocus
                                }.onFocusChanged { if (it.isFocused) onEntryFocused() },
                                onClick = onOpenProvider ?: onRetry)
                            if (onOpenProvider != null) LabChip("تلاش دوباره", false, colors, onClick = onRetry)
                        }
                    }
                } else {
                    key(season.id) {
                        val entryIndex = season.episodes.indexOfFirst { it.id == entryEpisodeId }
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)
                        ) {
                            itemsIndexed(season.episodes, key = { index, ep -> "$index:${ep.id}" }) { index, episode ->
                                LabEpisodeRow(
                                    episode, colors, previewInfo(episode), compact, artwork, showThumbnails,
                                    modifier = (if (index == entryIndex)
                                        Modifier.focusRequester(episodeFocus) else Modifier)
                                        .focusProperties {
                                            if (index == 0) up = if (seasons.size > 1) listReference else aboveSeasonFocus
                                        },
                                    sourceFallback = onUnavailableEpisode != null,
                                    onFocused = {
                                        onEntryFocused()
                                        onEpisodeFocus(episode)
                                    },
                                    onClick = {
                                        if (episode.isAvailableOnline) onPlay(episode, season)
                                        else onUnavailableEpisode?.invoke(episode)
                                    }
                                )
                            }
                        }
                    }
                }
            }
            LabEpisodePreview(
                episode = viewedEpisode,
                season = season,
                title = title,
                info = viewedEpisode?.let(previewInfo) ?: EpisodePanelInfo(),
                artwork = artwork,
                colors = colors,
                compact = compact,
                modifier = Modifier.weight(1.05f).fillMaxHeight(),
                onPlay = if (!isLoading && !showFailure && viewedEpisode?.isAvailableOnline == true)
                    { { onPlay(viewedEpisode, season) } } else null
            )
        }
    }
}

internal data class EpisodePanelInfo(
    val length: String = "",
    val description: String = "",
    val resumeLabel: String = "",
    val progress: Float? = null,
    val artworkCaption: String = ""
)

@Composable
private fun LabEpisodeRow(
    episode: Episode,
    colors: LabSeriesColors,
    info: EpisodePanelInfo,
    compact: Boolean,
    artwork: @Composable (Episode?, Boolean, Modifier) -> Unit,
    showThumbnail: Boolean,
    modifier: Modifier,
    sourceFallback: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(13.dp)
    val status = when {
        !episode.isAvailableOnline -> if (sourceFallback) "باز کردن در سایت منبع" else "پخش آنلاین در دسترس نیست"
        info.resumeLabel.isNotBlank() -> info.resumeLabel
        episode.isWatched -> "دیده‌شده"
        else -> ""
    }
    Row(
        modifier = modifier.fillMaxWidth()
            .height(if (compact) 61.dp else 76.dp)
            .onFocusChanged {
                if (it.isFocused && !focused) onFocused()
                focused = it.isFocused
            }
            .clip(shape).background(if (focused) colors.raised else colors.surface)
            .border(if (focused) 2.dp else 1.dp, if (focused) colors.focus else colors.edge, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (showThumbnail) {
            artwork(episode, true, Modifier.fillMaxHeight().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            LabType(episode.title.persianDigits(), colors.text, if (compact) 17 else 20, FontWeight.SemiBold)
            if (status.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (episode.isWatched) Icon(Icons.Filled.Check, null, Modifier.size(15.dp), tint = colors.quiet)
                LabType(status, colors.quiet, 14)
            }
            if (info.progress != null) {
                val trackShape = RoundedCornerShape(8.dp)
                Box(
                    Modifier.padding(top = 2.dp).fillMaxWidth().height(4.dp)
                        .clip(trackShape).background(colors.track)
                ) {
                    Box(Modifier.fillMaxWidth(info.progress.coerceIn(0f, 1f)).fillMaxHeight().background(colors.accent))
                }
            }
        }
        if (focused && episode.isAvailableOnline) Icon(Icons.Filled.PlayArrow, null, Modifier.size(24.dp), tint = colors.text)
    }
}

@Composable
private fun LabEpisodePreview(
    episode: Episode?,
    season: Season?,
    title: String,
    info: EpisodePanelInfo,
    artwork: @Composable (Episode?, Boolean, Modifier) -> Unit,
    colors: LabSeriesColors,
    compact: Boolean,
    modifier: Modifier,
    onPlay: (() -> Unit)?
) {
    val outline = RoundedCornerShape(18.dp)
    Column(modifier.padding(top = if (compact) 5.dp else 10.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth().clip(outline)) {
            artwork(episode, false, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(if (compact) 9.dp else 14.dp))
        if (episode != null && season != null) {
            LabType(listOf(labSeasonLabel(season), episode.title.persianDigits(), info.length)
                .filter { it.isNotBlank() }.joinToString("  •  "),
                colors.text, if (compact) 18 else 22, FontWeight.SemiBold)
            val secondary = info.description.ifBlank { info.artworkCaption }
            if (secondary.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                LabType(secondary, colors.quiet, if (compact) 15 else 17, maxLines = 2)
            }
            if (onPlay != null) {
                Spacer(Modifier.height(if (compact) 6.dp else 10.dp))
                LabChip("پخش قسمت", false, colors, onClick = onPlay)
            }
        } else {
            LabType(title, colors.text, if (compact) 18 else 22, FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun LabChip(
    label: String,
    active: Boolean,
    colors: LabSeriesColors,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(30.dp)
    Box(
        modifier.heightIn(min = 48.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(if (active) colors.accent else if (focused) colors.raised else colors.surface)
            .border(if (focused) 2.dp else 1.dp, if (focused && active) Color.White
                else if (focused) colors.focus else if (active) colors.accent else colors.edge, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { selected = active }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        LabType(label, if (active) Color.White else colors.text, 16, FontWeight.SemiBold)
    }
}

@Composable
private fun LabType(
    text: String,
    color: Color,
    size: Int,
    weight: FontWeight = FontWeight.Normal,
    maxLines: Int = 1
) {
    Text(
        text, color = color,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontSize = size.sp, fontWeight = weight, lineHeight = (size + if (size >= 24) 10 else 7).sp
        ),
        maxLines = maxLines, overflow = TextOverflow.Ellipsis
    )
}
