package com.amin.tvos.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.unit.Dp
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.vector.ImageVector
import com.amin.tvos.ui.components.rememberArtworkAccent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.focusable
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.ui.layout.onSizeChanged
import coil.compose.AsyncImage
import com.amin.tvos.AminTvApp
import com.amin.tvos.data.FilmRoozPromo
import com.amin.tvos.data.FilmRoozTrailerLookup
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.Episode
import com.amin.tvos.data.model.Season
import com.amin.tvos.data.model.SeriesEdition
import com.amin.tvos.data.model.SpotlightItem
import com.amin.tvos.ui.components.FocusableCard
import com.amin.tvos.ui.components.artworkDrift
import com.amin.tvos.ui.components.authenticatedPosterModel
import com.amin.tvos.ui.components.rememberArtworkDrift
import com.amin.tvos.ui.metadata.toPersianMetadataLabel
import com.amin.tvos.ui.spotlight.EpisodeLoader
import com.amin.tvos.ui.spotlight.SeriesHeroActions
import com.amin.tvos.ui.spotlight.SpotlightButton
import com.amin.tvos.ui.spotlight.persianDigits
import com.amin.tvos.ui.theme.AminShapes
import com.amin.tvos.ui.theme.CinemaRed
import kotlinx.coroutines.delay

/** One showcase moment: a world pick, or the newest episode of an Iranian series. */
internal data class ShowcaseSlide(
    val id: String,
    val eyebrow: String,
    val item: SpotlightItem,
    /** Set on an episode slide; its main button plays exactly this episode. */
    val newEpisode: com.amin.tvos.data.NewEpisode? = null
)

