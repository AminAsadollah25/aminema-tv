package com.amin.tvos.ui.home

import androidx.compose.foundation.relocation.bringIntoViewResponder
import android.provider.Settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import com.amin.tvos.ui.components.artworkDrift
import com.amin.tvos.ui.components.rememberArtworkDrift
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.isSpecified
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.amin.tvos.ui.metadata.toPersianMetadataLabel
import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.SpotlightItem
import com.amin.tvos.ui.components.authenticatedPosterModel
import com.amin.tvos.ui.components.rememberArtworkAccent
import com.amin.tvos.data.FilmRoozTrailerLookup
import com.amin.tvos.data.FilmRoozPromo
import kotlinx.coroutines.delay
import com.amin.tvos.ui.theme.AminShapes

internal class HomeRailPreviewState {
    class Anchor(val item: CatalogItem) {
        val requester = FocusRequester()
        /** Measured only when asked: scrolling a rail must not recompute every card's position. */
        internal var coordinates: LayoutCoordinates? = null
        val bounds: Rect
            get() = coordinates?.takeIf { it.isAttached }?.previewBounds() ?: Rect.Zero
    }

    data class Request(val anchor: Anchor, val mouse: Boolean)

    val primary = FocusRequester()
    var pending by mutableStateOf<Request?>(null)
        private set
    var expanded by mutableStateOf<Anchor?>(null)
        private set
    var focusActionsOnOpen by mutableStateOf(false)
        private set
    private var mouseOpened by mutableStateOf(false)
    private var mouseOutside by mutableStateOf(false)
    private var hovered by mutableStateOf<Anchor?>(null)
    private var panelBounds = Rect.Zero
    internal var rootBounds = Rect.Zero
    private var focused: Anchor? = null
    private var dismissed: Anchor? = null
    /**
     * The remote is on the opened card's buttons. They take focus only then: an arrow key on the
     * card must reach the neighbouring card, not a button that disappears as the card closes.
     */
    var insidePanel = false
        private set

    val pointerLeftPanel: Boolean
        get() = expanded != null && mouseOpened && mouseOutside

    fun focusChanged(anchor: Anchor, isFocused: Boolean) {
        if (isFocused) {
            if (focused === anchor) return
            focused = anchor
            if (expanded !== anchor) dismiss()
            if (dismissed !== anchor) pending = Request(anchor, mouse = false)
        } else {
            if (focused === anchor) focused = null
            if (dismissed === anchor) dismissed = null
            if (pending?.let { it.anchor === anchor && !it.mouse } == true) pending = null
            if (expanded === anchor && !insidePanel && !mouseOpened) dismiss()
        }
    }

    fun hoverChanged(anchor: Anchor, entered: Boolean) {
        if (entered) {
            hovered = anchor
            if (expanded !== anchor && dismissed !== anchor && !insidePanel) {
                pending = Request(anchor, mouse = true)
            }
        } else if (hovered === anchor) {
            hovered = null
            if (pending?.let { it.anchor === anchor && it.mouse } == true) pending = null
            if (dismissed === anchor && focused !== anchor) dismissed = null
        }
    }

    fun panelPositioned(anchor: Anchor, bounds: Rect) {
        if (expanded === anchor) panelBounds = bounds
    }

    fun needsHorizontalReveal(anchor: Anchor): Boolean =
        expanded === anchor && panelBounds.width > 0 &&
            (panelBounds.left < rootBounds.left || panelBounds.right > rootBounds.right)

    fun updateMousePosition(position: Offset) {
        val anchor = expanded ?: return
        if (!mouseOpened) return
        // Enter/exit on a child may be synthesized while the card animates. Only
        // the cursor leaving the actual combined hit area should close the preview.
        mouseOutside = !panelBounds.contains(position) && !anchor.bounds.contains(position)
        if (mouseOutside && hovered === anchor) {
            hoverChanged(anchor, false)
        }
    }

    fun closeMousePreview(anchor: Anchor) {
        if (expanded !== anchor || !pointerLeftPanel) return
        val next = pending?.takeIf { it.mouse && hovered === it.anchor }
        dismiss()
        pending = next
    }

