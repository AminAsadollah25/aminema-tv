package com.amin.tvos.data.trailer

import android.content.Context
import android.util.Log
import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Calendar

/** One Iranian title the app may look a trailer up for. [titles]: Persian first, then Latin. */
internal data class TrailerCandidate(val titles: List<String>, val kind: CatalogKind, val year: String) {
    val key: String = TrailerSchedule.key(titles, kind)

    companion object {
        private val iranianServices = setOf("parsiflix", "farsiland")

        /**
         * The variants of one title (same title on several sites). Null unless one of them comes
         * from an Iranian catalogue; FilmRooz and MyMoviz titles keep their own trailers.
         */
        fun of(items: List<CatalogItem>): TrailerCandidate? {
            val iranian = items.filter { it.serviceId in iranianServices }
            if (iranian.isEmpty()) return null
            val kind = iranian.first().kind
            val same = iranian.filter { it.kind == kind }
            val names = same.flatMap { listOf(it.title, it.sourceTitle) }.filter { it.isNotBlank() }
            val persian = names.filter(TrailerMatch::hasPersian)
            val latin = names.filterNot(TrailerMatch::hasPersian)
            val titles = (persian + latin).distinctBy(TrailerMatch::key).filter { TrailerMatch.key(it).isNotEmpty() }
            if (titles.isEmpty()) return null
            return TrailerCandidate(titles, kind, same.firstNotNullOfOrNull { it.year.ifBlank { null } }.orEmpty())
        }
    }
}

@Serializable
internal data class TrailerEntry(
    val key: String,
    val provider: String = "",
    val page: String = "",
    val videoTitle: String = "",
    val firstSeenAt: Long = 0L,
    val checkedAt: Long = 0L,
    val attempts: Int = 0,
    val nextCheckAt: Long = 0L,
    /** Picture width of the found trailer; 0 when unknown. */
    val width: Int = 0
)

@Serializable
internal data class TrailerIndexFile(
    val version: Int = 1,
    /** When the app first listed the catalogue; titles seen then count as old. */
    val baselineAt: Long = 0L,
    val entries: List<TrailerEntry> = emptyList()
)

/** When a title is searched (again). Pure, for tests. */
internal object TrailerSchedule {
    const val DAY = 24L * 60 * 60 * 1000
    /** How long a title counts as "new" for automatic re-searching. */
    const val NEW_WINDOW = 30 * DAY
    /** A title on Home that is not new is searched at most this often. */
    const val HOME_RETRY = 30 * DAY
    /** How often a sharper upload of a 240p/360p trailer is looked for, a week apart. */
    const val POOR_RETRIES = 4

    fun key(titles: List<String>, kind: CatalogKind): String {
        val main = titles.firstOrNull(TrailerMatch::hasPersian) ?: titles.firstOrNull().orEmpty()
        return TrailerMatch.key(main) + "|" + kind.name
    }

    /** Gregorian year; Persian (1300–1500) years are converted. 0 when unknown. */
    fun gregorianYear(raw: String): Int {
        val digits = TrailerMatch.words(raw).firstOrNull { w -> w.length == 4 && w.all(Char::isDigit) }
            ?.toIntOrNull() ?: return 0
        return if (digits in 1300..1500) digits + 621 else digits
    }

    fun isNew(entry: TrailerEntry, year: String, baselineAt: Long, now: Long, thisYear: Int): Boolean {
        val y = gregorianYear(year)
        if (y >= thisYear - 1) return now - entry.firstSeenAt < NEW_WINDOW || entry.attempts == 0
        // Reached the app after the first catalogue listing.
        return entry.firstSeenAt > baselineAt + 60 * 60 * 1000L && now - entry.firstSeenAt < NEW_WINDOW
    }

    /** A found trailer is final, unless it is poor and a sharper upload may still appear. */
    fun due(entry: TrailerEntry, now: Long): Boolean =
        now >= entry.nextCheckAt && (entry.page.isBlank() || entry.nextCheckAt > 0L)

