package com.amin.tvos.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.amin.tvos.data.ShelfEntry
import com.amin.tvos.data.model.MovieItem
import com.amin.tvos.data.model.StreamingService
import com.amin.tvos.ui.components.FocusableCard
import com.amin.tvos.ui.components.PageHeader
import com.amin.tvos.ui.components.PosterCard
import com.amin.tvos.ui.components.SectionRow
import com.amin.tvos.ui.components.ServiceCard
import com.amin.tvos.ui.theme.AminShapes
import com.amin.tvos.ui.theme.CinemaRed
import com.amin.tvos.ui.theme.Ink
import com.amin.tvos.ui.theme.TextSecondary

/** A link on the «بیشتر» page: a full list, or one of a site's own archive pages. */
internal class MoreLink(val id: String, val label: String, val icon: ImageVector, val onOpen: () -> Unit)

/** Everything that is useful but not daily: history, favourites, extra lists, the sites themselves. */
@Composable
internal fun HomeMorePage(
    history: List<ShelfEntry>,
    favorites: List<MovieItem>,
    links: List<MoreLink>,
    doorways: List<StreamingService>,
    poster: (ShelfEntry) -> String,
    onBack: () -> Unit,
    onOpenEntry: (ShelfEntry) -> Unit,
    onReturnToShelf: (ShelfEntry) -> Unit,
    onOpenFavorite: (MovieItem) -> Unit,
    onToggleFavorite: (MovieItem) -> Unit,
    onOpenService: (StreamingService) -> Unit
) {
    BackHandler(onBack = onBack)
    val backFocus = remember { FocusRequester() }
    val historyFocus = remember { ShelfFocus() }
    LaunchedEffect(Unit) { runCatching { backFocus.requestFocus() } }
    Column(Modifier.fillMaxSize().background(Ink)) {
        PageHeader(title = "بیشتر", subtitle = "تاریخچه، موردعلاقه‌ها و آرشیوها", onBack = onBack,
            modifier = Modifier.padding(start = 48.dp, end = 48.dp, top = 24.dp, bottom = 8.dp),
            backModifier = Modifier.focusRequester(backFocus))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item(key = "history") {
                Column {
                    Text("تاریخچه", style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(horizontal = 48.dp, vertical = 8.dp))
                    if (history.isEmpty()) Text(
                        "هنوز خالی است. فیلمی که تمام شود، یا سریالی که تا آخرین قسمتش را ببینی، از «دم دستت» به اینجا می‌آید.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Rtl),
                        modifier = Modifier.padding(horizontal = 48.dp, vertical = 12.dp)
                    ) else LazyRow(
                        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()
                    ) {
                        items(history, key = { it.key }) { entry ->
                            ShelfCard(entry, poster(entry), { onOpenEntry(entry) },
                                if (entry.putAway) ({
                                    if (!historyFocus.leave(history, entry)) runCatching { backFocus.requestFocus() }
                                    onReturnToShelf(entry)
                                }) else null, Modifier.focusRequester(historyFocus.of(entry)).animateItem())
                        }
                    }
                    if (history.any { it.putAway }) Text(
                        "عنوانی را که خودت کنار گذاشتی، با نگه‌داشتن OK به «دم دستت» برگردان.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Rtl),
                        modifier = Modifier.padding(horizontal = 48.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
            if (favorites.isNotEmpty()) item(key = "favorites") {
                SectionRow(title = "موردعلاقه‌ها", items = favorites, key = { it.id }) { item ->
                    PosterCard(item = item, onClick = { onOpenFavorite(item) }, onLongClick = { onToggleFavorite(item) })
                }
            }
            if (links.isNotEmpty()) item(key = "links") {
                SectionRow(title = "فهرست‌ها و آرشیوها", items = links, key = { it.id }, showNavigation = links.size > 4) { link ->
                    FocusableCard(shape = AminShapes.Card, onClick = link.onOpen) {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                            Icon(link.icon, contentDescription = null, tint = CinemaRed, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(link.label, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
            if (doorways.isNotEmpty()) item(key = "doorways") {
                SectionRow(title = "ورود مستقیم به سینماها", items = doorways, key = { it.id }, showNavigation = false) { service ->
                    ServiceCard(service = service, onClick = { onOpenService(service) })
                }
            }
        }
    }
}
