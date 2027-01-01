package com.amin.tvos.data

import android.content.Context
import android.util.AtomicFile
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.PlaybackSession
import com.amin.tvos.data.model.SpotlightItem
import com.amin.tvos.data.model.catalogKindFromUrl
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** One title page the viewer opened or played, on one site. */
@Serializable
data class ShelfTitle(
    /** Canonical page address; the record's identity. */
    val url: String,
    val title: String,
    val kind: CatalogKind,
    val contentUrl: String,
    val posterUrl: String = "",
    val serviceId: String,
    /** When the position or episode last really changed; an account refresh does not count. */
    val playedAt: Long = 0L,
    /** Played on this device, so position and episode are known facts. */
    val local: Boolean = false,
    val season: Int = 0,
    val episode: Int = 0,
    val position: Long = 0L,
    val duration: Long = 0L,
    val openedAt: Long = 0L,
    val fromSearch: Boolean = false,
    /** What the info page showed, for a title no cached list has (a search result). */
    val item: SpotlightItem? = null,
    /** Moved to the history by the viewer. */
    val awayAt: Long = 0L
)

@Serializable
data class ShelfData(val titles: List<ShelfTitle> = emptyList(), val searches: List<String> = emptyList())

data class ShelfEntry(
    val key: String, val title: ShelfTitle, val label: String, val progress: Float = 0f,
    /** Moved here by hand, so it can be moved back. */
    val putAway: Boolean = false
)

/** [ready]: still something to watch, or just opened. [history]: finished, or no longer current. */
data class Shelves(val ready: List<ShelfEntry> = emptyList(), val history: List<ShelfEntry> = emptyList())

/** What stands in «دم دستت» and what belongs in «تاریخچه». Pure, for tests. */
object Shelf {
    const val FINISHED = 0.92f
    private const val DAY = 24L * 60 * 60 * 1000
    private const val OPENED_WINDOW = 21 * DAY
    private const val IDLE_WINDOW = 45 * DAY
    private const val MAX_OPENED = 8
    private const val MAX_READY = 16
    const val MAX_TITLES = 240
    private const val MAX_ITEMS = 30
    private const val MAX_SEARCHES = 8

    fun key(kind: CatalogKind, title: String): String = "$kind:${CanonicalText.normalizeTitle(title)}"

    /** Adds what the player and the accounts know. Records stay after a site drops the title. */
    fun observe(data: ShelfData, sessions: List<PlaybackSession>, now: Long): ShelfData {
        if (sessions.isEmpty()) return data
        val records = data.titles.associateByTo(LinkedHashMap()) { it.url }
        for (session in sessions) {
            val url = ContentMetadataPolicy.canonicalContentUrl(session.contentUrl)
            val old = records[url]
            val kind = catalogKindFromUrl(session.contentUrl) ?: old?.kind ?: CatalogKind.MOVIE
            val local = !session.syncedFromAccount
            // The account entry of a title played here knows less than the player did.
            if (!local && old?.local == true) continue
            val (season, episode) = if (kind == CatalogKind.SERIES) FollowedSeries.episode(session) else 0 to 0
            val moved = old == null || old.playedAt == 0L || local && !old.local ||
                local && (old.position != session.resumePosition || old.season != season || old.episode != episode)
            records[url] = (old ?: ShelfTitle(url, session.title, kind, session.contentUrl, serviceId = session.serviceId)).copy(
                kind = kind,
                title = session.title.ifBlank { old?.title.orEmpty() },
                posterUrl = session.posterUrl.ifBlank { old?.posterUrl.orEmpty() },
                playedAt = if (moved) minOf(session.lastPlayed, now) else old!!.playedAt,
                local = local, season = season, episode = episode,
                position = session.resumePosition, duration = session.duration
            )
        }
        return data.copy(titles = trim(records.values.toList()))
    }

    fun opened(data: ShelfData, item: SpotlightItem, fromSearch: Boolean, now: Long): ShelfData {
        val url = ContentMetadataPolicy.canonicalContentUrl(item.contentUrl)
        if (item.title.isBlank()) return data
        val old = data.titles.firstOrNull { it.url == url }
        val record = (old ?: ShelfTitle(url, item.title, item.kind, item.contentUrl, serviceId = item.serviceId)).copy(
            title = item.title, posterUrl = item.posterUrl.ifBlank { old?.posterUrl.orEmpty() },
            openedAt = now, fromSearch = fromSearch, item = item.copy(awards = emptyList())
        )
        return data.copy(titles = trim(listOf(record) + data.titles.filterNot { it.url == url }))
    }

    /** Applies to the title on every site, so its other copy does not take its place. */
    fun putAway(data: ShelfData, key: String, away: Boolean, now: Long): ShelfData =
        data.copy(titles = data.titles.map {
            if (key(it.kind, it.title) == key) it.copy(awayAt = if (away) now else 0L) else it
        })

    fun searched(data: ShelfData, query: String): ShelfData {
        val clean = query.trim()
        if (clean.isBlank()) return data
        return data.copy(searches = (listOf(clean) + data.searches.filterNot { it.equals(clean, true) }).take(MAX_SEARCHES))
    }

    private fun trim(titles: List<ShelfTitle>): List<ShelfTitle> {
        val sorted = titles.sortedByDescending { maxOf(it.playedAt, it.openedAt) }.take(MAX_TITLES)
        val keep = sorted.filter { it.item != null }.sortedByDescending { it.openedAt }.take(MAX_ITEMS).mapTo(HashSet()) { it.url }
        return sorted.map { if (it.item == null || it.url in keep) it else it.copy(item = null) }
    }