    fun afterMiss(entry: TrailerEntry, now: Long, isNew: Boolean): TrailerEntry {
        val attempts = entry.attempts + 1
        val next = if (!isNew) now + HOME_RETRY else when (attempts) {
            1 -> now + 3 * DAY
            2 -> now + 7 * DAY
            else -> now + 7 * DAY
        }
        return entry.copy(attempts = attempts, checkedAt = now, nextCheckAt = next)
    }

    fun afterFound(entry: TrailerEntry, found: FoundTrailer, now: Long): TrailerEntry {
        val attempts = entry.attempts + 1
        val poor = found.provider == IranianTrailerSources.APARAT && found.width < IranianTrailerSources.POOR_WIDTH
        return entry.copy(provider = found.provider, page = found.page, videoTitle = found.videoTitle,
            width = found.width, attempts = attempts, checkedAt = now,
            nextCheckAt = if (poor && attempts < POOR_RETRIES) now + 7 * DAY else 0L)
    }

    /** The page stopped playing (video removed): forget it and search again tomorrow. */
    fun afterPlaybackFailure(entry: TrailerEntry, now: Long): TrailerEntry =
        entry.copy(provider = "", page = "", videoTitle = "", nextCheckAt = now + DAY)

    /**
     * False when a saved match no longer passes today's matching rules, so a rule fix also
     * clears mistakes saved by an older version. Namava is matched by its own title record.
     */
    fun stillMatches(entry: TrailerEntry, candidate: TrailerCandidate): Boolean {
        if (entry.page.isBlank() || entry.provider == IranianTrailerSources.NAMAVA) return true
        val video = TrailerMatch.Video(entry.videoTitle, 60)
        val latin = entry.provider == IranianTrailerSources.YOUTUBE
        return candidate.titles.any { TrailerMatch.accepts(it, candidate.kind, video, allowLatin = latin) }
    }

    /** A saved match that the rules now reject: forget it and search again soon. */
    fun afterRuleChange(entry: TrailerEntry, now: Long): TrailerEntry =
        entry.copy(provider = "", page = "", videoTitle = "", nextCheckAt = now)
}

/**
 * Trailers for Iranian titles from public sources, found in the background and remembered in
 * `files/iranian_trailers.json`. Titles on Home are searched first; other titles only while they
 * are new. A title that is not found is searched again after 3 days, then weekly, for a month.
 */
internal object IranianTrailers {
    private const val TAG = "AminTrailers"
    private const val FILE = "iranian_trailers.json"
    private const val PRIORITY_GAP_MS = 4_000L
    private const val BACKGROUND_GAP_MS = 15_000L

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private var file: File? = null
    private var baselineAt = 0L
    private val entries = LinkedHashMap<String, TrailerEntry>()
    private var priority: List<TrailerCandidate> = emptyList()
    private var background: List<TrailerCandidate> = emptyList()
    private var worker: Job? = null
    private var loaded = false

    private val _pages = MutableStateFlow<Map<String, String>>(emptyMap())
    /** Key → trailer page, for titles with a found trailer. */
    val pages: StateFlow<Map<String, String>> = _pages.asStateFlow()

    fun pageFor(titles: List<String>, kind: CatalogKind): String =
        _pages.value[TrailerSchedule.key(titles, kind)].orEmpty()

    /**
     * Home calls this whenever its lists change: [onHome] in screen order first, then the rest of
     * the Iranian catalogue, of which only new titles are searched.
     */
    fun request(context: Context, onHome: List<TrailerCandidate>, rest: List<TrailerCandidate>) {
        val app = context.applicationContext
        scope.launch {
            load(app)
            val now = System.currentTimeMillis()
            synchronized(lock) {
                for (c in onHome + rest) {
                    if (c.key.startsWith("|")) continue
                    val old = entries[c.key]
                    if (old == null) entries[c.key] = TrailerEntry(c.key, firstSeenAt = now)
                    else if (!TrailerSchedule.stillMatches(old, c)) {
                        entries[c.key] = TrailerSchedule.afterRuleChange(old, now)
                        Log.i(TAG, "saved trailer no longer matches, searching again provider=${old.provider}")
                    }
                }
                if (baselineAt == 0L) baselineAt = now
                priority = onHome.distinctBy { it.key }
                background = rest.distinctBy { it.key }
            }
            publish()
            save()
            start()
        }
    }

