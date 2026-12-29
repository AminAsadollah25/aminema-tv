package com.amin.tvos.data

import android.content.Context
import android.util.AtomicFile
import com.amin.tvos.browser.FarsiLandPolicy
import com.amin.tvos.data.model.UserAgentMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The newest episode of one Iranian series, as FarsiLand published it. Page addresses only. */
@Serializable
data class NewEpisode(
    val pageUrl: String,
    val seriesUrl: String,
    val title: String,
    val season: Int = 0,
    val number: Int,
    val isFinal: Boolean = false,
    val publishedAt: Long,
    val imageUrl: String = "",
    val posterUrl: String = "",
    /** The site's picture is sometimes a portrait poster; 0 for lists saved before this was read. */
    val imageWidth: Int = 0,
    val imageHeight: Int = 0
) {
    /** Good enough to fill the wide slideshow. */
    val hasWideImage: Boolean
        get() = imageUrl.isNotBlank() && (imageWidth == 0 || imageWidth >= 960 && imageWidth * 10 >= imageHeight * 14)

    val label: String get() = "قسمت $number"
}

/** What an ordinary episode address says: `/episodes/eshghe-abadi-se04-ep08/`. */
data class EpisodePage(val series: String, val season: Int, val number: Int, val isFinal: Boolean) {
    companion object {
        private val pattern =
            Regex("^/episodes/([a-z0-9-]+?)(?:-(?:se|s)0*(\\d{1,2}))?-ep(?:isode)?-?0*(\\d{1,4})(-final(?:-episode)?)?(?:-\\d)?/?$")

        fun parse(url: String): EpisodePage? {
            if (!FarsiLandPolicy.isEpisode(url)) return null
            val match = pattern.matchEntire(runCatching { URI(url).path.lowercase() }.getOrNull() ?: return null) ?: return null
            val number = match.groupValues[3].toIntOrNull()?.takeIf { it > 0 } ?: return null
            return EpisodePage(match.groupValues[1], match.groupValues[2].toIntOrNull() ?: 0, number,
                match.groupValues[4].isNotEmpty())
        }
    }
}

/** Reads the site's own public listing. Pure, for tests. */
internal object NewEpisodesParser {
    /** Older than this is no longer "new". */
    const val WINDOW_MS = 21L * 24 * 60 * 60 * 1000
    const val MAX = 16
    private val json = Json { ignoreUnknownKeys = true }
    private val finale = Regex("final episode|قسمت آخر", RegexOption.IGNORE_CASE)
    private val heading = Regex("<h2[^>]*>(.*?)</h2>", RegexOption.DOT_MATCHES_ALL)
    private val persian = Regex("[\\u0600-\\u06ff]{2}")

    private fun JsonObject.text(vararg path: String): String {
        var node: JsonElement = this
        for (key in path) node = (node as? JsonObject)?.get(key) ?: return ""
        return runCatching { node.jsonPrimitive.contentOrNull }.getOrNull().orEmpty()
    }

    private fun imageSize(row: JsonObject, side: String): Int = runCatching {
        row["yoast_head_json"]!!.jsonObject["og_image"]!!.jsonArray.first().jsonObject.text(side).toInt()
    }.getOrDefault(0)

    private fun image(row: JsonObject): String = runCatching {
        row["yoast_head_json"]!!.jsonObject["og_image"]!!.jsonArray.first().jsonObject.text("url")
    }.getOrDefault("").takeIf { it.startsWith("https://farsiland.com/wp-content/") }.orEmpty()

    /** One card per series: its newest episode. */
    fun episodes(body: String, now: Long): List<NewEpisode> = json.parseToJsonElement(body).jsonArray
        .mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val url = row.text("link")
            val page = EpisodePage.parse(url) ?: return@mapNotNull null
            val at = runCatching {
                java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.ROOT)
                    .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.parse(row.text("date_gmt"))!!.time
            }.getOrNull() ?: return@mapNotNull null
            if (now - at > WINDOW_MS) return@mapNotNull null
            val name = row.text("title", "rendered")
            NewEpisode(url, "https://farsiland.com/tvshows/${page.series}/",
                title = name.replace(Regex("\\s+(?:SE?\\d+\\s+)?EP\\s*\\d+.*$", RegexOption.IGNORE_CASE), "").trim(),
                season = page.season, number = page.number,
                isFinal = page.isFinal || finale.containsMatchIn(name), publishedAt = at, imageUrl = image(row),
                imageWidth = imageSize(row, "width"), imageHeight = imageSize(row, "height"))
        }
        .groupBy { it.seriesUrl }
        .map { (_, list) -> list.maxWith(compareBy({ it.season }, { it.number }, { it.publishedAt })) }
        .sortedByDescending { it.publishedAt }
        .take(MAX)

    /** Series pages that really exist, with their portrait poster. */
    fun posters(body: String): Map<String, String> = json.parseToJsonElement(body).jsonArray
        .mapNotNull { it as? JsonObject }.filter { it.text("slug").isNotBlank() }
        .associate { "https://farsiland.com/tvshows/${it.text("slug")}/" to image(it) }

    /** «Taxi / تاکسی» → «تاکسی». Empty when the page has no Persian name. */
    fun persianName(html: String): String = heading.findAll(html).take(6)
        .flatMap { it.groupValues[1].replace(Regex("<[^>]+>"), " ").split('/').asSequence() }
        .map { it.replace(Regex("\\s+"), " ").trim() }
        .firstOrNull { it.length in 2..100 && persian.containsMatchIn(it) && '\ufffd' !in it && "قسمت" !in it }.orEmpty()
}

