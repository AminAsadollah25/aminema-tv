package com.amin.tvos.data.trailer

import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.UserAgentMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Where a found trailer plays. [page] is always the provider's own page, never a media file. */
internal data class FoundTrailer(
    val provider: String,
    val page: String,
    val videoTitle: String,
    /** The upload's largest picture width; 0 when the provider does not say. */
    val width: Int = 0,
    /** The video calls the title a film or series; such a match always beats a sharper other. */
    val sure: Boolean = false
) {
    fun betterThan(other: FoundTrailer?): Boolean =
        other == null || (sure && !other.sure) || (sure == other.sure && width > other.width)
}

/**
 * Public, signed-out searches for an Iranian title's teaser. No cookie, login or media link is
 * read or sent: Aparat's public search answers with video titles and ids, Namava's public
 * search and title data say whether its own title page has a preview, and Televika's YouTube
 * channel search page lists video titles. Parsing is separate from the network for tests.
 */
internal object IranianTrailerSources {
    const val APARAT = "aparat"
    const val NAMAVA = "namava"
    const val YOUTUBE = "youtube"

    /** The provider answered, with or without a match. */
    data class Answer(val trailer: FoundTrailer?)

    private val json = Json { ignoreUnknownKeys = true }

    // ---------- Aparat ----------

    fun aparatSearchUrl(query: String): String =
        "https://www.aparat.com/etc/api/videoBySearch/text/" + encodePath(query) + "/perpage/8"

