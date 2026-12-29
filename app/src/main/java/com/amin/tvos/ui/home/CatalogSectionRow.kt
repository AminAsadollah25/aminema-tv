package com.amin.tvos.ui.home

import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.amin.tvos.data.model.CatalogFilter
import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogSection
import com.amin.tvos.ui.components.CatalogCard
import com.amin.tvos.ui.components.FocusableCard
import com.amin.tvos.ui.components.RailNavigationControls
import com.amin.tvos.ui.theme.CinemaRed
import com.amin.tvos.ui.theme.TextSecondary
import java.util.concurrent.TimeUnit
import com.amin.tvos.ui.theme.AminShapes

/**
 * One "latest" row: title, `همه | فیلم | سریال` selector, and a TV-friendly
 * empty/error state. The row never shows the provider's brand name — only «ایرانی» or
 * «خارجی», as configured on Home.
 */
@Composable
internal fun CatalogSectionRow(
    title: String,
    section: CatalogSection?,
    filter: CatalogFilter,
    onFilterChange: (CatalogFilter) -> Unit,
    onRefresh: () -> Unit,
    onOpen: (CatalogItem) -> Unit,
    onOpenAll: (() -> Unit)? = null,
    openAllModifier: Modifier = Modifier,
    onPreview: (CatalogItem) -> Unit = {},
    itemsOverride: List<CatalogItem>? = null,
    showFilters: Boolean = true,
    isRefreshing: Boolean = false,
    quickPreview: HomePreviewBinding? = null
) {
    val items = itemsOverride ?: section?.items(filter).orEmpty()
    val showKind = remember(items) { items.distinctBy { it.kind }.size > 1 }
    val listState = rememberLazyListState()
    Column(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 48.dp, end = 48.dp, top = 4.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (showFilters) {
                Spacer(Modifier.width(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CatalogFilter.entries.forEach { entry ->
                        FocusableCard(
                            shape = AminShapes.Control,
                            onClick = { onFilterChange(entry) }
                        ) {
                            Text(
                                entry.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (entry == filter) CinemaRed else TextSecondary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (onOpenAll != null) {
                FocusableCard(
                    modifier = openAllModifier,
                    shape = AminShapes.Control,
                    onClick = onOpenAll
                ) {
                    Text(
                        "نمایش بیشتر",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
            }
            // One quiet icon beside the arrows, same size and glass as they are. While the row
            // syncs the same icon turns in red, so nothing jumps or appears beside it.
            RowRefreshButton(isRefreshing, onRefresh)
            Spacer(Modifier.width(8.dp))
            RailNavigationControls(listState, items.size)
        }

        if (section?.error?.isNotBlank() == true) {
            Text(
                "این بخش بروزرسانی نشد: ${section.error}",
                style = MaterialTheme.typography.bodyMedium,
                color = CinemaRed,
                modifier = Modifier.padding(horizontal = 48.dp, vertical = 4.dp)
            )
        }

        if (items.isEmpty()) {
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 48.dp, vertical = 24.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    if (isRefreshing && (section == null || section.syncedAt == 0L)) {
                        "اولین بروزرسانی در پس‌زمینه انجام می‌شود…"
                    } else if (section == null || section.syncedAt == 0L) {
                        "هنوز بروزرسانی نشده است. دکمه بروزرسانی را بزنید."
                    } else {
                        "موردی در این بخش پیدا نشد."
                    },
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        } else {
            LazyRow(
                state = listState,
                contentPadding = PaddingValues(horizontal = 48.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(items, key = { it.contentUrl }) { item ->
                    QuickPreviewSlot(item, quickPreview, CARD_WIDTH, CARD_HEIGHT, reserveHeight = false, compact = true) { target ->
                        CatalogCard(
                            item = item,
                            modifier = target.width(CARD_WIDTH),
                            posterHeight = POSTER_HEIGHT,
                            compact = true,
                            showKind = showKind,
                            onClick = {
                                quickPreview?.state?.dismiss()
                                onOpen(item)
                            },
                            onFocused = { focused ->
                                if (focused) onPreview(item)
                            }
                        )
                    }
                }
            }
        }
    }
}

/** Two whole rows fit on one screen. */
private val CARD_WIDTH = 98.dp
private val POSTER_HEIGHT = 144.dp
private val CARD_HEIGHT = 190.dp

@Composable
private fun RowRefreshButton(refreshing: Boolean, onRefresh: () -> Unit) {
    val turn = rememberInfiniteTransition(label = "row-refresh")
    val angle = turn.animateFloat(
        initialValue = 0f,
        targetValue = if (refreshing) 360f else 0f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "row-refresh-angle"
    )
    FocusableCard(
        modifier = Modifier.size(width = 48.dp, height = 42.dp),
        shape = AminShapes.Control,
        onClick = { if (!refreshing) onRefresh() }
    ) { focused ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                Icons.Filled.Refresh,
                contentDescription = if (refreshing) "در حال بروزرسانی این ردیف" else "بروزرسانی این ردیف",
                tint = when {
                    refreshing -> CinemaRed
                    focused -> LocalContentColor.current
                    else -> TextSecondary
                },
                modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = angle.value }
            )
        }
    }
}

internal fun lastSyncLabel(syncedAt: Long): String {
    val minutes = TimeUnit.MILLISECONDS.toMinutes(
        (System.currentTimeMillis() - syncedAt).coerceAtLeast(0L)
    )
    return when {
        minutes < 1 -> "بروزرسانی هم‌اکنون"
        minutes < 60 -> "بروزرسانی $minutes دقیقه پیش"
        minutes < 24 * 60 -> "بروزرسانی ${minutes / 60} ساعت پیش"
        else -> "بروزرسانی ${minutes / (24 * 60)} روز پیش"
    }
}