    fun open(request: Request) {
        val anchor = request.anchor
        val stillSelected = if (request.mouse) hovered === anchor else focused === anchor
        if (stillSelected && pending == request && anchor.bounds.width > 0) {
            show(anchor, request.mouse)
        }
    }

    private fun show(anchor: Anchor, mouse: Boolean) {
        if (expanded !== anchor) {
            mouseOutside = false
            panelBounds = Rect.Zero
        }
        mouseOpened = mouse
        focusActionsOnOpen = false
        expanded = anchor
        pending = null
    }

    fun select(anchor: Anchor) {
        if (expanded === anchor) {
            enterActions(anchor)
        } else if (anchor.bounds.width > 0) {
            show(anchor, mouse = false)
            focusActionsOnOpen = true
        }
    }

    fun enterActions(anchor: Anchor): Boolean {
        if (expanded !== anchor) return false
        // Keep the panel alive during the synchronous card → button focus handoff.
        insidePanel = true
        mouseOpened = false
        focusActionsOnOpen = false
        primary.requestFocus()
        return true
    }

    fun panelFocusChanged(hasFocus: Boolean) {
        if (!hasFocus && insidePanel) dismiss()
        insidePanel = hasFocus
    }

    fun dismiss(restore: Boolean = false) {
        val previous = expanded
        val returnFocus = restore && !mouseOpened
        pending = null
        expanded = null
        mouseOpened = false
        mouseOutside = false
        focusActionsOnOpen = false
        insidePanel = false
        if (previous != null && (restore || hovered === previous)) {
            dismissed = previous
            if (returnFocus && focused !== previous) previous.requester.requestFocus()
        }
    }

    fun detach(anchor: Anchor) {
        hoverChanged(anchor, false)
        focusChanged(anchor, false)
        if (expanded === anchor) dismiss()
        if (dismissed === anchor) dismissed = null
    }
}

internal data class HomePreviewBinding(
    val state: HomeRailPreviewState,
    val resolve: (CatalogItem) -> SpotlightItem,
    val onDetails: (SpotlightItem) -> Unit,
    val onPlay: (SpotlightItem) -> Unit,
    val trailerServiceUrl: String
)

@Composable
private fun railPreviewAnchor(anchor: HomeRailPreviewState.Anchor, preview: HomeRailPreviewState, downEnters: Boolean): Modifier {
    DisposableEffect(anchor) {
        onDispose { preview.detach(anchor) }
    }
    return Modifier
        .watchPreviewPointer(anchor) { preview.hoverChanged(anchor, it) }
        .focusRequester(anchor.requester)
        .onFocusChanged { preview.focusChanged(anchor, it.isFocused) }
        .onPreviewKeyEvent {
            when (it.key) {
                Key.DirectionDown -> downEnters && it.type == KeyEventType.KeyDown && preview.enterActions(anchor)
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                    if (it.type == KeyEventType.KeyUp) preview.select(anchor)
                    true
                }
                else -> false
            }
        }
        .onPlaced { anchor.coordinates = it }
}

internal fun Modifier.trackRailPreviewPointer(preview: HomeRailPreviewState) =
    onGloballyPositioned { preview.rootBounds = it.previewBounds() }
        .pointerInput(preview) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val mouse = event.changes.firstOrNull { it.type == PointerType.Mouse } ?: continue
                    when (event.type) {
                        PointerEventType.Enter, PointerEventType.Move, PointerEventType.Exit ->
                            preview.updateMousePosition(mouse.position + preview.rootBounds.topLeft)
                    }
                }
            }
        }

private fun LayoutCoordinates.previewBounds(): Rect {
    val start = positionInRoot()
    return Rect(start.x, start.y, start.x + size.width, start.y + size.height)
}

private fun Modifier.watchPreviewPointer(anchor: HomeRailPreviewState.Anchor, onHover: (Boolean) -> Unit) =
    pointerInput(anchor) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.changes.none { it.type == PointerType.Mouse }) continue
                when (event.type) {
                    PointerEventType.Enter -> onHover(true)
                    PointerEventType.Exit -> onHover(false)
                }
            }
        }
    }

