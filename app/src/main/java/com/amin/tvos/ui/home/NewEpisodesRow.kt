package com.amin.tvos.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.amin.tvos.data.NewEpisode
import com.amin.tvos.ui.components.FocusableCard
import com.amin.tvos.ui.components.SectionRow
import com.amin.tvos.ui.spotlight.persianDigits
import com.amin.tvos.ui.theme.AminShapes
import com.amin.tvos.ui.theme.CinemaRed
import com.amin.tvos.ui.theme.SurfaceElevated
import com.amin.tvos.ui.theme.TextSecondary
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** «امروز», «دیروز», «۳ روز پیش» by calendar day on this device. */
internal fun publishedDay(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    return when (val days = ChronoUnit.DAYS.between(day(at), day(now))) {
        in Long.MIN_VALUE..0L -> "امروز"
        1L -> "دیروز"
        else -> "$days روز پیش".persianDigits()
    }
}

internal fun newEpisodeLabel(episode: NewEpisode): String = listOfNotNull(
    "فصل ${episode.season}".takeIf { episode.season > 1 },
    episode.label
).joinToString(" · ").persianDigits()

/** One card per series; a click plays that newest episode, a long press opens the series. */
@Composable
internal fun NewEpisodesRow(
    episodes: List<NewEpisode>,
    onPlay: (NewEpisode) -> Unit,
    onOpenSeries: (NewEpisode) -> Unit,
    onFocused: (NewEpisode) -> Unit
) {
    val now = remember(episodes) { System.currentTimeMillis() }
    Column {
        SectionRow(title = "قسمت‌های تازه", items = episodes, key = { it.seriesUrl }) { episode ->
            NewEpisodeCard(episode, now, { onPlay(episode) }, { onOpenSeries(episode) }, { onFocused(episode) })
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun NewEpisodeCard(
    episode: NewEpisode, now: Long, onClick: () -> Unit, onLongClick: () -> Unit, onFocused: () -> Unit
) {
    val context = LocalContext.current
    val picture = episode.imageUrl.ifBlank { episode.posterUrl }
    val model = remember(picture) {
        ImageRequest.Builder(context).data(picture).size(560, 315).crossfade(180).build()
    }
    // The clickable recognises a long press for touch and mouse only. With the remote, a held OK
    // repeats; which action it was is decided on release, so nothing starts twice.
    val held = remember { booleanArrayOf(false) }
    FocusableCard(
        modifier = Modifier.width(270.dp).onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown) held[0] = event.nativeKeyEvent.repeatCount > 0
            false
        },
        focusedScale = 1.06f,
        onClick = {
            val long = held[0]
            held[0] = false
            if (long) onLongClick() else onClick()
        },
        onLongClick = onLongClick,
        onInteractionFocusChanged = { if (it) onFocused() }
    ) { _ ->
        Column(Modifier.padding(bottom = 10.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(SurfaceElevated)) {
                AsyncImage(model, episode.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (episode.isFinal) Text(
                    "قسمت آخر", color = Color.White, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp).clip(AminShapes.Small)
                        .background(CinemaRed).padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 9.dp), Arrangement.spacedBy(2.dp)) {
                Text(episode.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(newEpisodeLabel(episode) + "  •  " + publishedDay(episode.publishedAt, now),
                    style = MaterialTheme.typography.bodyMedium, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
