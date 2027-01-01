package com.amin.tvos.ui.search

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.text.style.TextOverflow
import com.amin.tvos.data.Shelf
import com.amin.tvos.data.ShelfData
import com.amin.tvos.data.ShelfTitle
import com.amin.tvos.data.model.CatalogItem
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.amin.tvos.AminTvApp
import com.amin.tvos.MainActivity
import com.amin.tvos.browser.SiteSearchEngine
import com.amin.tvos.data.CanonicalLibrary
import com.amin.tvos.data.CanonicalText
import com.amin.tvos.data.ContentMetadataPolicy
import com.amin.tvos.data.model.CanonicalMedia
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.SearchGroup
import com.amin.tvos.data.model.SearchResult
import com.amin.tvos.data.model.SpotlightItem
import com.amin.tvos.data.model.defaultSpotlightAction
import com.amin.tvos.ui.components.FocusableCard
import com.amin.tvos.ui.components.RailNavigationControls
import com.amin.tvos.ui.components.CatalogCard
import com.amin.tvos.ui.theme.AminTvTheme
import com.amin.tvos.ui.theme.CinemaRed
import com.amin.tvos.ui.theme.Ink
import com.amin.tvos.ui.theme.SurfaceDark
import com.amin.tvos.ui.theme.TextPrimary
import com.amin.tvos.ui.theme.TextSecondary
import com.amin.tvos.ui.spotlight.SpotlightActivity
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.focusRequester
import com.amin.tvos.data.CrossNameSearch
import com.amin.tvos.data.LiveSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.amin.tvos.ui.theme.AminShapes

/**
 * Unified search across the user's own services.
 *
 * One query is sent to each website's own search, then verified duplicates are collapsed into
 * one canonical card. Every provider page remains available from Spotlight as a source choice.
 */
class SearchActivity : ComponentActivity() {

    private var query by mutableStateOf("")
    private var persianLayout by mutableStateOf(true)
    /** The query last sent to the sites' own search; their answers must belong to it. */
    private var remoteQuery by mutableStateOf("")
    private var groups by mutableStateOf(
        SEARCH_SERVICE_IDS.associateWith(::SearchGroup)
    )

    private lateinit var root: FrameLayout
    /** Created by the first search. Opening the page and typing need no browser at all. */
    private val engines = mutableMapOf<String, SiteSearchEngine>()
    private var searchJob: Job? = null
    /** English names still to ask FilmRooz for this query (see [CrossNameSearch]). */
    private var namesToAsk: List<String>? = null
    private var askingName = ""
    private val app get() = application as AminTvApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hideSystemUi()

        if (savedInstanceState == null) intent.getStringExtra(EXTRA_QUERY)?.take(60)?.let {
            query = it
            persianLayout = isPersian(it)
        }
        root = FrameLayout(this)