@Composable
internal fun HomeRailPreviewEffects(
    preview: HomeRailPreviewState,
    isActive: Boolean
) {
    val pending = preview.pending
    LaunchedEffect(pending, isActive) {
        if (isActive && pending != null) {
            delay(if (pending.mouse) 80L else 220L)
            preview.open(pending)
        } else if (!isActive) preview.dismiss(restore = false)
    }
    val anchor = preview.expanded ?: return
    if (!isActive) return
    val pointerLeft = preview.pointerLeftPanel
    LaunchedEffect(anchor, pointerLeft) {
        if (pointerLeft) {
            delay(150L)
            preview.closeMousePreview(anchor)
        }
    }
    BackHandler { preview.dismiss(restore = true) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun QuickPreviewSlot(
    item: CatalogItem,
    binding: HomePreviewBinding?,
    cardWidth: Dp,
    bannerHeight: Dp,
    reserveHeight: Boolean,
    fullWidth: Boolean = false,
    fixedPreviewHeight: Boolean = false,
    /** Scroll the whole opened card into view, vertically too (archive grid rows). */
    revealWhole: Boolean = false,
    /**
     * Height of the opened card when it should grow past the resting card (wide banners):
     * the slot animates to it and the panel uses a 16:9 frame, so trailers and their
     * burned-in subtitles are not cropped.
     */
    expandedHeight: Dp = Dp.Unspecified,
    /**
     * Home's small rows: Down always goes straight to the next row (OK enters the buttons), and
     * the opened card leaves out the synopsis and the words on the secondary buttons.
     */
    compact: Boolean = false,
    content: @Composable (Modifier) -> Unit
) {
    if (binding == null) {
        content(Modifier)
        return
    }
    val preview = binding.state
    val anchor = remember(item, preview) { HomeRailPreviewState.Anchor(item) }
    val open = preview.expanded === anchor
    val reveal = remember { BringIntoViewRequester() }
    val viewport = LocalConfiguration.current.screenWidthDp.dp
    val density = LocalDensity.current
    var measuredCardHeight by remember { mutableStateOf(bannerHeight) }
    val grows = expandedHeight.isSpecified && !fullWidth
    val panelHeight = if (grows) expandedHeight else bannerHeight
    val wideWidth = if (fullWidth) cardWidth else (
        if (grows) expandedHeight * (16f / 9f) else bannerHeight * if (reserveHeight) 2.15f else 16f / 9f
    ).coerceAtMost(viewport * 0.63f).coerceAtLeast(cardWidth)
    val transition = updateTransition(open, label = "quickPreview")
    val revealProgress = transition.animateFloat(
        transitionSpec = { tween(if (targetState) 205 else 155, easing = FastOutSlowInEasing) },
        label = "quickPreviewReveal"
    ) { if (it) 1f else 0f }
    val showPanel = transition.currentState || transition.targetState
    // Height the open card grows to; unspecified keeps the resting card's own height.
    val grownHeight = when {
        !showPanel -> Dp.Unspecified
        fullWidth -> bannerHeight
        grows -> expandedHeight
        else -> Dp.Unspecified
    }
    // Home places the whole card, also when the remote moves on to its low buttons; otherwise
    // the page would scroll until the button itself stood at the top of the screen.
    val whole = remember { WholeFrameResponder() }
    Box(
        (if (compact) Modifier.bringIntoViewResponder(whole).onSizeChanged { whole.size = it } else Modifier)
            // The reveal runs in the layout phase: the slot is re-measured per frame, but the
            // card and the panel inside it are no longer recomposed sixty times a second.
            .layout { measurable, constraints ->
                val progress = revealProgress.value
                val width = if (fullWidth && constraints.hasBoundedWidth) constraints.maxWidth
                    else constraints.constrainWidth((cardWidth + (wideWidth - cardWidth) * progress).roundToPx())
                val slot = if (grownHeight.isSpecified) {
                    val height = constraints.constrainHeight((measuredCardHeight +
                        (grownHeight - measuredCardHeight).coerceAtLeast(0.dp) * progress).roundToPx())
                    Constraints.fixed(width, height)
                } else {
                    val min = if (reserveHeight)
                        constraints.constrainHeight(bannerHeight.roundToPx()) else constraints.minHeight
                    Constraints(width, width, min, constraints.maxHeight)
                }
                val placeable = measurable.measure(slot)
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .then(if (showPanel) Modifier.clipToBounds() else Modifier)
            .bringIntoViewRequester(reveal),
        contentAlignment = Alignment.TopStart
    ) {
        content(railPreviewAnchor(anchor, preview, downEnters = !compact)
            .onSizeChanged { measuredCardHeight = with(density) { it.height.toDp() } }
            .graphicsLayer { alpha = (1f - 1.8f * revealProgress.value).coerceIn(0f, 1f) })
        if (showPanel) {
            // Deliberately not remembered: metadata and trailer links can arrive while it is open.
            val title = binding.resolve(item)
            PreviewPanel(
                item = title,
                anchor = anchor,
                preview = preview,
                // Keep the text, badges and controls measured at their final width while
                // the row reveals the card. Only the clip and opacity change mid-transition.
                modifier = Modifier.zIndex(3f)
                    .then(if (fullWidth) Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true)
                    else Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(wideWidth))
                    .then(if (grows) Modifier.wrapContentHeight(Alignment.Top, unbounded = true) else Modifier)
                    .height(if (fixedPreviewHeight) bannerHeight else maxOf(panelHeight, measuredCardHeight)),
                progress = { revealProgress.value },
                interactive = open,
                onDetails = { preview.dismiss(restore = true); binding.onDetails(title) },
                onPlay = { preview.dismiss(restore = true); binding.onPlay(title) },
                trailerServiceUrl = binding.trailerServiceUrl,
                compact = compact
            )
        }
    }
    LaunchedEffect(open, preview.focusActionsOnOpen) {
        if (open && preview.focusActionsOnOpen) {
            androidx.compose.runtime.withFrameNanos {}
            preview.enterActions(anchor)
        }
    }
    LaunchedEffect(open) {
        if (open) {
            delay(205L)
            if (fullWidth || revealWhole || grows || preview.needsHorizontalReveal(anchor)) reveal.bringIntoView()
        }
    }
}

@Composable
private fun PreviewPanel(
    item: SpotlightItem,
    anchor: HomeRailPreviewState.Anchor,
    preview: HomeRailPreviewState,
    modifier: Modifier,
    progress: () -> Float,
    interactive: Boolean,
    onDetails: () -> Unit,
    onPlay: () -> Unit,
    trailerServiceUrl: String,
    compact: Boolean
) {
    var actionsFocused by remember { mutableStateOf(false) }
    val openDetails by rememberUpdatedState(onDetails)
    // With poster-only art the poster sits on the far side: text stays clear of it.
    var portraitArt by remember(item.contentUrl) { mutableStateOf(false) }
    val series = item.kind == CatalogKind.SERIES
    var fetched by remember(item.contentUrl) { mutableStateOf(FilmRoozPromo()) }
    val trailerUrl = item.trailerPageUrl.ifBlank { fetched.trailer }
    val hasTrailer = trailerUrl.isNotBlank()
    // Trailers live on FilmRooz even when the title opens on another verified source.
    val trailerSourcePage = if (item.serviceId == "filmrooz") item.contentUrl
        else (item.sourceVariants.firstOrNull { it.providerId == "filmrooz" && it.item.kind == item.kind }
            ?: item.sourceVariants.firstOrNull { it.providerId == "filmrooz" })?.item?.contentUrl.orEmpty()
    // The same page read also brings the site's landscape still for a poster-only title.
    LaunchedEffect(interactive, trailerSourcePage, trailerServiceUrl) {
        if (interactive && trailerSourcePage.isNotBlank()) {
            delay(300)
            fetched = FilmRoozTrailerLookup.find(trailerSourcePage, trailerServiceUrl)
        }
    }
    var playTrailer by remember(item.contentUrl) { mutableStateOf(false) }
    var trailerReady by remember(item.contentUrl) { mutableStateOf(false) }
    var trailerMuted by remember(item.contentUrl) { mutableStateOf(true) }
    var autoTrailer by remember(item.contentUrl) { mutableStateOf(true) }
    val showArtwork: () -> Unit = {
        trailerReady = false
        playTrailer = false
        autoTrailer = false
        trailerMuted = true
    }
    // At its end the trailer fades back into the landscape picture instead of cutting to it.
    var trailerLeaving by remember(item.contentUrl) { mutableStateOf(false) }
    val finishTrailer: () -> Unit = {
        autoTrailer = false
        trailerReady = false
        trailerLeaving = true
    }
    LaunchedEffect(trailerLeaving) {
        if (trailerLeaving) {
            delay(650)
            showArtwork()
            trailerLeaving = false
        }
    }
    val trailerAlpha by animateFloatAsState(
        if (trailerReady) 1f else 0f, animationSpec = tween(600), label = "previewTrailer"
    )
    val context = LocalContext.current
    val allowsMotion = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    LaunchedEffect(interactive, hasTrailer, autoTrailer) {
        if (!interactive) {
            playTrailer = false
            trailerReady = false
            trailerMuted = true
        } else if (hasTrailer && autoTrailer && allowsMotion && !playTrailer) {
            delay(700)
            playTrailer = true
        }
    }
    val titleStyle = (if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall).copy(
        fontWeight = FontWeight.Bold,
        textDirection = TextDirection.Content
    )
    val metadata = listOf(
        if (series) "سریال" else "فیلم",
        item.year,
        item.episodeLabel.ifBlank { item.runtime },
        item.rating.takeIf { it.isNotBlank() }?.let { "IMDb $it" }.orEmpty(),
        item.genres.firstOrNull()?.toPersianMetadataLabel().orEmpty()
    ).filter { it.isNotBlank() }.joinToString("  •  ")
    Surface(
        modifier = modifier
            .onGloballyPositioned { preview.panelPositioned(anchor, it.previewBounds()) }
            .graphicsLayer { alpha = (progress() * 1.5f).coerceIn(0f, 1f) }
            .onPreviewKeyEvent {
                if (it.key == Key.DirectionUp && it.type == KeyEventType.KeyDown) {
                    preview.dismiss(restore = true)
                    true
                } else false
            },
        shape = AminShapes.Card,
        color = Color(0xFF151824),
        contentColor = Color.White,
        border = BorderStroke(
            if (actionsFocused) 1.dp else 2.dp,
            Color.White.copy(alpha = if (actionsFocused) 0.35f else 0.74f)
        ),
        shadowElevation = 24.dp
    ) {
        Box(Modifier.fillMaxSize()) {
            PreviewArtwork(
                item, anchor.item, fetched.backdrop, trailerSourcePage,
                // The picture drifts while it is the hero; it rests under a fully shown trailer.
                moving = interactive && allowsMotion && trailerAlpha < 0.99f
            ) { portraitArt = it }
            if (interactive && hasTrailer && playTrailer) {
                InlineFilmRoozTrailer(
                    url = trailerUrl,
                    serviceUrl = trailerServiceUrl,
                    muted = trailerMuted,
                    onReady = { trailerReady = true },
                    onFailed = showArtwork,
                    onFinished = finishTrailer,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = trailerAlpha }
                )
            }
            if (trailerAlpha > 0f) Box(
                Modifier.fillMaxSize().graphicsLayer { alpha = trailerAlpha }.background(
                    Brush.verticalGradient(
                        0f to Color.Transparent, 0.39f to Color.Black.copy(alpha = 0.27f),
                        0.65f to Color.Black.copy(alpha = 0.75f), 1f to Color(0xF510121A)
                    )
                )
            )
            // A click anywhere on the open card (artwork, trailer or text) opens the details page.
            // Not focusable, so D-pad focus is untouched; the action buttons above it keep their own clicks.
            if (interactive) Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    detectTapGestures(onTap = { openDetails() })
                }
            )
            val besidePoster = portraitArt && !trailerReady
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = if (compact) 16.dp else 24.dp, end = 16.dp, bottom = if (compact) 12.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 8.dp)
            ) {
                Text(item.title, Modifier.fillMaxWidth(if (besidePoster) 0.58f else 0.77f), style = titleStyle,
                    maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
                Text(metadata, style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.86f),
                    modifier = Modifier.fillMaxWidth(if (besidePoster) 0.6f else 0.82f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (item.summary.isNotBlank() && !compact) {
                    Text(item.summary,
                        modifier = Modifier.fillMaxWidth(if (besidePoster) 0.58f else 0.76f),
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                        color = Color.White.copy(alpha = 0.92f),
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Row(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .onFocusChanged {
                            actionsFocused = it.hasFocus
                            preview.panelFocusChanged(it.hasFocus)
                        }
                        .focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PreviewAction(
                        label = if (series) "انتخاب قسمت" else "پخش",
                        primary = true,
                        modifier = Modifier.focusRequester(preview.primary),
                        interactive = interactive,
                        small = compact, reachable = { preview.insidePanel },
                        onClick = onPlay
                    )
                    if (hasTrailer) PreviewAction(
                        label = "تریلر",
                        primary = false,
                        small = compact, reachable = { preview.insidePanel },
                        icon = if (playTrailer) Icons.Filled.Pause else Icons.Filled.SmartDisplay,
                        interactive = interactive,
                        onClick = {
                            autoTrailer = false
                            trailerReady = false
                            trailerMuted = true
                            playTrailer = !playTrailer
                        }
                    )
                    PreviewAction(label = "اطلاعات", primary = false, small = compact, reachable = { preview.insidePanel }, interactive = interactive, onClick = onDetails)
                    if (trailerReady) TrailerSoundButton(trailerMuted, if (compact) 40.dp else 48.dp,
                        Modifier.focusProperties { canFocus = interactive && preview.insidePanel }) { trailerMuted = !trailerMuted }
                }
            }
        }
    }
}

@Composable
internal fun TrailerSoundButton(muted: Boolean, size: Dp = 48.dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = AminShapes.Control
    IconButton(
        onClick = onClick,
        modifier = modifier.size(size).onFocusChanged { focused = it.isFocused }
            .clip(shape).background(if (focused) Color.White else Color(0xA62C3040))
    ) {
        // The speaker always faces right, into the picture, also on right-to-left screens.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Icon(
                if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = if (muted) "روشن کردن صدای تریلر" else "قطع صدای تریلر",
                tint = if (focused) Color(0xFF151824) else Color.White
            )
        }
    }
}

