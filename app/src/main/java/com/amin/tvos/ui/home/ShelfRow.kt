package com.amin.tvos.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.amin.tvos.data.ShelfEntry
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.ui.components.FocusableCard
import com.amin.tvos.ui.components.authenticatedPosterModel
import com.amin.tvos.ui.spotlight.persianDigits
import com.amin.tvos.ui.theme.AminShapes
import com.amin.tvos.ui.theme.CinemaRed
import com.amin.tvos.ui.theme.SurfaceElevated
import com.amin.tvos.ui.theme.TextSecondary

/** Moves the remote to the card beside one that is about to leave its row. */
internal class ShelfFocus {
    private val cards = HashMap<String, FocusRequester>()
    fun of(entry: ShelfEntry): FocusRequester = cards.getOrPut(entry.key) { FocusRequester() }

    /** False when it was the only card. */
    fun leave(entries: List<ShelfEntry>, leaving: ShelfEntry): Boolean {
        val index = entries.indexOfFirst { it.key == leaving.key }
        val beside = entries.getOrNull(index + 1) ?: entries.getOrNull(index - 1) ?: return false
        return runCatching { of(beside).requestFocus() }.isSuccess
    }
}

/** Room the shelf takes at the bottom of the full-screen slideshow. */
internal val SHELF_HEIGHT = 146.dp
private val CARD_HEIGHT = 84.dp

/**
 * «دم دستت»: one low row over the dark foot of the slideshow. The cards are wide and flat, a
 * small poster beside two lines of text, so the running trailer keeps most of the screen.
 */
@Composable
internal fun ShelfRow(
    entries: List<ShelfEntry>,
    firstFocus: FocusRequester,
    poster: (ShelfEntry) -> String,
    onOpen: (ShelfEntry) -> Unit,
    onPutAway: (ShelfEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val state = rememberLazyListState()
    val focus = remember { ShelfFocus() }
    Column(modifier.fillMaxWidth().height(SHELF_HEIGHT)) {
        Row(Modifier.padding(horizontal = 48.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("دم دستت", style = MaterialTheme.typography.titleLarge, color = Color.White)
            Text("برای فرستادن به تاریخچه، OK را نگه دار", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp,
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Rtl))
        }
        LazyRow(state = state, contentPadding = PaddingValues(horizontal = 48.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
            itemsIndexed(entries, key = { _, entry -> entry.key }) { index, entry ->
                ShelfCard(entry, poster(entry), { onOpen(entry) }, { focus.leave(entries, entry); onPutAway(entry) },
                    (if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                        .focusRequester(focus.of(entry)).animateItem())
            }
        }
    }
}

@Composable
internal fun ShelfCard(
    entry: ShelfEntry, poster: String, onClick: () -> Unit, onHold: (() -> Unit)?,
    modifier: Modifier = Modifier, width: Dp = 226.dp
) {
    val title = entry.title
    // With the remote a held OK repeats; which action it was is decided on release.
    val held = remember { booleanArrayOf(false) }
    FocusableCard(
        modifier = modifier.width(width).height(CARD_HEIGHT).onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown) held[0] = event.nativeKeyEvent.repeatCount > 0
            false
        },
        focusedScale = 1.05f,
        onClick = {
            val long = held[0]
            held[0] = false
            if (long && onHold != null) onHold() else onClick()
        },
        onLongClick = onHold
    ) { focused ->
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.width(56.dp).fillMaxHeight().background(SurfaceElevated)) {
                if (poster.isNotBlank()) AsyncImage(
                    model = authenticatedPosterModel(poster, title.contentUrl, 168, 252),
                    contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                )
            }
            Column(Modifier.fillMaxHeight().padding(horizontal = 12.dp), Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                val year = title.item?.year.orEmpty()
                val label = if (year.isNotBlank() && !title.title.contains(year)) "${title.title} ($year)" else title.title
                Text(label, fontSize = 15.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = Color.White, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content))
                Text(
                    (if (entry.label.isBlank()) if (title.kind == CatalogKind.SERIES) "سریال" else "فیلم" else entry.label).persianDigits(),
                    fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (focused) Color.White.copy(alpha = 0.85f) else TextSecondary
                )
                if (entry.progress > 0f) Box(
                    Modifier.fillMaxWidth().height(3.dp).clip(AminShapes.Bar).background(Color.White.copy(alpha = 0.2f))
                ) { Box(Modifier.fillMaxWidth(entry.progress).fillMaxHeight().background(CinemaRed)) }
            }
        }
    }
}
