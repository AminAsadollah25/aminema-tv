package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.CatalogSection
import com.amin.tvos.data.model.TitleMetadata
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Where else a person has played, from Wikidata's open data. FilmRooz's own person archive is
 * still the first choice; this answers for everyone FilmRooz gave no profile for, who until now
 * only showed the title the viewer came from.
 */
object PersonFilmography {
    data class Work(
        val id: String, val title: String, val persianTitle: String, val year: String,
        val imdbId: String, val kind: CatalogKind, val acted: Boolean, val directed: Boolean
    ) {
        /** Shown and searched under: Persian for Iranian work, the original name otherwise. */
        val name: String get() = title.ifBlank { persianTitle }
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val qid = Regex("Q[0-9]{1,12}")
    private val seriesKinds = setOf("Q5398426", "Q1259759", "Q526877", "Q15416", "Q21232614", "Q63952888",
        "Q581714", "Q117467246", "Q7725310")
    /** Single episodes, clips, trailers, games and announced-only projects are not titles to list. */
    private val notTitles = setOf("Q21191270", "Q193977", "Q622550", "Q7889", "Q18011172", "Q21664088", "Q1983062")

    /** [person] is a Wikidata id when the title's credits came from there, else "". */
    suspend fun load(name: String, person: String, fromTitle: String): List<Work> = withContext(Dispatchers.IO) {
        runCatching {
            val people = if (qid.matches(person)) listOf(person) else find(name)
            if (people.isEmpty()) return@runCatching emptyList()
            val body = get("https://query.wikidata.org/sparql", mapOf("format" to "json", "query" to query(people)))
                ?: return@runCatching emptyList()
            choose(parse(body), people, fromTitle)
        }.getOrDefault(emptyList())
    }

    private fun find(name: String): List<String> {
        val wanted = CanonicalText.normalizeTitle(name)
        if (wanted.isBlank()) return emptyList()
        val language = if (name.any { it in '\u0600'..'\u06ff' }) "fa" else "en"
        val body = get("https://www.wikidata.org/w/api.php", mapOf("action" to "wbsearchentities", "search" to name,
            "language" to language, "uselang" to language, "limit" to "7", "format" to "json")) ?: return emptyList()
        return candidates(body, wanted)
    }

    /** Only people whose name or alias is exactly the one asked for. */
    internal fun candidates(body: String, wanted: String): List<String> =
        json.parseToJsonElement(body).jsonObject["search"]?.jsonArray.orEmpty().mapNotNull { row ->
            val entry = row.jsonObject
            val names = listOfNotNull(entry["label"]?.jsonPrimitive?.contentOrNull,
                entry["match"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull)
            entry["id"]?.jsonPrimitive?.contentOrNull?.takeIf { id ->
                qid.matches(id) && names.any { CanonicalText.normalizeTitle(it) == wanted }
            }
        }.take(4)

    private fun query(people: List<String>) = """
        SELECT ?p ?w (SAMPLE(?en0) AS ?en) (SAMPLE(?fa0) AS ?fa) (SAMPLE(?i) AS ?imdb) (MIN(YEAR(?d)) AS ?y)
        (GROUP_CONCAT(DISTINCT STRAFTER(STR(?c),"entity/")) AS ?kinds) (MAX(?dir) AS ?directed) (MAX(?act) AS ?acted) WHERE {
        VALUES ?p { ${people.joinToString(" ") { "wd:$it" }} }
        { ?w wdt:P161|wdt:P725 ?p . BIND(1 AS ?act) } UNION { ?w wdt:P57 ?p . BIND(1 AS ?dir) }
        OPTIONAL{?w wdt:P31 ?c} OPTIONAL{?w wdt:P345 ?i} OPTIONAL{?w wdt:P577|wdt:P580 ?d}
        OPTIONAL{?w rdfs:label ?en0 FILTER(LANG(?en0)="en")} OPTIONAL{?w rdfs:label ?fa0 FILTER(LANG(?fa0)="fa")}
        } GROUP BY ?p ?w LIMIT 500""".trimIndent()

    internal fun parse(body: String): Map<String, List<Work>> =
        json.parseToJsonElement(body).jsonObject["results"]!!.jsonObject["bindings"]!!.jsonArray.mapNotNull { row ->
            fun text(key: String) = row.jsonObject[key]?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val kinds = text("kinds").split(' ').filter { it.isNotBlank() }.toSet()
            if (kinds.any { it in notTitles }) return@mapNotNull null
            val work = Work(
                id = text("w").substringAfterLast('/'), title = plain(text("en")), persianTitle = plain(text("fa")),
                year = text("y").filter { it.isDigit() }, imdbId = text("imdb").takeIf { it.startsWith("tt") }.orEmpty(),
                kind = if (kinds.any { it in seriesKinds }) CatalogKind.SERIES else CatalogKind.MOVIE,
                acted = text("acted") == "1", directed = text("directed") == "1"
            )
            if (work.name.isBlank() || !qid.matches(work.id)) null else text("p").substringAfterLast('/') to work
        }.groupBy({ it.first }, { it.second })

    /** «بلیت بهشت (فیلم ۲۰۲۲)» is Wikidata's own way of telling namesakes apart. */
    private fun plain(label: String) = label.replace(Regex("\\s*\\([^)]*\\)\\s*$"), "").trim()

    /** Namesakes: the one who is in the title the viewer came from, else the one with most work. */
    internal fun choose(byPerson: Map<String, List<Work>>, people: List<String>, fromTitle: String): List<Work> {
        val from = CanonicalText.normalizeTitle(fromTitle)
        val sure = people.firstOrNull { id ->
            from.isNotBlank() && byPerson[id].orEmpty().any {
                CanonicalText.normalizeTitle(it.title) == from || CanonicalText.normalizeTitle(it.persianTitle) == from
            }
        }
        return byPerson[sure ?: people.maxByOrNull { byPerson[it].orEmpty().size }].orEmpty()
    }

    /** The library's own copies of these works: same IMDb id, or same kind, name and (±1) year. */
    class Library(sections: List<CatalogSection>, metadata: Map<String, TitleMetadata>) {
        private val byImdb = HashMap<String, CatalogItem>()
        private val byName = HashMap<String, MutableList<CatalogItem>>()

        init {
            for (section in sections) for (list in listOf(section.all, section.movies, section.series,
                section.curatedMovies, section.popularSeries)) for (item in list) {
                val imdb = item.imdbId.ifBlank {
                    metadata[ContentMetadataPolicy.canonicalContentUrl(item.contentUrl)]?.imdbId.orEmpty()
                }
                if (imdb.isNotBlank()) byImdb.putIfAbsent(imdb, item)
                for (name in setOf(item.title, item.sourceTitle)) {
                    val key = CanonicalText.normalizeTitle(name)
                    if (key.isNotBlank()) byName.getOrPut("${item.kind}:$key") { mutableListOf() }.add(item)
                }
            }
        }

        fun find(work: Work): CatalogItem? = byImdb[work.imdbId.ifBlank { "-" }]
            ?: listOf(work.title, work.persianTitle).firstNotNullOfOrNull { name ->
                val key = CanonicalText.normalizeTitle(name)
                if (key.isBlank()) null else byName["${work.kind}:$key"]?.firstOrNull { sameYear(it, work) }
            }

        private fun sameYear(item: CatalogItem, work: Work): Boolean {
            val a = item.year.filter { it.isDigit() }.toIntOrNull() ?: return work.kind == CatalogKind.SERIES
            val b = work.year.toIntOrNull() ?: return false
            // Iranian sites write the Persian year; a series may carry its latest season's year.
            val year = if (a in 1300..1500) a + 621 else a
            return if (work.kind == CatalogKind.SERIES) year >= b - 1 else kotlin.math.abs(year - b) <= 1
        }
    }

    /** A work no source has in its cached list yet; opening it searches every site by name. */
    fun placeholder(work: Work) = CatalogItem(
        title = if (work.title.isBlank() || work.persianTitle.isNotBlank() && work.imdbId.isBlank()) work.persianTitle.ifBlank { work.title } else work.title,
        kind = work.kind, contentUrl = "$PLACEHOLDER${work.id}", posterUrl = "", serviceId = "", year = work.year,
        imdbId = work.imdbId
    )

    const val PLACEHOLDER = "aminema-search:"

    private fun get(base: String, parameters: Map<String, String>): String? {
        val query = parameters.entries.joinToString("&") { (key, value) -> "$key=${URLEncoder.encode(value, "UTF-8")}" }
        val connection = URL("$base?$query").openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 6_000
            connection.readTimeout = 12_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "Aminema Android TV metadata")
            if (connection.responseCode != 200) null
            else connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