@Composable
private fun PreviewArtwork(
    item: SpotlightItem,
    artworkItem: CatalogItem,
    siteStill: String = "",
    siteStillPage: String = "",
    moving: Boolean = false,
    onPortrait: (Boolean) -> Unit = {}
) {
    val poster = artworkItem.posterUrl.ifBlank { item.posterUrl }
    val posterPage = if (artworkItem.posterUrl.isNotBlank()) artworkItem.contentUrl else item.contentUrl
    val catalogWide = (if (item.backdropPageUrl.isNotBlank()) item.backdropUrl
        else artworkItem.backdropUrl.ifBlank { item.backdropUrl })
        .takeUnless { it.isBlank() || (it == poster && item.backdropPageUrl.isBlank()) }
    // Catalogue landscape art stays (no flash once it is shown). Where there is none, or it turns
    // out to be portrait, the FilmRooz page's own landscape still replaces the stretched poster.
    var catalogRejected by remember(catalogWide) { mutableStateOf(false) }
    val useStill = item.backdropPageUrl.isBlank() && siteStill.isNotBlank() &&
        (catalogWide == null || catalogRejected)
    val wide = if (useStill) siteStill else catalogWide
    val widePage = if (useStill) siteStillPage else item.backdropPageUrl.ifBlank {
        if (artworkItem.backdropUrl == wide) artworkItem.contentUrl else item.contentUrl
    }
    var wideRejected by remember(wide) { mutableStateOf(false) }
    var wideReady by remember(wide) { mutableStateOf(false) }
    LaunchedEffect(wideReady) { onPortrait(!wideReady) }
    // Both request sizes match existing card cache keys. Only the selected card needs preview art.
    // Keep the entire canvas painted during image loading and trailer transitions.
    // A real wide image always takes precedence over the portrait treatment.
    if (!wideReady) PortraitPreviewArtwork(poster, posterPage)
    val drift by rememberArtworkDrift(moving && wideReady)
    if (wide != null && !wideRejected) {
        val model = authenticatedPosterModel(wide, widePage, 688, 387)
        if (model != null) AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onSuccess = { success ->
                val art = success.result.drawable
                val isLandscape = art.intrinsicHeight > 0 &&
                    art.intrinsicWidth.toFloat() / art.intrinsicHeight >= 1.25f
                wideReady = isLandscape
                wideRejected = !isLandscape
                if (!isLandscape && !useStill) catalogRejected = true
            },
            onError = {
                wideReady = false
                wideRejected = true
                if (!useStill) catalogRejected = true
            },
            modifier = Modifier.fillMaxSize().graphicsLayer {
                alpha = if (wideReady) 1f else 0f
                artworkDrift(drift)
            }
        )
    }
    if (wideReady) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.35f to Color.Black.copy(alpha = 0.15f),
                    0.60f to Color.Black.copy(alpha = 0.70f),
                    1f to Color(0xF510121A)
                )
            ).background(
                Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = 0.54f),
                    0.42f to Color.Black.copy(alpha = 0.22f),
                    0.78f to Color.Transparent
                )
            )
        )
    }
}

