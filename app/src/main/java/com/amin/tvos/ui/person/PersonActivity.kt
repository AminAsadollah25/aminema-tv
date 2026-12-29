package com.amin.tvos.ui.person

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import coil.compose.AsyncImage
import com.amin.tvos.AminTvApp
import com.amin.tvos.data.CanonicalLibrary
import com.amin.tvos.data.CanonicalText
import com.amin.tvos.data.ContentMetadataPolicy
import com.amin.tvos.data.CrossSourceTitles
import com.amin.tvos.data.FilmRoozPerson
import com.amin.tvos.data.PersonCredit
import com.amin.tvos.data.model.*
import com.amin.tvos.ui.components.CatalogCard
import com.amin.tvos.ui.components.FocusableCard
import com.amin.tvos.ui.components.GlassBarItem
import com.amin.tvos.ui.components.GlassBarMenu
import com.amin.tvos.ui.components.PageHeader
import com.amin.tvos.ui.components.authenticatedPosterModel
import com.amin.tvos.ui.spotlight.SpotlightActivity
import com.amin.tvos.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * One person's titles, newest first. FilmRooz people come from the site's own person archive
 * (eight titles a page, read in the background after the first); anyone else is gathered from
 * the titles already in the library that credit them.
 */
class PersonActivity : ComponentActivity() {
    private val app get() = application as AminTvApp

    /** A title as shown here, with the library's copies of it (other sources, dub) already joined. */
    private data class Entry(val credit: PersonCredit, val media: CanonicalMedia?, val dubbed: Boolean,
                             val watchable: Boolean, val order: Int)

    private var name by mutableStateOf("")
    private var portrait by mutableStateOf("")
    private var entries by mutableStateOf<List<Entry>>(emptyList())
    private var loading by mutableStateOf(true)
    private var loadingMore by mutableStateOf(false)
    private var error by mutableStateOf("")
    private var fromLibrary by mutableStateOf(false)
    private var loadJob: Job? = null

