package com.amin.tvos.ui.components

import androidx.compose.ui.unit.sp
import android.net.Uri
import android.webkit.CookieManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.memory.MemoryCache
import coil.imageLoader
import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.ui.theme.SurfaceElevated
import com.amin.tvos.ui.theme.TextPrimary
import com.amin.tvos.ui.theme.TextSecondary
import com.amin.tvos.ui.theme.AminShapes

/**
 * Builds the poster request for a card.
 *
 * Some services only serve posters to a signed-in browser. The session cookie is attached
 * strictly when the image lives on the same host as the content page, so nothing leaks to
 * a third-party CDN.
 */
@Composable
fun authenticatedPosterModel(
    posterUrl: String,
    pageUrl: String,
    widthPx: Int? = null,
    heightPx: Int? = null
): Any? {
    val context = LocalContext.current
    fun build(): Any = if (!posterUrl.startsWith("http")) posterUrl else {
        posterRequest(context, posterUrl, pageUrl)
            .apply {
                if (widthPx != null && heightPx != null) {
                    size(widthPx, heightPx)
                    memoryCacheKey(posterKey(posterUrl, widthPx, heightPx))
                }
            }
            .build()
    }
    // Artwork on a public CDN never carries the session, so its request needs no cookie lookup
    // and can be ready in the first frame. Same-host artwork keeps the off-main cookie path.
    val publicModel = remember(posterUrl, pageUrl, widthPx, heightPx) {
        if (needsPageSession(posterUrl, pageUrl)) null else build()
    }
    if (publicModel != null) return publicModel
    val request by produceState<Pair<List<Any?>, Any?>?>(
        initialValue = null, posterUrl, pageUrl, widthPx, heightPx
    ) {
        value = listOf(posterUrl,pageUrl,widthPx,heightPx) to withContext(Dispatchers.IO) { build() }
    }
    // Never send an unauthenticated first request or briefly show the previous title's art.
    return request?.takeIf { it.first == listOf(posterUrl,pageUrl,widthPx,heightPx) }?.second
}

/** True only when [posterRequest] would read the cookie store for this image. */
private fun needsPageSession(posterUrl: String, pageUrl: String): Boolean {
    if (!posterUrl.startsWith("http")) return false
    val posterHost = runCatching { Uri.parse(posterUrl).host }.getOrNull()
    val pageHost = runCatching { Uri.parse(pageUrl).host }.getOrNull()
    return !posterHost.isNullOrBlank() && posterHost.equals(pageHost, true)
}

private fun posterKey(url: String, width: Int, height: Int) = "$url@${width}x$height"

/**
 * The same authenticated request, deliberately asked for at a tiny size so that scaling it
 * up is what produces the blur. That keeps the soft cinema backdrop identical on Android 9 —
 * where `Modifier.blur` does nothing — and costs a fraction of the memory of a full poster.
 */
@Composable
fun blurredBackdropModel(posterUrl: String, pageUrl: String): Any? {
    val context = LocalContext.current
    val request by produceState<Pair<String, Any?>?>(null, posterUrl, pageUrl) {
        value = posterUrl to withContext(Dispatchers.IO) {
            if (!posterUrl.startsWith("http")) posterUrl else {
                posterRequest(context, posterUrl, pageUrl)
                    .size(96, 144)
                    .crossfade(true)
                    .build()
            }
        }
    }
    return request?.takeIf { it.first == posterUrl }?.second
}

/** Shared builder so the same-host cookie rule lives in exactly one place. */
internal fun posterRequest(
    context: android.content.Context,
    posterUrl: String,
    pageUrl: String
): ImageRequest.Builder = ImageRequest.Builder(context)
    .data(posterUrl)
    .apply {
        val posterHost = runCatching { Uri.parse(posterUrl).host }.getOrNull()
        val pageHost = runCatching { Uri.parse(pageUrl).host }.getOrNull()
        // Wikimedia asks automated clients to identify themselves. OkHttp's generic
        // default receives HTTP 403 for these public portraits on the TV WebView device.
        if (posterHost == "commons.wikimedia.org" || posterHost == "upload.wikimedia.org") {
            addHeader("User-Agent", "Aminema/${com.amin.tvos.BuildConfig.VERSION_NAME} (personal Android TV metadata; https://github.com/AminAsadollah25/aminema-tv)")
        }
        if (!posterHost.isNullOrBlank() && posterHost.equals(pageHost, true)) {
            CookieManager.getInstance().getCookie(posterUrl)
                ?.takeIf { it.isNotBlank() }
                ?.let { addHeader("Cookie", it) }
            addHeader("Referer", pageUrl)
        }
    }