@Composable
private fun PortraitPreviewArtwork(poster: String, page: String) {
    val ink = Color(0xFF10131D)
    // The open card continues the poster's own colour. Light posters keep their hue but are
    // capped in brightness, so the white title, synopsis and buttons stay readable.
    val tone = readablePreviewTone(rememberArtworkAccent(poster, page, Color(0xFF566D88)))
    val shadow = lerp(ink, tone, 0.55f)
    val middle = lerp(ink, tone, 0.78f)
    Box(
        Modifier.fillMaxSize().background(
            Brush.horizontalGradient(0f to shadow, 0.55f to middle, 1f to middle)
        ),
        contentAlignment = Alignment.CenterEnd
    ) {
        if (poster.isNotBlank()) Box(
            Modifier.fillMaxHeight().aspectRatio(2f / 3f, matchHeightConstraintsFirst = true)
        ) {
            AsyncImage(
                model = authenticatedPosterModel(poster, page, 360, 540),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
            // Only the poster's inner edge melts into the card colour; the artwork itself stays whole.
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        0f to middle,
                        0.06f to middle.copy(alpha = 0.6f),
                        0.16f to Color.Transparent
                    )
                )
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0.62f to Color.Transparent,
                    1f to ink.copy(alpha = 0.6f)
                )
            )
        )
    }
}