    fun reportFailed(page: String) {
        if (page.isBlank()) return
        scope.launch {
            val now = System.currentTimeMillis()
            synchronized(lock) {
                val hit = entries.values.firstOrNull { it.page == page } ?: return@launch
                entries[hit.key] = TrailerSchedule.afterPlaybackFailure(hit, now)
                Log.i(TAG, "trailer failed, will search again provider=${hit.provider}")
            }
            publish()
            save()
        }
    }

    private fun start() {
        synchronized(lock) {
            if (worker?.isActive == true) return
            worker = scope.launch { work() }
        }
    }

    private suspend fun work() {
        val thisYear = Calendar.getInstance().get(Calendar.YEAR)
        while (scope.isActive) {
            val now = System.currentTimeMillis()
            val next: Pair<TrailerCandidate, Boolean> = synchronized(lock) {
                priority.firstOrNull { c -> entries[c.key]?.let { TrailerSchedule.due(it, now) } == true }
                    ?.let { it to true }
                    ?: background.firstOrNull { c ->
                        val e = entries[c.key] ?: return@firstOrNull false
                        TrailerSchedule.due(e, now) && TrailerSchedule.isNew(e, c.year, baselineAt, now, thisYear)
                    }?.let { it to false }
            } ?: return
            val (candidate, onHome) = next
            val answer = IranianTrailerSources.find(candidate.titles, candidate.kind)
            synchronized(lock) {
                val entry = entries[candidate.key] ?: return@synchronized
                val isNew = TrailerSchedule.isNew(entry, candidate.year, baselineAt, now, thisYear)
                entries[candidate.key] = when {
                    // Every provider failed (offline): no result is recorded; try again later.
                    answer == null -> entry.copy(nextCheckAt = now + 6 * 60 * 60 * 1000L)
                    answer.trailer != null -> TrailerSchedule.afterFound(entry, answer.trailer, now)
                    else -> TrailerSchedule.afterMiss(entry, now, isNew)
                }
                Log.i(TAG, "searched home=$onHome found=${answer?.trailer?.provider ?: "-"} width=${answer?.trailer?.width ?: 0} offline=${answer == null}")
            }
            publish()
            save()
            delay(if (onHome) PRIORITY_GAP_MS else BACKGROUND_GAP_MS)
        }
    }

    private fun load(context: Context) {
        synchronized(lock) {
            if (loaded) return
            loaded = true
            val f = File(context.filesDir, FILE).also { file = it }
            runCatching {
                if (f.exists()) {
                    val data = json.decodeFromString(TrailerIndexFile.serializer(), f.readText())
                    baselineAt = data.baselineAt
                    data.entries.forEach { entries[it.key] = it }
                }
            }.onFailure { Log.w(TAG, "index unreadable, starting empty") }
        }
        publish()
    }

    private fun publish() {
        val map = synchronized(lock) {
            entries.values.filter { it.page.isNotBlank() && ExternalTrailerPolicy.isExternal(it.page) }
                .associate { it.key to it.page }
        }
        _pages.value = map
    }

    private fun save() {
        val (f, text) = synchronized(lock) {
            val f = file ?: return
            f to json.encodeToString(TrailerIndexFile.serializer(),
                TrailerIndexFile(baselineAt = baselineAt, entries = entries.values.toList()))
        }
        runCatching {
            val tmp = File(f.parentFile, "$FILE.tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(f)) { f.writeText(text); tmp.delete() }
        }
    }
}