/** Signed-out public listing only: no cookies, no player pages. The last answer stays usable offline. */
class NewEpisodesRepository(context: Context) {
    @Serializable
    private data class Saved(val checkedAt: Long = 0L, val episodes: List<NewEpisode> = emptyList(),
                             val names: Map<String, String> = emptyMap())

    private val file = AtomicFile(File(context.filesDir, "new_episodes.json"))
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var saved: Saved? = null
    private var attemptAt = 0L
    private val _episodes = MutableStateFlow<List<NewEpisode>>(emptyList())
    val episodes: StateFlow<List<NewEpisode>> = _episodes.asStateFlow()

    suspend fun load() {
        withContext(Dispatchers.IO) { mutex.withLock { read() } }
    }

    private fun read(): Saved = saved ?: runCatching {
        json.decodeFromString<Saved>(file.openRead().use { it.reader().readText() })
    }.getOrDefault(Saved()).also { saved = it; publish(it) }

    private fun publish(value: Saved) {
        val now = System.currentTimeMillis()
        _episodes.value = value.episodes.filter { now - it.publishedAt <= NewEpisodesParser.WINDOW_MS }
    }

    /** [knownNames]: Persian titles the catalogue already has, by series page. */
    suspend fun refresh(knownNames: Map<String, String>, force: Boolean = false) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val before = read()
            val now = System.currentTimeMillis()
            if (!force && (now - before.checkedAt < STALE_MS || now - attemptAt < RETRY_MS)) return@withLock
            attemptAt = now
            runCatching {
                val found = NewEpisodesParser.episodes(get("$API/episodes?per_page=60&_fields=date_gmt,link,title,yoast_head_json.og_image"), now)
                if (found.isEmpty()) return@withLock
                val slugs = found.joinToString(",") { it.seriesUrl.trimEnd('/').substringAfterLast('/') }
                val posters = NewEpisodesParser.posters(get("$API/tvshows?per_page=50&_fields=slug,yoast_head_json.og_image&slug=$slugs"))
                val names = before.names.toMutableMap()
                val listed = found.filter { it.seriesUrl in posters }.map { episode ->
                    val key = ContentMetadataPolicy.canonicalContentUrl(episode.seriesUrl)
                    val name = knownNames[key] ?: FarsiLandNames.of(key)?.title ?: names[key] ?: runCatching {
                        NewEpisodesParser.persianName(get(episode.seriesUrl)).also { names[key] = it }
                    }.getOrDefault("")
                    episode.copy(title = name.ifBlank { episode.title }, posterUrl = posters[episode.seriesUrl].orEmpty())
                }
                Saved(now, listed, names.entries.toList().takeLast(200).associate { it.key to it.value })
            }.onSuccess { next ->
                saved = next
                publish(next)
                val output = file.startWrite()
                runCatching { output.write(json.encodeToString(next).toByteArray()); file.finishWrite(output) }
                    .onFailure { file.failWrite(output) }
            }.onFailure { android.util.Log.d("AminNewEpisodes", "refresh failed: ${it.javaClass.simpleName}") }
        }
    }

    private fun get(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", UserAgentMode.DESKTOP.value)
        }
        try {
            check(connection.responseCode == 200)
            return connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    check(output.size() + n <= 1_500_000)
                    output.write(buffer, 0, n)
                }
                output.toString("UTF-8")
            }
        } finally { connection.disconnect() }
    }

    private companion object {
        const val API = "https://farsiland.com/wp-json/wp/v2"
        const val STALE_MS = 30L * 60 * 1000
        const val RETRY_MS = 2L * 60 * 1000
    }
}