    /** The accepted uploads of this teaser, most trustworthy first; only sure ones if any is. */
    fun parseAparat(body: String, title: String, kind: CatalogKind): List<FoundTrailer> {
        val list = runCatching {
            json.parseToJsonElement(body).jsonObject["videobysearch"]?.jsonArray
        }.getOrNull() ?: return emptyList()
        val candidates = list.mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val uid = o.string("uid").takeIf { AparatUid.matches(it) } ?: return@mapNotNull null
            val video = TrailerMatch.Video(
                title = o.string("title"),
                durationSeconds = o.string("duration").toIntOrNull() ?: 0,
                channel = o.string("username"),
                official = o["official"]?.let { it is JsonPrimitive && (it.booleanOrNull == true || it.contentOrNull == "yes") } == true,
                views = o["visit_cnt"]?.let { (it as? JsonPrimitive)?.longOrNull ?: it.jsonPrimitive.contentOrNull?.toLongOrNull() } ?: 0L
            )
            if (TrailerMatch.accepts(title, kind, video)) uid to video else null
        }
        return candidates.sortedByDescending { TrailerMatch.rank(it.second) }
            .map { (uid, video) ->
                FoundTrailer(APARAT, ExternalTrailerPolicy.aparatPage(uid), video.title,
                    sure = TrailerMatch.namesKind(title, video))
            }
            .let { all -> all.filter { it.sure }.ifEmpty { all } }
    }

    fun aparatInfoUrl(page: String): String =
        "https://www.aparat.com/api/fa/v1/video/video/show/videohash/" +
            page.substringAfter("/videohash/").substringBefore('/')

    /** The largest picture width of an upload, 0 when unknown. No media address is read. */
    fun aparatWidth(body: String): Int = runCatching {
        json.parseToJsonElement(body).jsonObject["data"]?.jsonObject?.get("attributes")?.jsonObject
            ?.string("max_width")?.toIntOrNull()
    }.getOrNull() ?: 0

    /**
     * The same teaser is uploaded many times, from 240p to 1080p. Takes the most trustworthy
     * upload that is HD, else the sharpest one. [widthOf] is asked only as far as needed.
     */
    fun sharpest(candidates: List<FoundTrailer>, widthOf: (FoundTrailer) -> Int): FoundTrailer? {
        var best: FoundTrailer? = null
        for (candidate in candidates.distinctBy { it.page }.take(MAX_UPLOADS)) {
            val sized = candidate.copy(width = widthOf(candidate))
            if (sized.width >= HD_WIDTH) return sized
            if (sized.betterThan(best)) best = sized
        }
        return best
    }

    /** 1280 wide, with room for slightly cropped uploads (1276×718). */
    const val HD_WIDTH = 1_200
    /** Below this (240p, 360p) a trailer looks poor on a TV: other providers are asked too. */
    const val POOR_WIDTH = 800
    private const val MAX_UPLOADS = 6

    // ---------- Namava ----------

    fun namavaSearchUrl(query: String): String =
        "https://www.namava.ir/api/v1.0/search/advance?type=all&query=" + encodeQuery(query) + "&pi=1&ps=6"

    data class NamavaHit(val id: String, val page: String, val series: Boolean)

    fun parseNamavaSearch(body: String, title: String, kind: CatalogKind): NamavaHit? {
        val items = runCatching {
            json.parseToJsonElement(body).jsonObject["result"]?.jsonObject
                ?.get("result_items")?.jsonArray?.firstOrNull()?.jsonObject?.get("items")?.jsonArray
        }.getOrNull() ?: return null
        val want = TrailerMatch.key(title)
        for (element in items) {
            val o = element as? JsonObject ?: continue
            val series = o.string("type").equals("Series", ignoreCase = true)
            if (series != (kind == CatalogKind.SERIES)) continue
            if (TrailerMatch.key(o.string("name")) != want) continue
            val id = o.string("id").takeIf { it.all(Char::isDigit) && it.isNotEmpty() } ?: continue
            val page = ExternalTrailerPolicy.namavaPage(o.string("url")) ?: continue
            return NamavaHit(id, page, series)
        }
        return null
    }

    fun namavaDetailUrl(hit: NamavaHit): String =
        "https://www.namava.ir/api/v2.0/medias/${hit.id}/" + if (hit.series) "single-series" else "single-movie"

    /** Only whether the title page carries a preview; the trailer file field is never used. */
    fun namavaHasPreview(body: String): Boolean = runCatching {
        val result = json.parseToJsonElement(body).jsonObject["result"]?.jsonObject ?: return false
        fun present(name: String) = when (val v = result[name]) {
            null -> false
            is JsonArray -> v.isNotEmpty()
            is JsonPrimitive -> v.contentOrNull.orEmpty().isNotBlank() && v.contentOrNull != "null"
            else -> true
        }
        present("trailerVideoUrl") || present("trailerList")
    }.getOrDefault(false)

    // ---------- Televika on YouTube ----------

    const val TELEVIKA_CHANNEL = "UC8OqzlvLE5XJIBfTQfgNrFQ"

    fun youTubeSearchUrl(query: String): String =
        "https://www.youtube.com/channel/$TELEVIKA_CHANNEL/search?query=" + encodeQuery(query)

    private const val INITIAL_DATA = "var ytInitialData = "

    /** (videoId, title, seconds) for every listed video that shows its length. */
    fun youTubeVideos(body: String): List<Triple<String, String, Int>> {
        val start = body.indexOf(INITIAL_DATA).takeIf { it >= 0 }?.plus(INITIAL_DATA.length) ?: return emptyList()
        val end = body.indexOf(";</script>", start).takeIf { it > start } ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(body.substring(start, end)) }.getOrNull()
            ?: return emptyList()
        val out = LinkedHashMap<String, Triple<String, String, Int>>()
        fun text(e: kotlinx.serialization.json.JsonElement?): String {
            val o = e as? JsonObject ?: return ""
            o.string("simpleText").takeIf { it.isNotEmpty() }?.let { return it }
            return (o["runs"] as? JsonArray)?.joinToString("") { (it as? JsonObject)?.string("text").orEmpty() }.orEmpty()
        }
        fun walk(e: kotlinx.serialization.json.JsonElement, depth: Int) {
            if (depth > 40) return
            when (e) {
                is JsonObject -> {
                    val id = e.string("videoId")
                    val title = text(e["title"])
                    val length = text(e["lengthText"])
                    if (YouTubeId.matches(id) && title.isNotEmpty() && length.isNotEmpty() && id !in out) {
                        out[id] = Triple(id, title, seconds(length))
                    }
                    e.values.forEach { walk(it, depth + 1) }
                }
                is JsonArray -> e.forEach { walk(it, depth + 1) }
                else -> Unit
            }
        }
        walk(root, 0)
        return out.values.toList()
    }

    fun parseYouTube(body: String, titles: List<String>, kind: CatalogKind): FoundTrailer? {
        if (!body.contains(TELEVIKA_CHANNEL)) return null
        for ((id, videoTitle, length) in youTubeVideos(body)) {
            val video = TrailerMatch.Video(videoTitle, length, "televikacom", official = true)
            // The channel names every video in Persian and English, so Latin titles are safe here.
            if (titles.any { TrailerMatch.accepts(it, kind, video, allowLatin = true) }) {
                return FoundTrailer(YOUTUBE, ExternalTrailerPolicy.youTubePage(id), videoTitle)
            }
        }
        return null
    }

    // ---------- network ----------

    /** Searches in order Aparat, Namava, Televika YouTube. Null when every provider failed. */
    fun find(titles: List<String>, kind: CatalogKind): Answer? {
        val persian = titles.filter(TrailerMatch::hasPersian).distinctBy(TrailerMatch::key)
        var answered = false
        val kindWord = if (kind == CatalogKind.SERIES) "سریال" else "فیلم"
        var poor: FoundTrailer? = null
        val seen = HashSet<String>()
        for (name in persian) {
            for (query in listOf("تیزر $kindWord $name", "تیزر $name")) {
                val body = get(aparatSearchUrl(query)) ?: continue
                answered = true
                val fresh = parseAparat(body, name, kind).filter { seen.add(it.page) }
                val best = sharpest(fresh) { get(aparatInfoUrl(it.page))?.let(::aparatWidth) ?: 0 } ?: continue
                if (!best.betterThan(poor)) continue
                if (best.width >= HD_WIDTH) return Answer(best)
                poor = best
            }
        }
        if (poor != null && poor.width >= POOR_WIDTH) return Answer(poor)
        for (name in persian) {
            val body = get(namavaSearchUrl(name)) ?: continue
            answered = true
            val hit = parseNamavaSearch(body, name, kind) ?: continue
            val detail = get(namavaDetailUrl(hit)) ?: continue
            if (namavaHasPreview(detail)) return Answer(FoundTrailer(NAMAVA, hit.page, name))
        }
        val names = titles.distinctBy(TrailerMatch::key).take(2)
        for (name in names) {
            val body = get(youTubeSearchUrl(name)) ?: continue
            answered = true
            parseYouTube(body, titles, kind)?.let { return Answer(it) }
        }
        // A soft trailer is still better than none.
        return if (answered) Answer(poor) else null
    }

    private fun get(url: String): String? = runCatching {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = true
            connection.connectTimeout = 5_000
            connection.readTimeout = 8_000
            connection.setRequestProperty("User-Agent", UserAgentMode.DESKTOP.value)
            connection.setRequestProperty("Accept-Language", "fa-IR,fa;q=0.9,en;q=0.5")
            if (connection.responseCode != 200) return@runCatching null
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buffer = CharArray(8_192)
                val out = StringBuilder()
                while (out.length < 1_500_000) {
                    val n = reader.read(buffer)
                    if (n < 0) break
                    out.append(buffer, 0, n)
                }
                out.toString()
            }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private val AparatUid = Regex("[A-Za-z0-9]{4,12}")
    private val YouTubeId = Regex("[A-Za-z0-9_-]{11}")

    private fun JsonObject.string(name: String): String =
        (this[name] as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun encodeQuery(text: String) = URLEncoder.encode(text, "UTF-8")
    private fun encodePath(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    private fun seconds(text: String): Int =
        text.split(':').fold(0) { acc, part -> acc * 60 + (part.toIntOrNull() ?: 0) }

}
