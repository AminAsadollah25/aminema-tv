package com.amin.tvos.ui.spotlight

import android.provider.Settings
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amin.tvos.data.FilmRoozTrailerLookup
import com.amin.tvos.ui.home.InlineFilmRoozTrailer
import com.amin.tvos.ui.home.TrailerSoundButton

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.amin.tvos.data.ContentMetadataPolicy
import com.amin.tvos.data.model.AwardEvent
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.PersonRef
import com.amin.tvos.data.model.SourceVariant
import com.amin.tvos.data.model.SpotlightAction
import com.amin.tvos.data.model.SpotlightItem
import com.amin.tvos.ui.components.FocusableCard
import com.amin.tvos.ui.components.LargeTitlePoster
import com.amin.tvos.ui.components.authenticatedPosterModel
import com.amin.tvos.ui.components.blurredBackdropModel
import com.amin.tvos.ui.metadata.displayReleaseYear
import com.amin.tvos.ui.metadata.displayTitle
import com.amin.tvos.ui.metadata.compactEpisodeLabel
import com.amin.tvos.ui.metadata.displayCountries
import com.amin.tvos.ui.metadata.displayLanguages
import com.amin.tvos.ui.metadata.visibleSources
import com.amin.tvos.ui.metadata.isIranianTitle
import com.amin.tvos.ui.metadata.spotlightCategory
import com.amin.tvos.ui.metadata.toPersianMetadataLabel
import com.amin.tvos.ui.theme.CinemaRed
import com.amin.tvos.ui.theme.Ink
import com.amin.tvos.ui.theme.SurfaceElevated
import com.amin.tvos.ui.theme.TextPrimary
import com.amin.tvos.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun SpotlightScreen(
    item: SpotlightItem,
    isFavorite: Boolean,
    metadataLoading: Boolean,
    showEpisodeNavigator: Boolean = false,
    startAtEpisodes: Boolean = false,
    trailerServiceUrl: String = "",
    fullScreenEpisodeContent: Boolean = false,
    episodeNavigatorContent: @Composable (focusRequest: Int, onShowDetails: () -> Unit) -> Unit = { _, _ -> },
    /**
     * Series play + season/episode dropdown, drawn in the Hero action row in place of the
     * primary button. When set, the old full-screen episode section below the Hero is not used.
     */
    seriesActions: (@Composable (primaryModifier: Modifier) -> Unit)? = null,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSourceSelected: (SourceVariant) -> Unit = {},
    onAction: (SpotlightAction) -> Unit
) {
    val primaryFocus = remember { FocusRequester() }
    // Keyed to the title (canonical id) rather than the playback page, so a source switch does
    // not re-run the initial focus pass and pull focus off the source button.
    var primaryActionReady by remember(item.canonicalId.ifBlank { item.contentUrl }) { mutableStateOf(false) }
    val isSeries = item.kind == CatalogKind.SERIES
    val heroEpisodes = isSeries && seriesActions != null
    val launchEpisodes = startAtEpisodes && isSeries && showEpisodeNavigator && !heroEpisodes
    var episodeFocusRequest by remember(item.contentUrl) {
        mutableStateOf(if (launchEpisodes) 1 else 0)
    }
    val coroutineScope = rememberCoroutineScope()
    // Keep series actions in the first focus pass, even while metadata is loading.
    val contentVisibleState = remember(isSeries) {
        androidx.compose.animation.core.MutableTransitionState(isSeries)
    }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = if (launchEpisodes) 1 else 0)
    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 50 }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val motionEnabled = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val trailerVisible = !isScrolled && lifecycle == Lifecycle.State.RESUMED
    // Trailers only exist on FilmRooz, but playback may be on another verified source (e.g.
    // MyMoviz for its downloads). Look the trailer up on the FilmRooz page of the same title and
    // key trailer state to the title, not to the playback page, so switching source neither
    // hides the trailer nor restarts it.
    val trailerSourcePage = remember(item.serviceId, item.contentUrl, item.sourceVariants) {
        if (item.serviceId == "filmrooz") item.contentUrl
        else (item.sourceVariants.firstOrNull { it.providerId == "filmrooz" && it.item.kind == item.kind }
            ?: item.sourceVariants.firstOrNull { it.providerId == "filmrooz" })?.item?.contentUrl.orEmpty()
    }
    val trailerKey = item.canonicalId.ifBlank { trailerSourcePage.ifBlank { item.contentUrl } }
    var fetchedTrailer by remember(trailerKey) { mutableStateOf("") }
    val trailerUrl = item.trailerPageUrl.ifBlank { fetchedTrailer }
    var trailerMounted by remember(trailerKey) { mutableStateOf(false) }
    var trailerReady by remember(trailerKey) { mutableStateOf(false) }
    var trailerMuted by remember(trailerKey) { mutableStateOf(true) }
    var autoTrailer by remember(trailerKey) { mutableStateOf(true) }
    fun stopTrailer() {
        trailerReady = false
        trailerMounted = false
        trailerMuted = true
    }
    // The trailer replaces the full-screen backdrop (a large version of the Home preview card):
    // it fades in only after real frames, and the poster fades out with the same curve.
    val trailerAlpha by animateFloatAsState(
        if (trailerReady) 1f else 0f, animationSpec = tween(700), label = "spotlightTrailer"
    )
    // While a trailer plays undisturbed, secondary text steps aside so the video reads as the
    // hero; any key press or pointer movement brings it straight back.
    var interactionTick by remember { mutableIntStateOf(0) }
    var immersive by remember(trailerKey) { mutableStateOf(false) }
    LaunchedEffect(trailerReady, interactionTick) {
        immersive = false
        if (trailerReady) {
            delay(6_000)
            immersive = true
        }
    }
    // Immersive trailer: the dark gradients step aside with the text so the video plays clean;
    // they fade back in on the next key press or pointer movement.
    val scrimAlpha by animateFloatAsState(
        if (immersive) 0f else 1f, animationSpec = tween(if (immersive) 900 else 250), label = "spotlightScrim"
    )
    LaunchedEffect(trailerVisible, trailerSourcePage, item.trailerPageUrl, trailerServiceUrl) {
        if (trailerVisible && trailerSourcePage.isNotBlank() && trailerUrl.isBlank()) {
            delay(300)
            fetchedTrailer = FilmRoozTrailerLookup.find(trailerSourcePage, trailerServiceUrl)
        }
    }
    LaunchedEffect(trailerVisible, trailerUrl, autoTrailer) {
        if (!trailerVisible) stopTrailer()
        else if (trailerUrl.isNotBlank() && autoTrailer && motionEnabled) {
            delay(700)
            trailerMounted = true
        }
    }

    // Keyed to the title, not the playback page: switching source must leave focus on the
    // source button (a second press then picks the next source instead of starting playback).
    LaunchedEffect(trailerKey, primaryActionReady, metadataLoading) {
        if (isSeries) return@LaunchedEffect
        delay(150L)
        contentVisibleState.targetState = true
        if (!primaryActionReady || metadataLoading) return@LaunchedEffect
        // AnimatedVisibility does not attach its focus node on the first composition.
        // Metadata can also make the focused button move and auto-scroll the whole Hero.
        // Wait for the stable layout, restore its top, then focus without opening mid-page.
        delay(50L)
        listState.scrollToItem(0, 0)
        runCatching { primaryFocus.requestFocus() }
        delay(50L)
        listState.scrollToItem(0, 0)
    }
    LaunchedEffect(isSeries, primaryActionReady) {
        // Don't request focus again on a metadata update or steal it from the navigator.
        if (isSeries && primaryActionReady && !launchEpisodes) runCatching { primaryFocus.requestFocus() }
    }

    // Minimal focus scrolling for films too: moving between the hero actions must not lift the
    // page (that stopped the trailer); lower sections still scroll in as they take focus.
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalBringIntoViewSpec provides SeriesFocusScroll
    ) {
        val heroArtUrl = item.backdropUrl.ifBlank { item.posterUrl }
        // Many catalogue titles have no landscape art, so the "backdrop" is the poster itself.
        // Drawn sharp behind the sharp poster it reads as a doubled, ghosted image; drawn as a
        // tiny upscaled (blurred) copy it becomes ambient colour and the poster stays the hero.
        val posterOnlyArt = item.posterUrl.isNotBlank() &&
            (item.backdropUrl.isBlank() || item.backdropUrl == item.posterUrl)
        val sharpBackdropModel = authenticatedPosterModel(
            heroArtUrl, item.backdropPageUrl.ifBlank { item.contentUrl }, 960, 540
        )
        val softBackdropModel = blurredBackdropModel(item.posterUrl, item.contentUrl)
        val backdropModel = if (posterOnlyArt) softBackdropModel else sharpBackdropModel

        Box(
            Modifier
                .fillMaxSize()
                .background(Ink)
                .onPreviewKeyEvent { interactionTick++; false }
                .pointerInput(Unit) {
                    // Any pointer event (mouse move, click, touch) counts as interaction.
                    awaitEachGesture {
                        awaitPointerEvent(PointerEventPass.Initial)
                        interactionTick++
                    }
                }
        ) {
            // Background Layer
            if (heroArtUrl.isNotBlank()) {
                // Keep the spotlight artwork alive while scrolling, but avoid a per-frame
                // RenderEffect blur/scale animation on low-power TV boxes. The fixed 1.02x
                // crop preserves cinematic depth; the scrim still increases when details move
                // under the fold so text remains readable.
                val alphaOverlay by animateFloatAsState(
                    if (isScrolled) 0.85f else 0.0f,
                    animationSpec = tween(180),
                    label = "spotlightScrim"
                )

                Box(modifier = Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = backdropModel,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = 1.02f
                                scaleY = 1.02f
                            }
                    )
                    if (posterOnlyArt) {
                        Box(Modifier.fillMaxSize().background(Ink.copy(alpha = 0.45f)))
                    }
                    // Darken overlay when scrolled
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = alphaOverlay)))
                }
            }
            // Full-screen trailer layer: sits exactly where the backdrop is, under the same
            // gradients, so the title, metadata and actions keep their contrast. It never takes
            // focus and is released on scroll, Back or leaving the screen.
            if (trailerVisible && trailerMounted && trailerUrl.isNotBlank()) {
                InlineFilmRoozTrailer(
                    url = trailerUrl,
                    serviceUrl = trailerServiceUrl,
                    muted = trailerMuted,
                    onReady = { trailerReady = true },
                    onFailed = { autoTrailer = false; stopTrailer() },
                    onFinished = { autoTrailer = false; stopTrailer() },
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = trailerAlpha }
                )
            }
            // Gradients
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = scrimAlpha }
                    .background(
                        // Absolute (LTR) gradient: clear over the artwork/video on the left,
                        // dark behind the RTL text block on the right.
                        Brush.horizontalGradient(
                            0f to Color.Transparent,
                            0.38f to Ink.copy(alpha = 0.25f),
                            0.62f to Ink.copy(alpha = 0.82f),
                            1f to Ink.copy(alpha = 0.95f)
                        )
                    )
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = scrimAlpha }
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.7f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.85f)
                        )
                    )
            )
            // Top scrim keeps the title and facts readable on bright art; it also softens the
            // letterbox bars some trailers carry inside the file itself.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = (0.8f + 0.2f * trailerAlpha) * (0.35f + 0.65f * scrimAlpha) }
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.75f),
                            0.3f to Color.Transparent,
                            1f to Color.Transparent
                        )
                    )
            )

            // 3. Right side: Full height portrait poster
            if (item.posterUrl.isNotBlank() && trailerAlpha < 1f) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.CenterEnd) // End in RTL = left, opposite the text block
                        .fillMaxHeight()
                        .aspectRatio(2f / 3f)
                        .graphicsLayer {
                            compositingStrategy = CompositingStrategy.Offscreen
                            alpha = 1f - trailerAlpha
                        }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0f to Color.Black,
                                    0.72f to Color.Black,
                                    1f to Color.Transparent
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        },
                    color = Color.Transparent
                ) {
                    // Fit, not Crop. Poster aspect ratios are not standard across providers:
                    // measured on live data, ParsiFlix ships 1080x1920 (0.56:1) while the
                    // international service ships roughly 2:3. Forcing either into a fixed
                    // 2:3 frame with Crop cut the top and bottom off the taller ones — the
                    // artwork arrived intact and the frame is what damaged it.
                    LargeTitlePoster(
                        thumbnailUrl = item.posterUrl,
                        detailUrl = item.detailPosterUrl,
                        pageUrl = item.contentUrl,
                        title = item.title,
                        widthPx = 720,
                        heightPx = 1080,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Scrollable Content
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize()
            ) {
                // ITEM 0: HERO SECTION (Takes full height)
                item {
                    Box(modifier = Modifier.fillParentMaxSize()) {
                        // Top bar: Back plus one glass capsule that carries every fact (score, year,
                        // runtime, genres, dub/subtitle), so the lower block is only title, a short
                        // synopsis and a single row of actions.
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(start = 34.dp, top = 34.dp, end = 72.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            FocusableCard(
                                modifier = Modifier.size(54.dp),
                                shape = RoundedCornerShape(50),
                                focusedScale = 1.08f,
                                onClick = onBack
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "بازگشت",
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            // Title leads the page; every fact sits on one quiet line right under it.
                            // Width stops short of the portrait poster on the left (about 360dp of
                            // a 960dp TV frame); long titles step down in size, then ellipsize.
                            Column(Modifier.padding(top = 2.dp)) {
                                val heroTitle = displayTitle(item.title, item.year)
                                Text(
                                    heroTitle,
                                    color = TextPrimary,
                                    fontSize = when {
                                        heroTitle.length > 30 -> 26.sp
                                        heroTitle.length > 22 -> 30.sp
                                        else -> 34.sp
                                    },
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = 40.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 470.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                HeroMetaLine(item)
                            }
                        }
                        // Cinematic hero: artwork or trailer fills the screen and one compact block
                        // sits bottom-right (reading start in RTL). Facts are carried by symbols —
                        // IMDb mark, clock, dub/subtitle icons — instead of rows of labelled chips.
                        androidx.compose.animation.AnimatedVisibility(
                            visibleState = contentVisibleState,
                            enter = fadeIn(tween(800)) + slideInHorizontally(
                                tween(800, easing = FastOutSlowInEasing),
                                initialOffsetX = { it / 10 }
                            ),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .padding(start = 72.dp, end = 72.dp, top = 42.dp, bottom = 38.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth(),
                                    horizontalAlignment = Alignment.Start
                                ) {
                                    AnimatedVisibility(
                                        visible = !immersive,
                                        enter = fadeIn(tween(250)) + expandVertically(tween(250)),
                                        exit = fadeOut(tween(400)) + shrinkVertically(tween(400))
                                    ) {
                                        Column(Modifier.fillMaxWidth()) {
                                            if (item.kind == CatalogKind.SERIES && item.episodeLabel.isNotBlank()) {
                                                Spacer(Modifier.height(12.dp))
                                                Text(
                                                    "آخرین انتشار  •  ${compactEpisodeLabel(item.episodeLabel)}",
                                                    color = Color(0xFFFFC857),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (item.resumePosition >= 60_000L) {
                                                Spacer(Modifier.height(12.dp))
                                                val hasTrustworthyProgress =
                                                    item.duration >= 5 * 60_000L &&
                                                        item.resumePosition < item.duration * 0.95f
                                                if (hasTrustworthyProgress) {
                                                    val progress = (item.resumePosition.toFloat() / item.duration.toFloat())
                                                        .coerceIn(0f, 1f)
                                                    LinearProgressIndicator(
                                                        progress = { progress },
                                                        color = CinemaRed,
                                                        trackColor = Color.White.copy(alpha = 0.18f),
                                                        modifier = Modifier
                                                            .fillMaxWidth(0.45f)
                                                            .height(5.dp)
                                                            .clip(RoundedCornerShape(50))
                                                    )
                                                    Spacer(Modifier.height(7.dp))
                                                }
                                                Text(
                                                    "ادامه از ${formatDuration(item.resumePosition)}",
                                                    color = TextSecondary,
                                                    style = MaterialTheme.typography.bodyMedium
                                                )
                                            }
                                            if (item.summary.isNotBlank()) {
                                                Spacer(Modifier.height(6.dp))
                                                Text(
                                                    item.summary,
                                                    color = TextPrimary.copy(alpha = 0.78f),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    lineHeight = 23.sp,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    // The action row may use the full block width;
                                                    // the synopsis stops short of the poster.
                                                    modifier = Modifier.fillMaxWidth(0.64f)
                                                )
                                            } else if (metadataLoading) {
                                                Spacer(Modifier.height(16.dp))
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    CircularProgressIndicator(
                                                        color = CinemaRed,
                                                        strokeWidth = 2.dp,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Spacer(Modifier.width(10.dp))
                                                    Text(
                                                        "در حال تکمیل اطلاعات…",
                                                        color = TextSecondary,
                                                        style = MaterialTheme.typography.bodyMedium
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(22.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val primaryModifier = Modifier
                                            .focusRequester(primaryFocus)
                                            .onGloballyPositioned { primaryActionReady = true }
                                        if (heroEpisodes) seriesActions?.invoke(primaryModifier) else SpotlightButton(
                                            text = primaryLabel(item),
                                            icon = {
                                                Icon(
                                                    if (item.primaryAction == SpotlightAction.SELECT_EPISODE) Icons.AutoMirrored.Filled.List else Icons.Filled.PlayArrow,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(24.dp)
                                                )
                                            },
                                            primary = true,
                                            modifier = Modifier
                                                .focusRequester(primaryFocus)
                                                .onGloballyPositioned {
                                                    primaryActionReady = true
                                                },
                                            onClick = {
                                                if (item.primaryAction == SpotlightAction.SELECT_EPISODE && showEpisodeNavigator) {
                                                    coroutineScope.launch {
                                                        listState.animateScrollToItem(1)
                                                        episodeFocusRequest += 1
                                                    }
                                                } else {
                                                    onAction(item.primaryAction)
                                                }
                                            }
                                        )
                                        // The label stays «تریلر»; only the icon reflects play/pause.
                                        if (trailerUrl.isNotBlank() && heroEpisodes) SpotlightIconButton(
                                            icon = if (trailerMounted) Icons.Filled.Pause else Icons.Filled.SmartDisplay,
                                            description = "تریلر",
                                            onClick = {
                                                autoTrailer = false
                                                if (trailerMounted) stopTrailer() else trailerMounted = true
                                            }
                                        ) else if (trailerUrl.isNotBlank()) SpotlightButton(
                                            text = "تریلر",
                                            icon = {
                                                Icon(
                                                    if (trailerMounted) Icons.Filled.Pause else Icons.Filled.SmartDisplay,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(25.dp)
                                                )
                                            },
                                            onClick = {
                                                autoTrailer = false
                                                if (trailerMounted) stopTrailer() else trailerMounted = true
                                            }
                                        )
                                        SpotlightIconButton(
                                            icon = if (isFavorite) Icons.Filled.Check else Icons.Filled.Add,
                                            description = if (isFavorite) "در لیست من" else "افزودن به لیست",
                                            onClick = onToggleFavorite
                                        )
                                        if (trailerReady) TrailerSoundButton(trailerMuted) { trailerMuted = !trailerMuted }
                                        // Source choice closes the same row, after a hairline divider.
                                        if (visibleSources(item.sourceVariants, item.contentUrl).size > 1) {
                                            Box(
                                                Modifier
                                                    .padding(horizontal = 4.dp)
                                                    .width(1.dp)
                                                    .height(28.dp)
                                                    .background(Color.White.copy(alpha = 0.22f))
                                            )
                                            SourceSelector(item, onSourceSelected)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Episodes (If Series)
                if (item.kind == CatalogKind.SERIES && showEpisodeNavigator && !heroEpisodes) {
                    item {
                        val onShowDetails: () -> Unit = {
                            coroutineScope.launch {
                                listState.animateScrollToItem(0)
                                withFrameNanos { }
                                runCatching { primaryFocus.requestFocus() }
                            }
                        }
                        if (fullScreenEpisodeContent) {
                            Box(Modifier.fillParentMaxHeight().fillMaxWidth()) {
                                episodeNavigatorContent(episodeFocusRequest, onShowDetails)
                            }
                        } else {
                        Column(
                            modifier = Modifier.fillParentMaxHeight().fillMaxWidth()
                                .padding(horizontal = 72.dp, vertical = 24.dp)
                        ) {
                            Text(
                                "قسمت‌ها",
                                color = TextPrimary,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 16.dp)
                            )
                            episodeNavigatorContent(episodeFocusRequest, onShowDetails)
                        }
                        }
                    }
                }

                // ITEM 2: Cast & Crew Avatars
                // Genre details live below the Hero so synopsis and primary action fit.
                if(item.genres.isNotEmpty()) {
                    item {
                        Column(Modifier.fillMaxWidth().padding(horizontal=72.dp,vertical=20.dp)
                            .background(Ink.copy(alpha=0.92f),RoundedCornerShape(24.dp)).padding(24.dp)) {
                            Text("ژانرها",color=TextPrimary,style=MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(12.dp))
                            FlowRow(horizontalArrangement=Arrangement.spacedBy(12.dp),
                                verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                item.genres.map { it.toPersianMetadataLabel() }.filter { it.isNotBlank() }
                                    .distinct().forEach { genre ->
                                        Text(genre,color=TextPrimary,style=MaterialTheme.typography.bodyLarge)
                                    }
                            }
                        }
                    }
                }
                if (item.cast.isNotEmpty() || item.directors.isNotEmpty()) {
                    item {
                        CastAndCrewSection(item)
                    }
                }
                
                // ITEM 3: Awards Section
                if (item.awards.isNotEmpty()) {
                    item {
                        AwardsSection(item)
                    }
                }
                
                // ITEM 4: Extra padding at bottom
                item {
                    Spacer(Modifier.height(120.dp))
                }
            }
        }
    }
}

// Do not pull a previously scrolled-away hero back into view just because
// the focused season or episode is already fully visible at a non-pivot position.
@OptIn(ExperimentalFoundationApi::class)
private object SeriesFocusScroll : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        when {
            offset < 0 && offset + size > containerSize -> 0f
            offset < 0 -> offset
            offset + size > containerSize -> offset + size - containerSize
            else -> 0f
        }
}

@Composable
private fun CastAndCrewSection(item: SpotlightItem) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 72.dp, vertical = 32.dp)
            .background(Ink.copy(alpha = 0.92f),RoundedCornerShape(24.dp))
            .padding(24.dp)
    ) {
        Text(
            "بازیگران و عوامل",
            color = TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 20.dp)
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            val allPeople = mutableListOf<Pair<PersonRef, String>>()
            item.directors.forEach { allPeople.add(it to "کارگردان") }
            item.cast.forEach { allPeople.add(it to "بازیگر") }
            
            items(allPeople.distinctBy { it.first.name },key = { it.first.name }) { (person, role) ->
                PersonAvatar(person = person, role = role, contentUrl = item.contentUrl)
            }
        }
    }
}

@Composable
private fun AwardsSection(item: SpotlightItem) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 72.dp, end = 72.dp, top = 16.dp, bottom = 32.dp)
    ) {
        Text(
            "جوایز و افتخارات",
            color = TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 20.dp)
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(item.awards) { award ->
                AwardCard(award)
            }
        }
    }
}

@Composable
private fun AwardCard(awardEvent: AwardEvent) {
    var isFocused by remember { mutableStateOf(false) }
    
    Column(
        modifier = Modifier
            .width(260.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .clip(RoundedCornerShape(16.dp))
            .background(if (isFocused) Color.White.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.05f))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.Star,
                contentDescription = null,
                tint = Color(0xFFFFD700),
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = awardEvent.event,
                color = TextPrimary,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(12.dp))
        awardEvent.awards.take(3).forEach { detail ->
            Text(
                text = "• $detail",
                color = TextSecondary,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 4.dp, start = 4.dp)
            )
        }
        if (awardEvent.awards.size > 3) {
            Text(
                text = "و ${awardEvent.awards.size - 3} مورد دیگر...",
                color = TextSecondary.copy(alpha = 0.7f),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
            )
        }
    }
}

@Composable
private fun PersonAvatar(person: PersonRef, role: String, contentUrl: String) {
    val imageModel = if (person.imageUrl.isNotBlank())
        authenticatedPosterModel(person.imageUrl, contentUrl, 192, 192) else null
    var isFocused by remember { mutableStateOf(false) }
    
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(120.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .clip(RoundedCornerShape(8.dp)) // Just for focus visual if needed, but we don't strictly need it focusable yet unless we want clickable actors
    ) {
        Box(
            modifier = Modifier
                .size(100.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center
        ) {
            if (imageModel != null) {
                coil.compose.SubcomposeAsyncImage(
                    model = imageModel,
                    contentDescription = person.name,
                    contentScale = ContentScale.Crop,
                    loading = {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(person.name.trim().take(1), color = TextPrimary, fontSize = 40.sp)
                        }
                    },
                    error = {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(person.name.trim().take(1), color = TextPrimary, fontSize = 40.sp)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Fallback Initials
                val initial = person.name.trim().take(1)
                Text(
                    text = initial,
                    color = TextPrimary,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = person.name,
            color = TextPrimary,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Text(
            text = role,
            color = TextSecondary,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
/**
 * One quiet line of facts, symbols first: IMDb mark + score, year, clock + runtime,
 * at most two genres, then dub / subtitle icons. Country and spoken language are left out.
 */
@Composable
private fun HeroMetaLine(item: SpotlightItem) {
    val year = displayReleaseYear(item)
    val genres = item.genres.map { it.toPersianMetadataLabel() }.filter { it.isNotBlank() }.distinct().take(2)
    val metaColor = TextPrimary.copy(alpha = 0.78f)
    val metaStyle = MaterialTheme.typography.bodyMedium
    val separator = @Composable {
        Text("·", color = TextSecondary.copy(alpha = 0.6f), style = metaStyle, fontWeight = FontWeight.Bold)
    }
    // One quiet line, symbols first: IMDb mark + score · year · clock + runtime · genres,
    // then dub/subtitle marks. Country and spoken language are intentionally left out.
    // The line never wraps: badges and numbers keep their size, only the genres shrink
    // (ellipsis) when space runs out next to the poster.
    Row(
        modifier = Modifier.widthIn(max = 560.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        var first = true
        val next = @Composable { if (!first) separator(); first = false }
        item.rating.takeIf { it.isNotBlank() }?.let { rating ->
            next()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (item.isIranianTitle()) {
                    Icon(Icons.Filled.Star, contentDescription = null, tint = Color(0xFFF5C518), modifier = Modifier.size(16.dp))
                } else {
                    Text(
                        "IMDb",
                        color = Color.Black,
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFFF5C518))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
                Text(rating.toLatinNumberDigits(), color = TextPrimary, style = metaStyle, fontWeight = FontWeight.Bold)
            }
        }
        if (year.isNotBlank()) {
            next()
            Text(year, color = metaColor, style = metaStyle, maxLines = 1, softWrap = false)
        }
        item.runtime.takeIf { it.isNotBlank() }?.let { runtime ->
            next()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Filled.Schedule, contentDescription = "مدت", tint = metaColor, modifier = Modifier.size(14.dp))
                Text(runtime, color = metaColor, style = metaStyle, maxLines = 1, softWrap = false)
            }
        }
        if (genres.isNotEmpty()) {
            next()
            Text(
                genres.joinToString("، "),
                color = metaColor,
                style = metaStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
        if (item.hasPersianDub) HeroLanguageBadge(Icons.Filled.RecordVoiceOver, "دوبله", Color(0xFF147A4A))
        if (item.hasPersianSubtitle) HeroLanguageBadge(Icons.Filled.ClosedCaption, "زیرنویس", Color(0xFF255A83))
    }
}

@Composable
private fun HeroLanguageBadge(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.85f))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
        Text(label, color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
    }
}

/** Round, icon-only secondary action (e.g. add to list); the description is read by TalkBack. */
@Composable
private fun SpotlightIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit
) {
    FocusableCard(
        modifier = Modifier.size(50.dp),
        shape = RoundedCornerShape(50),
        focusedScale = 1.08f,
        onClick = onClick
    ) { focused ->
        Box(
            Modifier
                .fillMaxSize()
                .background(if (focused) Color.White else Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
                .border(BorderStroke(1.dp, Color.White.copy(alpha = if (focused) 0f else 0.18f)), RoundedCornerShape(50)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = description, tint = if (focused) Ink else Color.White, modifier = Modifier.size(24.dp))
        }
    }
}

private fun String.toLatinNumberDigits(): String = map { character ->
    when (character) {
        in '۰'..'۹' -> ('0'.code + character.code - '۰'.code).toChar()
        in '٠'..'٩' -> ('0'.code + character.code - '٠'.code).toChar()
        else -> character
    }
}.joinToString("")

@Composable
internal fun SpotlightButton(
    text: String,
    icon: @Composable () -> Unit,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val pill = RoundedCornerShape(50)
    FocusableCard(
        modifier = modifier.height(50.dp),
        shape = pill,
        focusedScale = 1.05f,
        onClick = onClick
    ) { focused ->
        val content = when {
            primary -> Color.White
            focused -> Ink
            else -> Color.White
        }
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .background(
                    when {
                        primary && focused -> Color(0xFFFF2736)
                        primary -> CinemaRed
                        focused -> Color.White
                        else -> Color.White.copy(alpha = 0.12f)
                    },
                    pill
                )
                .border(BorderStroke(1.dp, Color.White.copy(alpha = if (primary || focused) 0f else 0.18f)), pill)
                .padding(horizontal = 22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides content) {
                icon()
                Spacer(Modifier.width(10.dp))
                Text(
                    text,
                    color = content,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (trailing != null) {
                    Spacer(Modifier.width(6.dp))
                    trailing()
                }
            }
        }
    }
}

/**
 * Compact TV-first source choice; it appears only for a verified canonical duplicate.
 * One pill at the end of the action row names the current provider; each press moves to the
 * next one. A row of one pill per provider did not fit beside Watch/Trailer/List/Sound and
 * the last provider was squeezed into a vertical strip.
 */
@Composable
private fun SourceSelector(
    item: SpotlightItem,
    onSourceSelected: (SourceVariant) -> Unit
) {
    val sources = visibleSources(item.sourceVariants, item.contentUrl)
    if (sources.isEmpty()) return
    val current = sources.indexOfFirst {
        ContentMetadataPolicy.isSameTopLevelPage(item.contentUrl, it.item.contentUrl)
    }.coerceAtLeast(0)
    val source = sources[current]
    val pill = RoundedCornerShape(50)
    FocusableCard(
        modifier = Modifier.height(50.dp),
        shape = pill,
        focusedScale = 1.05f,
        onClick = { onSourceSelected(sources[(current + 1) % sources.size]) }
    ) { focused ->
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .background(if (focused) Color.White else Color.White.copy(alpha = 0.12f), pill)
                .border(BorderStroke(1.dp, Color.White.copy(alpha = if (focused) 0f else 0.18f)), pill)
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.Filled.SwapHoriz,
                contentDescription = "تغییر منبع",
                tint = if (focused) Ink else TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                source.providerName.ifBlank { source.providerId },
                color = if (focused) Ink else Color.White,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

private fun primaryLabel(item: SpotlightItem): String = when (item.primaryAction) {
    SpotlightAction.CONTINUE -> "ادامه تماشا"
    SpotlightAction.SELECT_EPISODE -> "انتخاب قسمت"
    SpotlightAction.LATEST_EPISODE -> "پخش آخرین قسمت"
    SpotlightAction.WATCH -> "تماشا"
}

private fun formatDuration(milliseconds: Long): String {
    val totalSeconds = milliseconds / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    return if (hours > 0L) {
        "${hours}:${minutes.toString().padStart(2, '0')}"
    } else {
        "${minutes}:${(totalSeconds % 60L).toString().padStart(2, '0')}"
    }
}