    /**
     * [latest]: newest published (season, episode) by [key]; a season of 0 means the site did
     * not say, and then nobody can claim the viewer has seen everything.
     */
    fun arrange(data: ShelfData, latest: Map<String, Pair<Int, Int>>, now: Long): Shelves {
        class Placed(val entry: ShelfEntry, val ready: Boolean, val tier: Int, val at: Long, val onlyOpened: Boolean = false)

        val placed = data.titles.groupBy { key(it.kind, it.title) }.map { (key, copies) ->
            val best = copies.maxWith(compareBy({ it.local }, { it.playedAt }, { it.openedAt }))
            val opened = copies.maxBy { it.openedAt }
            val recentlyOpened = opened.openedAt > 0L && now - opened.openedAt <= OPENED_WINDOW
            val openedLabel = if (opened.fromSearch) "از جستجو" else "تازه باز کرده‌ای"
            val at = maxOf(if (best.local) best.playedAt else 0L, opened.openedAt)
            val away = copies.maxOf { it.awayAt }
            val fraction = if (best.duration >= 5 * 60_000L) (best.position.toFloat() / best.duration).coerceIn(0f, 1f) else 0f
            val finished = best.local && fraction >= FINISHED
            val season = "فصل ${best.season}".takeIf { best.season > 1 }?.let { " • $it" }.orEmpty()
            fun ready(label: String, progress: Float = 0f, tier: Int = 0, onlyOpened: Boolean = false) =
                Placed(ShelfEntry(key, best, label, progress), true, tier, if (tier == 0) at else best.playedAt, onlyOpened)
            fun history(label: String, progress: Float = 0f, putAway: Boolean = false) =
                Placed(ShelfEntry(key, best, label, progress, putAway), false, if (best.local || putAway) 0 else 1,
                    maxOf(best.playedAt, opened.openedAt, away))
            when {
                away > 0L && away >= at -> history(
                    if (finished && best.kind == CatalogKind.MOVIE) "دیده شد" else "خودت کنار گذاشتی", fraction, putAway = true)
                best.playedAt == 0L -> if (recentlyOpened) ready(openedLabel, onlyOpened = true) else null
                !best.local -> when {
                    recentlyOpened -> ready(openedLabel, onlyOpened = true)
                    best.kind == CatalogKind.SERIES -> ready(
                        latest[key]?.let { (s, e) -> "تا قسمت $e" + (" • فصل $s".takeIf { s > 1 }.orEmpty()) + " آمده" }
                            ?: "سریال‌های من", tier = 1)
                    else -> history("از حساب تو")
                }
                best.kind == CatalogKind.MOVIE && finished -> history("دیده شد", 1f)
                best.kind == CatalogKind.SERIES && finished && best.episode > 0 -> {
                    val newest = latest[key]
                    val caughtUp = newest != null && newest.first > 0 && best.season > 0 &&
                        compareValuesBy(best.season to best.episode, newest, { it.first }, { it.second }) >= 0
                    if (caughtUp) history("تا قسمت ${best.episode}$season دیدی", 1f)
                    else if (now - at > IDLE_WINDOW) history("قسمت ${best.episode}$season را دیدی", 1f)
                    else ready("قسمت ${best.episode}$season را دیدی", 1f)
                }
                now - at > IDLE_WINDOW -> history("نیمه‌کاره", fraction)
                best.kind == CatalogKind.SERIES && best.episode > 0 -> ready("ادامهٔ قسمت ${best.episode}$season", fraction)
                fraction > 0f -> ready("${((best.duration - best.position) / 60_000L).coerceAtLeast(1)} دقیقه مانده", fraction)
                else -> ready("ادامه تماشا")
            }
        }.filterNotNull()

        val order = compareBy<Placed> { it.tier }.thenByDescending { it.at }
        val (ready, history) = placed.partition { it.ready }
        var openedCount = 0
        val shelf = ready.sortedWith(order).filter { !it.onlyOpened || openedCount++ < MAX_OPENED }.map { it.entry }
        return Shelves(
            ready = shelf.take(MAX_READY),
            // What no longer fits is not lost.
            history = history.sortedWith(order).map { it.entry } + shelf.drop(MAX_READY)
        )
    }
}

/** Keeps the shelf in the app's own private storage, like the library. */
class ShelfRepository(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "shelf.json"))
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var loaded = false
    private val _data = MutableStateFlow(ShelfData())
    val data: StateFlow<ShelfData> = _data.asStateFlow()

    suspend fun load() = change { it }
    suspend fun observe(sessions: List<PlaybackSession>) = change { Shelf.observe(it, sessions, System.currentTimeMillis()) }
    suspend fun opened(item: SpotlightItem, fromSearch: Boolean) =
        change { Shelf.opened(it, item, fromSearch, System.currentTimeMillis()) }
    suspend fun putAway(key: String, away: Boolean) = change { Shelf.putAway(it, key, away, System.currentTimeMillis()) }
    suspend fun searched(query: String) = change { Shelf.searched(it, query) }
    suspend fun clear() = change { ShelfData() }

    private suspend fun change(edit: (ShelfData) -> ShelfData) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!loaded) {
                _data.value = runCatching {
                    json.decodeFromString<ShelfData>(file.openRead().use { it.reader().readText() })
                }.getOrDefault(ShelfData())
                loaded = true
            }
            val next = edit(_data.value)
            if (next == _data.value) return@withLock
            _data.value = next
            runCatching {
                val output = file.startWrite()
                runCatching { output.write(json.encodeToString(next).toByteArray()); file.finishWrite(output) }
                    .onFailure { file.failWrite(output) }
            }
            Unit
        }
    }
}