        val compose = ComposeView(this).apply {
            setContent {
                AminTvTheme {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = Ink,
                        contentColor = TextPrimary
                    ) { SearchScreen() }
                }
            }
        }
        root.addView(
            compose,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        setContentView(root)

        // Search may be restored by Android as the root of its task after process reclaim.
        // In that case a plain finish() returns to the TV launcher. Both remote Back and the
        // visible button therefore use the same guaranteed Home fallback.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            // Opened from a person's page, Back returns there.
            override fun handleOnBackPressed() = if (intent.hasExtra(EXTRA_QUERY)) finish() else returnToHome()
        })

        lifecycleScope.launch {
            app.shelfRepository.load()
            app.servicesRepository.load()
            app.catalogRepository.load()
        }
    }

    /** Each service gets its own engine so a slow site never delays the others. */
    private fun engineFor(serviceId: String): SiteSearchEngine = engines.getOrPut(serviceId) {
        SiteSearchEngine(
            context = this,
            onResults = { id, results -> runOnUiThread { applyResults(id, results) } },
            onFailure = { id, reason -> runOnUiThread { applyFailure(id, reason) } }
        ).also { engine ->
            // Index 0 keeps the hidden page behind the Compose screen, as before.
            root.addView(engine.view, 0, FrameLayout.LayoutParams(2, 2))
        }
    }

    private fun returnToHome() {
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        )
        finish()
    }

    private fun applyResults(serviceId: String, results: List<SearchResult>) {
        if (serviceId == INTERNATIONAL_ID && askingName.isNotEmpty()) {
            if (engines[serviceId]?.currentQuery != askingName) return
            val found = CrossNameSearch.confirmed(results, groups[MYMOVIZ_ID]?.results.orEmpty())
            val before = groups[serviceId] ?: SearchGroup(serviceId)
            groups = groups + (serviceId to before.copy(
                results = found + before.results, loading = false))
            askNextName()
            return
        }
        // A site may still answer an older query after the user typed on; drop that answer.
        if (engines[serviceId]?.currentQuery != remoteQuery) return
        val combined = if (serviceId == "farsiland") {
            (cachedFarsiLandMatches() + results).distinctBy {
                ContentMetadataPolicy.canonicalContentUrl(it.contentUrl)
            }
        } else results
        groups = groups + (
            serviceId to SearchGroup(serviceId, combined, loading = false, searched = true)
            )
        askFilmRoozByEnglishName()
    }

    private fun cachedFarsiLandMatches(): List<SearchResult> {
        val needle = CanonicalText.normalizeTitle(query.trim())
        if (needle.length < 2) return emptyList()
        val section = app.catalogRepository.section("farsiland") ?: return emptyList()
        return (section.movies + section.series).asSequence()
            .filter { item ->
                CanonicalText.normalizeTitle(item.title).contains(needle) ||
                    (item.sourceTitle.isNotBlank() &&
                        CanonicalText.normalizeTitle(item.sourceTitle).contains(needle))
            }
            .distinctBy { ContentMetadataPolicy.canonicalContentUrl(it.contentUrl) }
            .take(24)
            .map { item ->
                SearchResult(item.title, item.kind, item.contentUrl, item.posterUrl, item.serviceId,
                    year = item.year, imdbId = item.imdbId)
            }.toList()
    }

    /** Once FilmRooz and MyMoviz have both answered a Persian query. */
    private fun askFilmRoozByEnglishName() {
        if (namesToAsk != null || remoteQuery.isEmpty()) return
        val filmRooz = groups[INTERNATIONAL_ID] ?: return
        val myMoviz = groups[MYMOVIZ_ID] ?: return
        if (filmRooz.loading || myMoviz.loading || filmRooz.error.isNotEmpty()) return
        namesToAsk = CrossNameSearch.namesToAsk(remoteQuery, myMoviz.results, filmRooz.results)
        askNextName()
    }

    private fun askNextName() {
        val names = namesToAsk.orEmpty()
        val service = app.servicesRepository.findById(INTERNATIONAL_ID)
        if (names.isEmpty() || service == null) { askingName = ""; return }
        askingName = names.first()
        namesToAsk = names.drop(1)
        groups[INTERNATIONAL_ID]?.let { groups = groups + (INTERNATIONAL_ID to it.copy(loading = true)) }
        engineFor(INTERNATIONAL_ID).search(service, askingName)
    }

    private fun applyFailure(serviceId: String, reason: String) {
        if (serviceId == INTERNATIONAL_ID && askingName.isNotEmpty()) {
            // The first answer still stands; only the second question went unanswered.
            if (engines[serviceId]?.currentQuery != askingName) return
            groups[serviceId]?.let { groups = groups + (serviceId to it.copy(loading = false)) }
            askNextName()
            return
        }
        if (engines[serviceId]?.let { it.currentQuery != remoteQuery } == true) return
        val cached = if (serviceId == "farsiland") cachedFarsiLandMatches() else emptyList()
        groups = groups + (
            serviceId to SearchGroup(serviceId, cached, false, reason.ifBlank { "Service unavailable" }, searched = true)
            )
        askFilmRoozByEnglishName()
    }

    /**
     * Asks every site's own search. Called by itself a moment after typing stops, or at once
     * from the keyboard's search key; local results do not wait for it.
     */
    private fun runRemoteSearch() {
        val trimmed = query.trim()
        if (trimmed.length < LiveSearch.MIN_QUERY || trimmed == remoteQuery) return
        remoteQuery = trimmed
        namesToAsk = null
        askingName = ""
        val services = SEARCH_SERVICE_IDS.mapNotNull { serviceId ->
            val service = app.servicesRepository.findById(serviceId)
            if (service == null) applyFailure(serviceId, "سرویس تنظیم نشده است")
            else groups = groups + (
                serviceId to SearchGroup(serviceId, groups[serviceId]?.results.orEmpty(), loading = true, searched = true)
                )
            service
        }
        searchJob?.cancel()
        searchJob = lifecycleScope.launch {
            // One browser at a time instead of four at once.
            services.forEach { service ->
                delay(ENGINE_START_GAP_MS)
                engineFor(service.id).search(service, trimmed)
            }
            // A page that never answers must not leave "searching" on the screen for good.
            delay(SITE_TIMEOUT_MS)
            services.filter { groups[it.id]?.loading == true }.forEach { applyFailure(it.id, "timeout") }
        }
    }

    private fun clearRemote() {
        searchJob?.cancel()
        remoteQuery = ""
        namesToAsk = null
        askingName = ""
        groups = SEARCH_SERVICE_IDS.associateWith(::SearchGroup)
    }

    private fun open(media: CanonicalMedia) {
        rememberQuery()
        val representative = media.representative
        val selectedVariant = media.variants.firstOrNull {
            ContentMetadataPolicy.isSameTopLevelPage(
                it.item.contentUrl,
                representative.contentUrl
            )
        } ?: media.variants.first()
        startActivity(
            SpotlightActivity.intent(
                context = this,
                item = SpotlightItem(
                    title = representative.title,
                    kind = representative.kind,
                    contentUrl = selectedVariant.item.contentUrl,
                    posterUrl = representative.posterUrl,
                    backdropUrl = representative.backdropUrl,
                    serviceId = selectedVariant.providerId,
                    serviceName = selectedVariant.providerName,
                    summary = representative.summary,
                    year = representative.year,
                    genres = representative.genres,
                    rating = representative.rating,
                    runtime = representative.runtime,
                    country = representative.country,
                    language = representative.language,
                    hasPersianDub = representative.hasPersianDub,
                    hasPersianSubtitle = representative.hasPersianSubtitle,
                    directors = representative.directors,
                    cast = representative.cast,
                    primaryAction = representative.kind.defaultSpotlightAction(),
                    directPlay = representative.kind == CatalogKind.MOVIE &&
                        app.servicesRepository.findById(selectedVariant.providerId)?.directPlay != null,
                    canonicalId = media.canonicalId,
                    sourceVariants = media.variants
                ),
                fromSearch = true
            )
        )
    }

    /** Only a search that led somewhere is worth keeping, not every half-typed word. */
    private fun rememberQuery() {
        val asked = query
        app.backgroundScope.launch { app.shelfRepository.searched(asked) }
    }

    private fun openAgain(title: ShelfTitle) {
        val cached = app.catalogRepository.sections.value.asSequence()
            .flatMap { it.all.asSequence() + it.movies + it.series + it.popularSeries + it.curatedMovies }
            .firstOrNull { ContentMetadataPolicy.canonicalContentUrl(it.contentUrl) == title.url }
        val item = title.item ?: SpotlightItem(
            title = title.title, kind = title.kind, contentUrl = title.contentUrl,
            posterUrl = title.posterUrl.ifBlank { cached?.posterUrl.orEmpty() }, serviceId = title.serviceId,
            year = cached?.year.orEmpty(), primaryAction = title.kind.defaultSpotlightAction(),
            directPlay = title.kind == CatalogKind.MOVIE &&
                app.servicesRepository.findById(title.serviceId)?.directPlay != null)
        startActivity(SpotlightActivity.intent(this, item))
    }

    /** Before anything is typed: the last searches, and the titles opened last. */
    @Composable
    private fun StartSuggestions(shelf: ShelfData) {
        val opened = remember(shelf) {
            shelf.titles.filter { it.openedAt > 0L }.sortedByDescending { it.openedAt }
                .distinctBy { Shelf.key(it.kind, it.title) }.take(12)
        }
        androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (shelf.searches.isNotEmpty()) Row(
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("جستجوهای آخر", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                    shelf.searches.take(5).forEach { past ->
                        FocusableCard(shape = AminShapes.Control, onClick = { query = past; persianLayout = isPersian(past) }) {
                            Text(past, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.widthIn(max = 160.dp).padding(horizontal = 14.dp, vertical = 7.dp))
                        }
                    }
                }
                if (opened.isNotEmpty()) {
                    Text("آخرین عنوان‌هایی که باز کردی", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
                        items(opened, key = { it.url }) { title ->
                            CatalogCard(
                                item = CatalogItem(title = title.title, kind = title.kind, contentUrl = title.contentUrl,
                                    posterUrl = title.posterUrl, serviceId = title.serviceId, year = title.item?.year.orEmpty()),
                                posterHeight = 118.dp, showKind = false, compact = true,
                                onClick = { openAgain(title) }, modifier = Modifier.width(80.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun SearchScreen() {
        val titleMetadata by app.catalogRepository.titleMetadata.collectAsState()
        val sections by app.catalogRepository.sections.collectAsState()
        val providerNames = remember(sections) {
            SEARCH_SERVICE_IDS.associateWith { id ->
                app.servicesRepository.findById(id)?.let { service ->
                    service.sourceLabel.ifBlank { service.name }
                }.orEmpty()
            }
        }
        // Everything already on the device, one entry per page.
        val corpus by produceState(emptyList<CatalogItem>(), sections) {
            value = withContext(Dispatchers.Default) {
                CanonicalLibrary.combinePages(sections.flatMap { it.all + it.movies + it.series + it.featured })
            }
        }
        val matches by produceState("" to emptyList<Pair<CatalogItem, Int>>(), query, corpus) {
            val term = query.trim()
            value = term to withContext(Dispatchers.Default) { LiveSearch.match(term, corpus) }
        }

        // The sites are asked a moment after typing pauses; every keystroke restarts the wait.
        LaunchedEffect(query) {
            if (query.trim().length < LiveSearch.MIN_QUERY) { clearRemote(); return@LaunchedEffect }
            delay(REMOTE_DEBOUNCE_MS)
            runRemoteSearch()
        }

        // Local matches at every keystroke, plus the sites' answers, ranked together. An older
        // site answer is kept only while it still matches what is typed now, so the list
        // narrows immediately instead of waiting for the new answer.
        val results by produceState(emptyList<CanonicalMedia>(), query, matches, groups, titleMetadata, remoteQuery) {
            val typed = query.trim()
            value = if (typed.length < LiveSearch.MIN_QUERY) emptyList() else withContext(Dispatchers.Default) {
                val scores = HashMap<String, Int>()
                val local = matches.second.takeIf { matches.first == typed }.orEmpty().map { (item, score) ->
                    scores[ContentMetadataPolicy.canonicalContentUrl(item.contentUrl)] = score
                    SearchResult(item.title, item.kind, item.contentUrl, item.posterUrl, item.serviceId,
                        year = item.year, imdbId = item.imdbId, hasPersianDub = item.hasPersianDub,
                        hasPersianSubtitle = item.hasPersianSubtitle)
                }
                val answeredNow = remoteQuery == typed
                val persianQuery = isPersian(typed)
                var siteOnly = 0
                val answers = SEARCH_SERVICE_IDS.flatMap { groups[it]?.results.orEmpty() }
                val remote = CrossNameSearch.trustOrder(answers).filter { result ->
                    val key = ContentMetadataPolicy.canonicalContentUrl(result.contentUrl)
                    val score = maxOf(scores[key] ?: 0, LiveSearch.score(typed, listOf(result.title)))
                    when {
                        score > 0 -> { scores[key] = score; true }
                        // A site's own search is loose. A title that does not match what is typed
                        // is kept only when it is written in the other script (the site's English
                        // name for a Persian query, or the reverse), which local matching cannot
                        // judge, and only a few of those.
                        answeredNow && isPersian(result.title) != persianQuery &&
                            siteOnly < MAX_SITE_ONLY -> { scores[key] = SITE_ONLY_SCORE - siteOnly++; true }
                        else -> false
                    }
                }
                CanonicalLibrary.fromSearchResults(local + remote, titleMetadata, providerNames)
                    .sortedByDescending { media ->
                        media.variants.maxOfOrNull {
                            scores[ContentMetadataPolicy.canonicalContentUrl(it.item.contentUrl)] ?: 0
                        } ?: 0
                    }
                    .take(MAX_RESULTS)
            }
        }
        val remoteBusy = groups.values.any { it.loading }
        val typed = query.trim()
        val status = when {
            typed.length < LiveSearch.MIN_QUERY -> ""
            results.isEmpty() && remoteBusy -> "در حال جستجو…"
            else -> "${results.size.toPersianDigits()} نتیجه"
        }
        val problems = CrossNameSearch.problems(
            groups.values.filter { it.searched && !it.loading && it.error.isNotEmpty() }
                .associate { providerNames[it.serviceId].orEmpty().ifBlank { it.serviceId } to it.error }
        )
        val firstResult = remember { FocusRequester() }
        val firstKey = remember { FocusRequester() }
        LaunchedEffect(Unit) { delay(120); runCatching { firstKey.requestFocus() } }

        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 48.dp, vertical = 16.dp)
        ) {
            SearchKeyboard(
                query = query,
                persian = persianLayout,
                onKey = { key -> if (query.length < 60) query += key },
                onBackspace = { query = query.dropLast(1) },
                onClear = { query = "" },
                onToggleLanguage = { persianLayout = !persianLayout },
                onSubmit = {
                    runRemoteSearch()
                    if (results.isNotEmpty()) runCatching { firstResult.requestFocus() }
                },
                compact = true,
                status = status,
                statusBusy = remoteBusy,
                onBack = { onBackPressedDispatcher.onBackPressed() },
                initialFocus = firstKey,
                // Down from the bottom key row goes to the best match, not the card that
                // happens to sit under the key.
                resultsFocus = if (results.isNotEmpty()) firstResult else null
            )
            Spacer(Modifier.height(14.dp))
            val shelf by app.shelfRepository.data.collectAsState()
            if (typed.length < LiveSearch.MIN_QUERY) StartSuggestions(shelf)
            else LiveResults(results, typed, remoteBusy, firstResult)
            if (problems.isNotEmpty() && typed.length >= LiveSearch.MIN_QUERY) {
                androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SearchHint(problems)
                }
            }
        }
    }

    @Composable
    private fun LiveResults(results: List<CanonicalMedia>, typed: String, busy: Boolean, firstResult: FocusRequester) {
        val listState = rememberLazyListState()
        // A new query shows its best match first.
        LaunchedEffect(typed) { if (listState.firstVisibleItemIndex > 0) listState.scrollToItem(0) }
        // A better match that arrives later goes in front of the first card; the list would keep
        // its old place and cut the new card off at the edge.
        LaunchedEffect(results.firstOrNull()?.canonicalId) {
            if (listState.firstVisibleItemIndex <= 1) listState.scrollToItem(0)
        }
        androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            when {
                typed.length < LiveSearch.MIN_QUERY -> Unit
                results.isEmpty() && busy -> SearchHint("در آرشیوها می‌گردم…")
                results.isEmpty() -> SearchHint("چیزی پیدا نشد. املای دیگری یا نام انگلیسی را امتحان کنید.")
                else -> LazyRow(
                    state = listState,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    itemsIndexed(results, key = { _, media -> media.canonicalId }) { index, media ->
                        // Artwork may come from a different page than the preferred audio.
                        val art = media.variants.firstOrNull {
                            it.providerId == INTERNATIONAL_ID && it.item.posterUrl.isNotBlank()
                        }?.item
                        CatalogCard(
                            item = if (art == null) media.representative else media.representative.copy(
                                posterUrl = art.posterUrl, contentUrl = art.contentUrl
                            ),
                            compact = true,
                            footerLabel = buildList {
                                add(if (media.representative.kind == CatalogKind.SERIES) "سریال" else "فیلم")
                                if (media.year.isNotBlank()) add(media.year.toIntOrNull()?.toPersianDigits() ?: media.year)
                                if (media.variants.size > 1) add("· ${media.variants.size.toPersianDigits()} منبع")
                                else add(media.variants.firstOrNull()?.providerName.orEmpty())
                            }.joinToString(" "),
                            posterHeight = RESULT_POSTER_HEIGHT,
                            // At this size the kind tag would sit under the dub/subtitle badges.
                            showKind = false,
                            onClick = { open(media) },
                            modifier = Modifier
                                .width(RESULT_CARD_WIDTH)
                                .animateItem()
                                .then(if (index == 0) Modifier.focusRequester(firstResult) else Modifier)
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun SearchHint(text: String) {
        Text(
            text,
            color = TextSecondary,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp)
        )
    }

    private fun hideSystemUi() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    override fun onDestroy() {
        engines.values.forEach { it.destroy() }
        super.onDestroy()
    }

    private fun isPersian(text: String) = text.any { it in '\u0600'..'\u06FF' }

    private fun Int.toPersianDigits(): String = toString().map { '۰' + (it - '0') }.joinToString("")

    companion object {
        private const val EXTRA_QUERY = "query"

        fun intent(context: android.content.Context, query: String): Intent =
            Intent(context, SearchActivity::class.java).putExtra(EXTRA_QUERY, query)

        private const val ENGINE_START_GAP_MS = 32L
        /** Typing pause before the sites themselves are asked. */
        private const val REMOTE_DEBOUNCE_MS = 900L
        private const val MAX_RESULTS = 40
        private const val SITE_TIMEOUT_MS = 25_000L
        /** Found by a site for this exact query, though not by name on the device. */
        private const val SITE_ONLY_SCORE = 20
        private const val MAX_SITE_ONLY = 8
        private val RESULT_CARD_WIDTH = 132.dp
        private val RESULT_POSTER_HEIGHT = 168.dp
        private const val IRANIAN_ID = "farsiland"
        private const val INTERNATIONAL_ID = "filmrooz"
        private const val MYMOVIZ_ID = "mymoviz"
        private val SEARCH_SERVICE_IDS = listOf("parsiflix", IRANIAN_ID, INTERNATIONAL_ID, MYMOVIZ_ID)
    }
}