/**
 * The editorial picks as the first screen of Home: picture and trailer fill the whole screen,
 * uncropped, like a background. The top bar and [foot] (the «دم دستت» row, drawn by Home over
 * the dark lower part) lie on it; text and buttons stand above the row on the reading side.
 *
 * Slides change with a slow zoom-and-fade, a soft light sweep across the frame, and the text
 * arriving line by line. World picks play their FilmRooz trailer (muted) after a short look
 * at the picture and move on when it ends; others move on after [SLIDE_MS].
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun HomeShowcase(
    slides: List<ShowcaseSlide>,
    trailerServiceUrl: String,
    /** Visible on screen and Home is resumed: timers, trailers and loaders run only then. */
    active: Boolean,
    onDetails: (SpotlightItem) -> Unit,
    onPlayMovie: (SpotlightItem) -> Unit,
    onPlayEpisode: (SpotlightItem, Episode, Season, SeriesEdition) -> Unit,
    onOpenEpisodes: (SpotlightItem) -> Unit,
    onPlayNewEpisode: (com.amin.tvos.data.NewEpisode) -> Unit,
    onSlideChanged: (SpotlightItem) -> Unit,
    onFocused: () -> Unit,
    /** Room at the bottom kept free for the row lying over the picture. */
    foot: Dp,
    /** The viewer is in that row: the slide holds, darker and silent. */
    dimmed: Boolean,
    /** Focus target that hands on to the main button, for coming up from the row. */
    entry: FocusRequester,
    modifier: Modifier = Modifier
) {
    if (slides.isEmpty()) return
    val context = LocalContext.current
    val motion = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    var index by remember(slides.map { it.id }) { mutableIntStateOf(0) }
    val slide = slides[index.coerceIn(0, slides.lastIndex)]
    val item = slide.item
    val slideChanged by rememberUpdatedState(onSlideChanged)
    LaunchedEffect(slide.id) { slideChanged(item) }

    var focusInside by remember { mutableStateOf(false) }

    var entries by remember { mutableStateOf(0) }
    val focusLostAt = remember { LostAt() }
    val wholeFrame = remember { WholeFrameResponder() }
    // A key press inside the frame restarts the slide clock, so it never moves under the viewer.
    var interaction by remember { mutableIntStateOf(0) }
    // Home puts the remote on the main button by itself when it opens; the slideshow keeps
    // running until the viewer really uses it.
    val held = focusInside && interaction > 0
    fun step(n: Int) { index = (index + n + slides.size) % slides.size }
    fun go(n: Int) { step(n); interaction++ }

    // FilmRooz title page read: trailer surface and the site's landscape still.
    val promos = remember { mutableStateMapOf<String, FilmRoozPromo>() }
    val trailerPage = remember(item) { filmRoozPage(item) }
    LaunchedEffect(trailerPage, active) {
        if (active && trailerPage.isNotBlank() && trailerPage !in promos) {
            delay(250)
            promos[trailerPage] = FilmRoozTrailerLookup.find(trailerPage, trailerServiceUrl)
        }
    }
    val promo = promos[trailerPage] ?: FilmRoozPromo()
    val trailerUrl = item.trailerPageUrl.ifBlank { promo.trailer }
    val art = item.backdropUrl.ifBlank { promo.backdrop }.ifBlank { item.posterUrl }

    var playTrailer by remember(slide.id) { mutableStateOf(false) }
    var trailerReady by remember(slide.id) { mutableStateOf(false) }
    var trailerDone by remember(slide.id) { mutableStateOf(false) }
    var muted by remember(slide.id) { mutableStateOf(true) }
    // The synopsis is read first, then leaves the picture to the trailer.
    var quiet by remember(slide.id) { mutableStateOf(false) }
    LaunchedEffect(trailerReady) { if (trailerReady) { delay(SYNOPSIS_MS); quiet = true } else quiet = false }
    val trailerAlpha by animateFloatAsState(if (trailerReady) 1f else 0f, tween(700), label = "showcaseTrailer")
    LaunchedEffect(slide.id, active, trailerUrl) {
        if (!active) { playTrailer = false; trailerReady = false; return@LaunchedEffect }
        if (motion && trailerUrl.isNotBlank() && !trailerDone) { delay(TRAILER_DELAY_MS); playTrailer = true }
    }

    // Slide clock: a running fill on the active dot. It waits while a trailer plays.
    val clock = remember { Animatable(0f) }
    // While the viewer is inside the frame the slide holds still: buttons never change under them.
    LaunchedEffect(slide.id, active, interaction, trailerReady, trailerDone, playTrailer, held, dimmed) {
        clock.snapTo(0f)
        if (!active || slides.size < 2 || held || dimmed) return@LaunchedEffect
        if (playTrailer && !trailerDone) return@LaunchedEffect
        clock.animateTo(1f, tween(if (trailerDone) 1_200 else SLIDE_MS, easing = LinearEasing))
        step(+1)
    }

    // Season and episode lists load only for a series the viewer stays on inside the frame.
    val editions = remember { mutableStateMapOf<String, List<SeriesEdition>>() }
    var loadingEpisodes by remember(slide.id) { mutableStateOf(false) }
    var episodesFailed by remember(slide.id) { mutableStateOf(false) }
    // An episode slide already knows what it plays, so no list is loaded for it.
    val nativeEpisodes = slide.newEpisode == null && item.kind == CatalogKind.SERIES && item.serviceId in NATIVE_EPISODES
    val activity = context as? ComponentActivity
    var wantEpisodes by remember(slide.id) { mutableStateOf(false) }
    LaunchedEffect(slide.id, held, active, wantEpisodes) {
        if (activity == null || !nativeEpisodes || !active || item.contentUrl in editions) return@LaunchedEffect
        if (!wantEpisodes) { if (!held) return@LaunchedEffect; delay(900) }
        loadingEpisodes = true
        val loader = EpisodeLoader(activity, activity.application as AminTvApp,
            onLoaded = { list -> editions[item.contentUrl] = list; loadingEpisodes = false },
            onFailed = { loadingEpisodes = false; episodesFailed = true }
        ).also { it.load(item) }
        try { kotlinx.coroutines.awaitCancellation() } finally {
            loader.destroy()
            if (item.contentUrl !in editions) loadingEpisodes = false
        }
    }
    // The primary button changes shape as episodes load; focus follows it.
    val primaryFocus = remember { FocusRequester() }
    var primaryHadFocus by remember { mutableStateOf(false) }
    val episodePhase = when {
        item.contentUrl in editions -> 2
        loadingEpisodes -> 1
        episodesFailed -> 3
        else -> 0
    }
    LaunchedEffect(episodePhase) {
        if (primaryHadFocus) { delay(32); runCatching { primaryFocus.requestFocus() } }
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val focusManager = LocalFocusManager.current
    // Coming in from the menu above or the rows below always lands on the main action.
    LaunchedEffect(entries) { if (entries > 0) { delay(16); runCatching { primaryFocus.requestFocus() } } }
    // Explicit left/right order. The trailer's web view lies behind the buttons, and the
    // geometric D-pad search would otherwise pick it as the "nearest" thing to the right.
    val slotFocus = remember { List(SLOT_COUNT) { FocusRequester() } }
    var focusedSlot by remember { mutableStateOf(-1) }
    fun slot(i: Int) = Modifier.focusRequester(slotFocus[i]).onFocusChanged {
        if (it.hasFocus) focusedSlot = i else if (focusedSlot == i) focusedSlot = -1
    }
    val primaryModifier = Modifier.focusRequester(primaryFocus)
        .onFocusChanged {
            if (it.hasFocus) { primaryHadFocus = true; focusedSlot = SLOT_PRIMARY }
            else if (focusedSlot == SLOT_PRIMARY) focusedSlot = -1
        }
    val otherModifier = Modifier.onFocusChanged { if (it.isFocused) primaryHadFocus = false }

    val drift = rememberArtworkDrift(active && motion && !trailerReady && !held && !dimmed, periodMs = 14_000)
    val reveal = remember { Animatable(1f) }
    LaunchedEffect(slide.id) {
        if (motion) { reveal.snapTo(0f); reveal.animateTo(1f, tween(1_250, easing = LinearEasing)) }
    }
    // The page's own colour of this picture, spread softly behind the reading side.
    val accent = rememberArtworkAccent(art, item.contentUrl, Color(0xFF1B2140))
    val glow by animateColorAsState(accent, tween(1_200), label = "showcaseGlow")

    Box(
        modifier
            .fillMaxSize()
            // Its own solid ground, so nothing behind the list can show through a fade.
            .background(PAGE)
            // A focused button asks the list to scroll it into view, which nudged the frame
            // up and cut off its top. Any such request is answered with the whole frame.
            .bringIntoViewResponder(wholeFrame)
            .onSizeChanged { wholeFrame.size = it }
            .onFocusChanged {
                // Moving between two buttons briefly clears focus before granting it; only a
                // real arrival from outside (after a gap) counts as entering the slideshow.
                val now = android.os.SystemClock.uptimeMillis()
                if (it.hasFocus) {
                    if (!focusInside && now - focusLostAt.value > 120L) { entries++; onFocused() }
                    focusInside = true
                } else {
                    focusLostAt.value = now
                    focusInside = false
                }
            }
            .onPreviewKeyEvent { e ->
                interaction++
                // Left/right are moved here and always consumed: when the buttons run out,
                // the view system's fallback would otherwise hand focus to the trailer's web
                // view. At the edges, left/right turns the slide instead.
                val horizontal = e.key == Key.DirectionRight || e.key == Key.DirectionLeft
                if (!horizontal) return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyDown) {
                    // "forward" follows reading order: slot order runs first arrow, actions, last arrow.
                    val forward = (e.key == Key.DirectionRight) != rtl
                    val dir = if (e.key == Key.DirectionRight) FocusDirection.Right else FocusDirection.Left
                    val from = focusedSlot
                    // Inside the two-part episode control, let it move between its own parts.
                    val movedWithin = from == SLOT_PRIMARY && nativeEpisodes && episodePhase == 2 &&
                        focusManager.moveFocus(dir) && focusedSlot == SLOT_PRIMARY
                    if (!movedWithin) {
                        val present = buildList {
                            add(SLOT_FIRST_ARROW); add(SLOT_PRIMARY)
                            if (trailerUrl.isNotBlank()) add(SLOT_TRAILER)
                            if (trailerReady) add(SLOT_MUTE)
                            add(SLOT_INFO); add(SLOT_LAST_ARROW)
                        }
                        val at = present.indexOf(from)
                        val next = if (at < 0) null else present.getOrNull(if (forward) at + 1 else at - 1)
                        when {
                            next == SLOT_PRIMARY -> runCatching { primaryFocus.requestFocus() }
                            next != null -> runCatching { slotFocus[next].requestFocus() }
                            // Past the arrows the slide itself turns.
                            else -> go(if (forward) +1 else -1)
                        }
                    }
                }
                true
            }
    ) {
        // Poster-only art fills the far side in the picture's own colour; wide art fills it all.
        val wide = item.backdropUrl.isNotBlank() || promo.backdrop.isNotBlank()
        if (!wide) Box(Modifier.fillMaxSize().drawBehind {
            val centre = Offset(if (rtl) size.width * 0.28f else size.width * 0.72f, size.height * 0.42f)
            drawRect(Brush.radialGradient(
                listOf(glow.copy(alpha = 0.55f), glow.copy(alpha = 0.18f), Color.Transparent),
                center = centre, radius = size.width * 0.62f
            ))
        })
        Box(
            Modifier.align(Alignment.CenterEnd).fillMaxWidth(if (wide) 1f else ART_WIDTH).fillMaxHeight()
                // The picture leaves completely as the trailer arrives; none of it stays behind.
                .graphicsLayer {
                    alpha = 1f - trailerAlpha
                    if (!wide) compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    if (!wide) drawRect(
                        Brush.horizontalGradient(
                            if (rtl) listOf(Color.Black, Color.Black, Color.Transparent)
                            else listOf(Color.Transparent, Color.Black, Color.Black),
                            startX = 0f, endX = size.width
                        ), blendMode = BlendMode.DstIn
                    )
                }
        ) {
            // The next picture grows in from a slow zoom while the old one recedes.
            AnimatedContent(
                targetState = slide,
                transitionSpec = {
                    (fadeIn(tween(1_000, easing = FastOutSlowInEasing)) +
                        scaleIn(tween(1_600, easing = FastOutSlowInEasing), initialScale = 1.12f)) togetherWith
                        (fadeOut(tween(800)) + scaleOut(tween(1_000), targetScale = 0.97f))
                },
                contentKey = { it.id },
                label = "showcasePicture",
                modifier = Modifier.fillMaxSize()
            ) { shown ->
                val shownArt = if (shown.id == slide.id) art
                    else shown.item.backdropUrl.ifBlank { shown.item.posterUrl }
                AsyncImage(
                    model = authenticatedPosterModel(shownArt, shown.item.contentUrl, 1280, 720),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        if (shown.id == slide.id) artworkDrift(drift.value, base = 1.03f, zoom = 0.05f, pan = 0.012f)
                    }
                )
            }
        }
        // Trailer layer: the whole 16:9 screen, nothing cut off. Spanning everything also keeps
        // the D-pad search from seeing the web view as a neighbour of a button.
        if (active && playTrailer && trailerUrl.isNotBlank()) BoxWithConstraints(
            Modifier.fillMaxSize().clipToBounds().graphicsLayer { alpha = trailerAlpha }
        ) {
            InlineFilmRoozTrailer(
                url = trailerUrl,
                serviceUrl = trailerServiceUrl,
                muted = muted || dimmed,
                onReady = { trailerReady = true },
                onFailed = { playTrailer = false; trailerReady = false; trailerDone = true },
                onFinished = { trailerReady = false; trailerDone = true; playTrailer = false },
                modifier = Modifier.align(Alignment.Center)
                    .focusProperties { canFocus = false }
                    .requiredSize(maxWidth, maxOf(maxHeight, maxWidth * 9f / 16f))
            )
        }
        // Shade for reading: under the top bar, behind the text, and under the row at the foot.
        val shade by animateFloatAsState(if (dimmed) 0.55f else 0f, tween(350), label = "showcaseShade")
        Box(Modifier.fillMaxSize().drawBehind {
            drawRect(Brush.verticalGradient(0f to PAGE.copy(alpha = 0.72f), 0.2f to Color.Transparent))
            val side = listOf(PAGE.copy(alpha = 0.8f), PAGE.copy(alpha = 0.45f), Color.Transparent)
            drawRect(if (rtl) Brush.horizontalGradient(side.reversed(), startX = size.width * 0.4f, endX = size.width)
                else Brush.horizontalGradient(side, startX = 0f, endX = size.width * 0.6f))
            val footPart = 1f - foot.toPx() / size.height
            drawRect(Brush.verticalGradient(
                (footPart - 0.22f) to Color.Transparent, footPart to PAGE.copy(alpha = 0.62f), 1f to PAGE.copy(alpha = 0.96f)))
            if (shade > 0f) drawRect(PAGE.copy(alpha = shade))
        })
        // Entry guard: a full-frame, invisible target that the D-pad finds first when coming
        // up from the rows, and that hands focus straight to the main action.
        Box(
            // It ends above the row, or the D-pad would not count it as lying above a card there.
            Modifier.matchParentSize().padding(bottom = foot)
                .focusRequester(entry)
                .focusProperties { canFocus = !focusInside }
                .onFocusChanged { if (it.isFocused) runCatching { primaryFocus.requestFocus() } }
                .focusable()
        )
        // Text and actions, arriving line by line from the reading side.
        val fromSide = if (rtl) 1f else -1f
        fun Modifier.arrive(step: Int) = graphicsLayer {
            val p = ((reveal.value - step * 0.11f) / 0.5f).coerceIn(0f, 1f)
            val eased = 1f - (1f - p) * (1f - p) * (1f - p)
            alpha = eased
            translationX = (1f - eased) * 40.dp.toPx() * fromSide
        }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth(0.52f).padding(start = 56.dp, end = 8.dp, bottom = foot + 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.arrive(0), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(slide.eyebrow, color = Color.White.copy(alpha = 0.78f), style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium)
                if (item.hasPersianDub) Text("● دوبله فارسی", color = Color(0xFF3DDC97), fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            Text(item.title, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black,
                    textDirection = TextDirection.Content, fontSize = 38.sp, lineHeight = 44.sp),
                modifier = Modifier.arrive(1))
            Text(metaLine(item), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.arrive(2))
            // The synopsis makes way for the trailer; the name and the buttons stay.
            AnimatedVisibility(item.summary.isNotBlank() && !quiet,
                enter = fadeIn(tween(400)) + expandVertically(tween(400)),
                exit = fadeOut(tween(600)) + shrinkVertically(tween(700))) {
                Text(
                    item.summary, color = Color.White.copy(alpha = 0.86f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    modifier = Modifier.arrive(3)
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(Modifier.arrive(4), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (nativeEpisodes && episodePhase != 0) SeriesHeroActions(
                    contentKey = item.contentUrl,
                    editions = editions[item.contentUrl].orEmpty(),
                    isLoading = episodePhase == 1,
                    hasFailed = episodesFailed,
                    modifier = primaryModifier,
                    openOnLoad = false,
                    onPlay = { episode, season, edition -> onPlayEpisode(item, episode, season, edition) },
                    onUnavailable = { onOpenEpisodes(item) },
                    onRetry = { episodesFailed = false; editions.remove(item.contentUrl) },
                    failureLabel = "انتخاب قسمت"
                ) else SpotlightButton(
                    text = slide.newEpisode?.let { "پخش " + it.label.persianDigits() }
                        ?: if (item.kind == CatalogKind.SERIES) "انتخاب قسمت" else "تماشا",
                    icon = { Icon(if (item.kind == CatalogKind.SERIES && slide.newEpisode == null) Icons.AutoMirrored.Filled.List else Icons.Filled.PlayArrow,
                        contentDescription = null, modifier = Modifier.size(24.dp)) },
                    primary = true,
                    modifier = primaryModifier,
                    onClick = {
                        when {
                            slide.newEpisode != null -> onPlayNewEpisode(slide.newEpisode)
                            item.kind != CatalogKind.SERIES -> onPlayMovie(item)
                            nativeEpisodes -> wantEpisodes = true
                            else -> onOpenEpisodes(item)
                        }
                    }
                )
                if (trailerUrl.isNotBlank()) RoundAction(
                    if (playTrailer) Icons.Filled.Pause else Icons.Filled.SmartDisplay,
                    if (playTrailer) "توقف تریلر" else "تریلر", otherModifier.then(slot(SLOT_TRAILER))
                ) {
                    if (playTrailer) { playTrailer = false; trailerReady = false; trailerDone = true }
                    else { trailerDone = false; playTrailer = true }
                }
                if (trailerReady) RoundAction(
                    if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    if (muted) "روشن کردن صدای تریلر" else "قطع صدای تریلر", otherModifier.then(slot(SLOT_MUTE))
                ) { muted = !muted }
                RoundAction(Icons.Outlined.Info, "اطلاعات", otherModifier.then(slot(SLOT_INFO))) { onDetails(item) }
            }
        }

        // Quiet arrows at the two edges of the screen, and the dots centred below. Arrows are
        // only reachable from inside, so coming in from above or below lands on the actions.
        val arrowFocus = otherModifier.focusProperties { canFocus = focusInside }
        ShowcaseArrow(Icons.Filled.ChevronLeft, if (rtl) "بعدی" else "قبلی", arrowFocus.then(slot(if (rtl) SLOT_LAST_ARROW else SLOT_FIRST_ARROW)),
            Modifier.align(Alignment.CenterStart).padding(top = 96.dp, bottom = foot)) { go(if (rtl) +1 else -1) }
        ShowcaseArrow(Icons.Filled.ChevronRight, if (rtl) "قبلی" else "بعدی", arrowFocus.then(slot(if (rtl) SLOT_FIRST_ARROW else SLOT_LAST_ARROW)),
            Modifier.align(Alignment.CenterEnd).padding(top = 96.dp, bottom = foot)) { go(if (rtl) -1 else +1) }
        Row(
            Modifier.align(Alignment.BottomEnd).padding(end = 60.dp, bottom = foot + 32.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            slides.forEachIndexed { i, _ ->
                val current = i == index
                val width by animateFloatAsState(if (current) 24f else 7f, tween(420, easing = FastOutSlowInEasing), label = "dot")
                Box(Modifier.width(width.dp).height(7.dp).clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = if (current) 0.3f else 0.35f))) {
                    if (current) Box(Modifier.fillMaxSize().drawBehind {
                        val fraction = if (playTrailer && !trailerDone || held || dimmed) 1f
                            else clock.value.coerceIn(0.05f, 1f)
                        val w = size.width * fraction
                        drawRect(Color.White, androidx.compose.ui.geometry.Offset(
                            if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) size.width - w else 0f, 0f
                        ), size.copy(width = w))
                    })
                }
            }
        }
    }
}