    private val serviceUrl get() = app.servicesRepository.findById("filmrooz")?.url.orEmpty()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
        name = intent.getStringExtra(EXTRA_NAME).orEmpty()
        portrait = intent.getStringExtra(EXTRA_IMAGE).orEmpty()
        setContent { AminTvTheme { Surface(color = Ink, modifier = Modifier.fillMaxSize()) { Content() } } }
        load()
    }

    private fun load() {
        loadJob?.cancel()
        loadJob = lifecycleScope.launch {
            loading = true; error = ""
            app.servicesRepository.load()
            val profile = intent.getStringExtra(EXTRA_PROFILE).orEmpty()
                .let { FilmRoozPerson.profileUrl(it, serviceUrl) } ?: knownProfile()
            if (profile == null) { showLibrary(); return@launch }
            val first = FilmRoozPerson.load(profile, 1, serviceUrl)
            if (first == null || first.credits.isEmpty()) {
                showLibrary()
                if (first == null) error = "فیلم روز پاسخ نداد؛ عنوان‌های کتابخانه نشان داده شد."
                return@launch
            }
            if (first.name.isNotBlank()) name = first.name
            if (first.portraitUrl.isNotBlank()) portrait = first.portraitUrl
            val pages = sortedMapOf(1 to first.credits)
            entries = join(pages.toSortedMap())
            loading = false
            val last = first.lastPage.coerceAtMost(MAX_PAGES)
            if (last > 1) {
                loadingMore = true
                val gate = Semaphore(3)
                (2..last).map { number ->
                    async {
                        gate.withPermit { FilmRoozPerson.load(profile, number, serviceUrl) }?.let { page ->
                            pages[number] = page.credits
                            entries = join(pages.toSortedMap())
                        }
                    }
                }.awaitAll()
                loadingMore = false
            }
        }
    }

    /** The same person's FilmRooz profile from any other title already read on this device. */
    private suspend fun knownProfile(): String? = withContext(Dispatchers.Default) {
        val wanted = CanonicalText.normalizeTitle(name)
        if (wanted.isBlank()) return@withContext null
        val metadata = app.catalogRepository.titleMetadata.value.values.asSequence().flatMap { it.cast + it.directors }
        val catalog = app.catalogRepository.section("filmrooz")?.let { it.all + it.popularSeries + it.curatedMovies }
            .orEmpty().asSequence().flatMap { it.cast + it.directors }
        (metadata + catalog).filter { "/archive/person/" in it.profileUrl && CanonicalText.normalizeTitle(it.name) == wanted }
            .firstNotNullOfOrNull { FilmRoozPerson.profileUrl(it.profileUrl, serviceUrl) }
    }

    /**
     * For people FilmRooz does not list, or when it does not answer: the library's own titles
     * at once, then everything else they made. A title no source has cached opens as a search.
     */
    private suspend fun showLibrary() {
        fromLibrary = true
        val wanted = CanonicalText.normalizeTitle(name)
        val credits = withContext(Dispatchers.Default) {
            val metadata = app.catalogRepository.titleMetadata.value
            app.catalogRepository.sections.value.asSequence()
                .flatMap { it.all.asSequence() + it.movies + it.series + it.curatedMovies + it.popularSeries }
                .mapNotNull { item ->
                    val meta = metadata[ContentMetadataPolicy.canonicalContentUrl(item.contentUrl)]
                    val directors = (item.directors + meta?.directors.orEmpty()).map { CanonicalText.normalizeTitle(it.name) }
                    val cast = (item.cast + meta?.cast.orEmpty()).map { CanonicalText.normalizeTitle(it.name) }
                    val directed = wanted in directors
                    val acted = wanted in cast
                    if (!directed && !acted) null
                    else PersonCredit(item, role = if (directed) "کارگردان" else "", acted = acted, directed = directed)
                }
                .distinctBy { "${it.item.kind}:${CanonicalText.normalizeTitle(it.item.title)}:${it.item.year}" }
                .toList()
        }
        entries = join(sortedMapOf(1 to credits))
        loading = false
        loadingMore = true
        val works = com.amin.tvos.data.PersonFilmography.load(
            name, intent.getStringExtra(EXTRA_PERSON_ID).orEmpty(), intent.getStringExtra(EXTRA_FROM).orEmpty()
        )
        if (works.isNotEmpty()) {
            val merged = withContext(Dispatchers.Default) {
                val library = com.amin.tvos.data.PersonFilmography.Library(
                    app.catalogRepository.sections.value, app.catalogRepository.titleMetadata.value
                )
                val known = credits.associateBy { "${it.item.kind}:${CanonicalText.normalizeTitle(it.item.title)}" }
                val fromWorks = works.map { work ->
                    // Without a year the name alone proves nothing, unless this same person is already
                    // known to be in a title of that name and kind.
                    val item = library.find(work) ?: if (work.year.isNotBlank()) null
                        else listOf(work.title, work.persianTitle).filter { it.isNotBlank() }
                            .firstNotNullOfOrNull { known["${work.kind}:${CanonicalText.normalizeTitle(it)}"]?.item }
                    val key = item?.let { "${it.kind}:${CanonicalText.normalizeTitle(it.title)}" }
                    // The first year of a series, not its latest season's, says when they played in it.
                    known[key]?.let { it.copy(item = it.item.copy(year = work.year.ifBlank { it.item.year })) }
                        ?: PersonCredit((item ?: com.amin.tvos.data.PersonFilmography.placeholder(work))
                            .let { it.copy(year = work.year.ifBlank { it.year }) },
                            role = if (work.directed) "کارگردان" else "", acted = work.acted, directed = work.directed)
                }
                val listed = fromWorks.mapTo(HashSet()) { it.item.contentUrl }
                fromWorks + credits.filter { it.item.contentUrl !in listed }
            }
            entries = join(sortedMapOf(1 to merged))
        }
        loadingMore = false
    }

    private suspend fun join(pages: Map<Int, List<PersonCredit>>): List<Entry> = withContext(Dispatchers.Default) {
        val sections = app.catalogRepository.sections.value
        val metadata = app.catalogRepository.titleMetadata.value
        val names = app.servicesRepository.services.value.associate { it.id to it.name }
        val index = indexCache?.takeIf { it.first === sections }?.second
            ?: CrossSourceTitles.index(sections).also { indexCache = sections to it }
        var order = 0
        pages.values.flatten().distinctBy { it.item.contentUrl }.map { credit ->
            val media = CrossSourceTitles.widen(credit.item, null, index, metadata, names)
            val dubbed = credit.item.hasPersianDub || media?.variants?.any { it.item.hasPersianDub } == true
            val elsewhere = media?.variants?.any { it.providerId != credit.item.serviceId } == true
            // Not in the cached lists is not the same as unavailable, but it cannot be promised either.
            val cached = !credit.item.contentUrl.startsWith(com.amin.tvos.data.PersonFilmography.PLACEHOLDER)
            Entry(credit, media.takeIf { cached }, dubbed, cached && credit.available || elsewhere, order++)
        }
    }
    private var indexCache: Pair<List<CatalogSection>, Map<String, List<CatalogItem>>>? = null

    private fun open(entry: Entry) {
        val item = entry.credit.item
        if (item.contentUrl.startsWith(com.amin.tvos.data.PersonFilmography.PLACEHOLDER)) {
            startActivity(com.amin.tvos.ui.search.SearchActivity.intent(this, item.title))
            return
        }
        lifecycleScope.launch {
            val services = app.servicesRepository.services.value
            val media = entry.media ?: withContext(Dispatchers.Default) {
                CanonicalLibrary.canonicalize(listOf(entry.credit.item), app.catalogRepository.titleMetadata.value,
                    services.associate { it.id to it.name }).first()
            }
            val title = media.variants.firstOrNull {
                ContentMetadataPolicy.isSameTopLevelPage(it.item.contentUrl, entry.credit.item.contentUrl)
            }?.item ?: media.representative
            startActivity(SpotlightActivity.intent(this@PersonActivity, SpotlightItem(
                title = title.title, kind = title.kind, contentUrl = title.contentUrl,
                posterUrl = title.posterUrl, backdropUrl = title.backdropUrl, serviceId = title.serviceId,
                year = title.year, rating = title.rating, summary = title.summary, genres = title.genres,
                hasPersianDub = title.hasPersianDub, hasPersianSubtitle = title.hasPersianSubtitle,
                primaryAction = title.kind.defaultSpotlightAction(), canonicalId = media.canonicalId,
                sourceVariants = media.variants, directPlay = title.kind == CatalogKind.MOVIE &&
                    services.firstOrNull { it.id == title.serviceId }?.directPlay != null)))
        }
    }

    @Composable private fun Content() {
        var dubbedOnly by remember { mutableStateOf(false) }
        var watchableOnly by remember { mutableStateOf(false) }
        var role by remember { mutableStateOf(ROLE_ALL) }
        val all = entries
        val acted = all.any { it.credit.acted }
        val directed = all.any { it.credit.directed }
        val shown = all.filter { entry ->
            (!dubbedOnly || entry.dubbed) && (!watchableOnly || entry.watchable) && when (role) {
                ROLE_ACTOR -> entry.credit.acted
                ROLE_DIRECTOR -> entry.credit.directed
                else -> true
            }
        }
        // One continuous list, newest first. A heading per year left one or two titles on the
        // first screen, as if the person had only played in this year's title.
        val ordered = shown.sortedWith(compareByDescending<Entry> { it.credit.item.year.toIntOrNull() ?: -1 }.thenBy { it.order })
        val years = all.mapNotNull { it.credit.item.year.toIntOrNull() }
        val jobs = listOfNotNull("بازیگر".takeIf { acted }, "کارگردان".takeIf { directed })
            .ifEmpty { listOfNotNull(if (intent.getBooleanExtra(EXTRA_DIRECTED, false)) "کارگردان" else "بازیگر") }
        val subtitle = listOfNotNull(
            jobs.joinToString(" و "),
            "${all.size} عنوان".takeIf { all.isNotEmpty() },
            years.takeIf { it.isNotEmpty() }?.let { "${it.min()} تا ${it.max()}" },
            "${all.count { it.watchable }} عنوان آمادهٔ تماشا".takeIf { fromLibrary && all.any { !it.watchable } }
        ).joinToString(" · ")
        val firstCard = remember { FocusRequester() }
        var focusedOnce by remember { mutableStateOf(false) }
        LaunchedEffect(shown.isNotEmpty()) {
            if (shown.isNotEmpty() && !focusedOnce) { runCatching { firstCard.requestFocus() }; focusedOnce = true }
        }

        Row(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 24.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Column(Modifier.width(190.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(190.dp, 285.dp).clip(AminShapes.Card).background(SurfaceElevated)
                    .border(1.dp, Color.White.copy(alpha = 0.12f), AminShapes.Card), contentAlignment = Alignment.Center) {
                    Text(name.trim().take(1), color = TextSecondary, fontSize = 64.sp)
                    if (portrait.isNotBlank()) AsyncImage(
                        model = authenticatedPosterModel(portrait, intent.getStringExtra(EXTRA_PROFILE).orEmpty(), 380, 570),
                        contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                PageHeader(title = name, subtitle = subtitle, onBack = { finish() }) {
                    if (acted && directed) GlassBarMenu(ROLE_ALL, listOf(ROLE_ALL, ROLE_ACTOR, ROLE_DIRECTOR), role,
                        { role = it })
                    GlassBarItem(
                        if (dubbedOnly) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                        if (dubbedOnly) "نمایش همهٔ عنوان‌ها" else "فقط دوبله فارسی", text = "دوبله فارسی",
                        iconTint = if (dubbedOnly) CinemaRed else null, textColor = if (dubbedOnly) CinemaRed else null
                    ) { dubbedOnly = !dubbedOnly }
                    GlassBarItem(
                        if (watchableOnly) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                        if (watchableOnly) "نمایش همهٔ عنوان‌ها" else "فقط عنوان‌های قابل تماشا", text = "فقط موجود",
                        iconTint = if (watchableOnly) CinemaRed else null, textColor = if (watchableOnly) CinemaRed else null
                    ) { watchableOnly = !watchableOnly }
                }
                if (loading || loadingMore) LinearProgressIndicator(Modifier.fillMaxWidth(), color = CinemaRed)
                if (error.isNotBlank()) Text(error, color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                if (shown.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth()) {
                    Text(when {
                        loading -> "دریافت فهرست عنوان‌ها…"
                        all.isEmpty() -> "عنوانی از این شخص پیدا نشد."
                        else -> "با این فیلترها عنوانی نماند."
                    }, color = TextSecondary, modifier = Modifier.padding(24.dp))
                } else LazyVerticalGrid(columns = GridCells.Adaptive(128.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
                    contentPadding = PaddingValues(10.dp), modifier = Modifier.weight(1f)) {
                    val firstKey = ordered.first().credit.item.contentUrl
                    items(ordered, key = { it.credit.item.contentUrl }) { entry ->
                        val focusTarget = if (entry.credit.item.contentUrl == firstKey) Modifier.focusRequester(firstCard) else Modifier
                        val item = entry.credit.item.copy(hasPersianDub = entry.dubbed,
                            // On these small posters a second mark would cover «سریال».
                            hasPersianSubtitle = false)
                        CatalogCard(item, onClick = { open(entry) }, posterHeight = 166.dp, showKind = item.kind == CatalogKind.SERIES,
                            footerLabel = listOf(item.year, footer(entry)).filter { it.isNotBlank() }.joinToString(" · "),
                            modifier = focusTarget.alpha(if (entry.watchable) 1f else 0.62f))
                    }
                }
            }
        }
    }

    /** One short line under the title: the character, the job, or else the IMDb score. */
    private fun footer(entry: Entry): String {
        val credit = entry.credit
        if (credit.item.contentUrl.startsWith(com.amin.tvos.data.PersonFilmography.PLACEHOLDER)) return "جستجو در سایت‌ها"
        if (!entry.watchable) return "ناموجود"
        val character = credit.role.substringBefore(" (").substringBefore(" / ").trim()
        return when {
            credit.directed -> "کارگردان"
            credit.acted && character.isNotBlank() -> character
            credit.role.isNotBlank() -> credit.role
            else -> credit.item.rating.takeIf { it.isNotBlank() }?.let { "IMDb $it" }.orEmpty()
        }
    }

    companion object {
        private const val EXTRA_NAME = "personName"
        private const val EXTRA_PROFILE = "personProfile"
        private const val EXTRA_IMAGE = "personImage"
        private const val EXTRA_DIRECTED = "personDirected"
        private const val ROLE_ALL = "همهٔ نقش‌ها"
        private const val ROLE_ACTOR = "بازیگری"
        private const val ROLE_DIRECTOR = "کارگردانی"
        /** 15 pages = 120 titles; enough for any career without hammering the site. */
        private const val MAX_PAGES = 15

        private const val EXTRA_PERSON_ID = "personId"
        private const val EXTRA_FROM = "personFromTitle"

        fun intent(context: Context, person: PersonRef, directed: Boolean, fromTitle: String = ""): Intent =
            Intent(context, PersonActivity::class.java)
                .putExtra(EXTRA_NAME, person.name)
                .putExtra(EXTRA_PROFILE, person.profileUrl)
                .putExtra(EXTRA_IMAGE, person.imageUrl)
                .putExtra(EXTRA_PERSON_ID, person.providerId)
                .putExtra(EXTRA_FROM, fromTitle)
                .putExtra(EXTRA_DIRECTED, directed)
    }
}