/** Same hue, luminance capped at about 0.16: white text on it keeps a contrast near 5:1. */
private fun readablePreviewTone(color: Color, maxLuminance: Float = 0.16f): Color {
    val luminance = color.luminance()
    if (luminance <= maxLuminance) return color
    val scale = Math.pow((maxLuminance / luminance).toDouble(), 1.0 / 2.2).toFloat()
    return Color(color.red * scale, color.green * scale, color.blue * scale, color.alpha)
}

@Composable
private fun PreviewAction(
    label: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    reachable: () -> Boolean = { true },
    /** Low button; only the main one keeps its word, the others show their icon. */
    small: Boolean = false,
    icon: ImageVector = if (primary) Icons.Filled.PlayArrow else Icons.Filled.Info
) {
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val highContrast = primary || focused
    Button(
        onClick = { if (interactive) onClick() },
        modifier = modifier.then(if (small) Modifier.height(40.dp) else Modifier.heightIn(min = 48.dp))
            .then(if (small && !primary) Modifier.width(44.dp) else Modifier)
            .focusProperties { canFocus = interactive && reachable() }
            .onFocusChanged { focused = it.isFocused },
        shape = AminShapes.Control,
        contentPadding = if (small) PaddingValues(horizontal = if (primary) 14.dp else 0.dp) else PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (highContrast) Color.White else Color(0xA62C3040),
            contentColor = if (highContrast) Color(0xFF151824) else Color.White
        ),
        border = if (focused) BorderStroke(3.dp, colors.primary) else null
    ) {
        Icon(
            icon,
            contentDescription = label.takeIf { small && !primary },
            modifier = if (small && !primary) Modifier else Modifier.padding(end = 6.dp)
        )
        if (!small || primary) Text(label, maxLines = 1)
    }
}