/** Prime-style round secondary action: icon only, glassy, white when focused. */
@Composable
private fun RoundAction(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.1f else 1f, tween(160), label = "roundScale")
    androidx.compose.material3.IconButton(
        onClick = onClick,
        modifier = modifier.size(52.dp).graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { focused = it.isFocused }
            .clip(CircleShape)
            .background(if (focused) Color.White else Color(0x8C3A3F52))
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Icon(icon, contentDescription = label, tint = if (focused) Color(0xFF14161E) else Color.White, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun ShowcaseArrow(icon: ImageVector, label: String, focus: Modifier, place: Modifier, onClick: () -> Unit) {
    // A full-height strip: left/right from any action reaches it, and comes straight back.
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(180), label = "arrowFocus")
    Box(
        place.fillMaxHeight().width(60.dp)
            .then(focus)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(46.dp).graphicsLayer { scaleX = 1f + 0.12f * lit; scaleY = 1f + 0.12f * lit }
                .clip(CircleShape).background(Color.White.copy(alpha = lit)),
            contentAlignment = Alignment.Center
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(34.dp),
                    tint = androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.75f), Color(0xFF14161E), lit))
            }
        }
    }
}

private fun metaLine(item: SpotlightItem) = listOf(
    if (item.kind == CatalogKind.SERIES) "سریال" else "فیلم",
    item.year,
    item.episodeLabel.ifBlank { item.runtime },
    item.rating.takeIf { it.isNotBlank() }?.let { "IMDb $it" }.orEmpty(),
    item.genres.firstOrNull()?.toPersianMetadataLabel().orEmpty()
).filter { it.isNotBlank() }.joinToString("  •  ")