/** Poster card for a "latest" catalog row. Opens the service's normal detail page. */
@Composable
fun LargeTitlePoster(
    thumbnailUrl: String,
    detailUrl: String,
    pageUrl: String,
    title: String,
    widthPx: Int,
    heightPx: Int,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit
) {
    var detailLoaded by remember(detailUrl, pageUrl) { mutableStateOf(false) }
    val fallback = authenticatedPosterModel(thumbnailUrl, pageUrl, widthPx, heightPx)
    val detail = authenticatedPosterModel(detailUrl, pageUrl, widthPx, heightPx)
    val context = LocalContext.current
    val cachedThumbnail = remember(thumbnailUrl) {
        context.imageLoader.memoryCache?.get(MemoryCache.Key(posterKey(thumbnailUrl,240,360)))?.bitmap?.asImageBitmap()
            ?: context.imageLoader.memoryCache?.get(MemoryCache.Key(posterKey(thumbnailUrl,360,540)))
            ?.bitmap?.asImageBitmap()
    }
    Box(modifier) {
        if (!detailLoaded && cachedThumbnail != null) androidx.compose.foundation.Image(
            bitmap = cachedThumbnail, contentDescription = null,
            contentScale = contentScale, modifier = Modifier.fillMaxSize()
        )
        if (!detailLoaded) AsyncImage(
            model = fallback, contentDescription = title, contentScale = contentScale,
            modifier = Modifier.fillMaxSize()
        )
        if (detailUrl.isNotBlank() && detailUrl != thumbnailUrl && detail != null) AsyncImage(
            model = detail, contentDescription = if(detailLoaded) title else null, contentScale = contentScale,
            onSuccess = { detailLoaded = true },
            onError = { detailLoaded = false },
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** Lightweight rail thumbnails deliberately do not request detail-page artwork. */
@Composable
fun CatalogCard(
    item: CatalogItem,
    onClick: () -> Unit,
    onFocused: (Boolean) -> Unit = {},
    /** Optional canonical/source status; ordinary rails keep their existing episode footer. */
    footerLabel: String? = null,
    /** Compact archive grid; existing Home rails retain their original 270dp artwork. */
    posterHeight: Dp = 270.dp,
    /** Off where every card is the same kind: the page or row title already says it. */
    showKind: Boolean = true,
    /** Home's small rows: smaller words and margins under the poster. */
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val posterModel = authenticatedPosterModel(item.posterUrl, item.contentUrl, if (compact) 240 else 360, if (compact) 360 else 540)
    FocusableCard(
        modifier = modifier.width(180.dp),
        focusedScale = 1.06f,
        onClick = onClick,
        onInteractionFocusChanged = onFocused
    ) { focused ->
        Column(Modifier.padding(bottom = if (compact) 5.dp else 8.dp)) {
            Box(Modifier.fillMaxWidth().height(posterHeight).background(SurfaceElevated)) {
                if (item.posterUrl.isNotBlank()) {
                    AsyncImage(
                        model = posterModel,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(SurfaceElevated, Color(0xFF2A2A36))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(56.dp)
                        )
                    }
                }
                if (showKind) Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .clip(AminShapes.Small)
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        if (item.kind == CatalogKind.SERIES) "سریال" else "فیلم",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                }
                // A small poster has room for one mark; dubbed is the one that matters most.
                if (compact) {
                    if (item.hasPersianDub) LanguageBadge("دوبله", Color(0xFF138A57),
                        Modifier.align(Alignment.TopEnd).padding(5.dp))
                } else if (item.hasPersianDub || item.hasPersianSubtitle) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                    ) {
                        if (item.hasPersianDub) {
                            LanguageBadge(
                                text = "دوبله فارسی",
                                color = Color(0xFF138A57)
                            )
                        }
                        if (item.hasPersianSubtitle) {
                            LanguageBadge(
                                text = "زیرنویس فارسی",
                                color = Color(0xFF2E6F9E),
                                modifier = Modifier.padding(top = if (item.hasPersianDub) 5.dp else 0.dp)
                            )
                        }
                    }
                }
            }
            Text(
                com.amin.tvos.ui.metadata.displayTitle(item.title,item.year),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    .let { if (compact) it.copy(fontSize = 14.sp, lineHeight = 17.sp) else it },
                maxLines = 1,
                minLines = 1,
                color = if (focused) Color.White else TextPrimary,
                overflow = TextOverflow.Ellipsis,
                modifier = if (compact) Modifier.padding(start = 8.dp, top = 6.dp, end = 8.dp)
                    else Modifier.padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 2.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compact) 18.dp else 30.dp)
                    .padding(horizontal = if (compact) 8.dp else 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                val footer = footerLabel ?: item.episodeLabel.takeIf {
                    item.kind == CatalogKind.SERIES && it.isNotBlank()
                }?.let { com.amin.tvos.ui.metadata.compactEpisodeLabel(it) }.orEmpty().ifBlank {
                    if(item.kind==CatalogKind.MOVIE) com.amin.tvos.ui.metadata.displayReleaseYear(
                        com.amin.tvos.data.model.SpotlightItem(item.title,item.kind,item.contentUrl,
                            serviceId=item.serviceId,year=item.year,country=item.country)
                    ) else ""
                }
                if (footer.isNotBlank()) {
                    Text(
                        footer,
                        style = if (compact) MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp) else MaterialTheme.typography.labelLarge,
                        color = if (focused) Color.White.copy(alpha = 0.8f) else TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun LanguageBadge(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        color = Color.White,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        modifier = modifier
            .clip(AminShapes.Tag)
            .background(color.copy(alpha = 0.94f))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}