/** Trailers live on FilmRooz even when the title plays from another source. */
private fun filmRoozPage(item: SpotlightItem): String =
    if (item.serviceId == "filmrooz") item.contentUrl
    else (item.sourceVariants.firstOrNull { it.providerId == "filmrooz" && it.item.kind == item.kind }
        ?: item.sourceVariants.firstOrNull { it.providerId == "filmrooz" })?.item?.contentUrl.orEmpty()

private const val SYNOPSIS_MS = 3_500L
private const val ART_WIDTH = 0.76f
private const val SLOT_FIRST_ARROW = 0
private const val SLOT_PRIMARY = 1
private const val SLOT_TRAILER = 2
private const val SLOT_MUTE = 3
private const val SLOT_INFO = 4
private const val SLOT_LAST_ARROW = 5
private const val SLOT_COUNT = 6
private val PAGE = Color(0xFF0B0D14)
private const val SLIDE_MS = 9_000
private const val TRAILER_DELAY_MS = 2_600L
private val NATIVE_EPISODES = setOf("parsiflix", "farsiland", "filmrooz", "mymoviz")

/** Plain holder: written from focus callbacks, never read during composition. */
private class LostAt { var value: Long = 0L }

/** Answers every bring-into-view request from inside the slideshow with the whole frame. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal class WholeFrameResponder : androidx.compose.foundation.relocation.BringIntoViewResponder {
    var size: androidx.compose.ui.unit.IntSize = androidx.compose.ui.unit.IntSize.Zero
    override fun calculateRectForParent(localRect: androidx.compose.ui.geometry.Rect) =
        if (size == androidx.compose.ui.unit.IntSize.Zero) localRect
        else androidx.compose.ui.geometry.Rect(0f, 0f, size.width.toFloat(), size.height.toFloat())
    override suspend fun bringChildIntoView(localRect: () -> androidx.compose.ui.geometry.Rect?) = Unit
}
