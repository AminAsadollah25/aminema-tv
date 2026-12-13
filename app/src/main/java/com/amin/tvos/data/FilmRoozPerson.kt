package com.amin.tvos.data

import android.webkit.CookieManager
import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import com.amin.tvos.data.model.UserAgentMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/** What the person did on one title, as FilmRooz words it under the title's card. */
data class PersonCredit(
    val item: CatalogItem,
    /** "Max" for an actor's character, or the Persian job title ("کارگردان و تهیه کننده"). */
    val role: String = "",
    val acted: Boolean = false,
    val directed: Boolean = false,
    /** FilmRooz lists the title but has no copy of it ("ناموجود"). */
    val available: Boolean = true
)

/** One numbered page of `/archive/person/<id>/<slug>/`: eight titles, newest first. */
data class PersonPage(
    val name: String = "",
    /** The large portrait; only page 1 carries it. */
    val portraitUrl: String = "",
    val credits: List<PersonCredit> = emptyList(),
    /** Highest page number the pager links to (1 when there is no pager). */
    val lastPage: Int = 1
)

/**
 * FilmRooz person pages. Only the site's ordinary HTML archive page is read, with the same
 * session and browser identity the trailer lookup already uses; no media, player or stream URL.
 */
object FilmRoozPerson {
    private val profilePath = Regex("""/archive/person/([0-9]+)/([a-zA-Z0-9%._-]+)/?(?:([0-9]+)/?)?""")

    /** The canonical page-1 URL for a FilmRooz profile, or null when it is not one. */
    fun profileUrl(raw: String, serviceUrl: String): String? {
        val uri = sameOrigin(raw, serviceUrl) ?: return null
        if (uri.rawQuery != null || uri.rawFragment != null) return null
        val match = profilePath.matchEntire(uri.rawPath.orEmpty()) ?: return null
        val (id, slug) = match.destructured
        if (slug == "." || slug == "..") return null
        return URI("https", uri.rawAuthority, "/archive/person/$id/$slug/", null, null).toString()
    }

    fun pageUrl(profile: String, number: Int): String =
        if (number <= 1) profile else profile.trimEnd('/') + "/$number/"

    fun parse(html: String, pageUrl: String, serviceUrl: String): PersonPage {
        val base = runCatching { URI(pageUrl) }.getOrNull() ?: return PersonPage()
        fun absolute(raw: String) = runCatching { base.resolve(raw.trim()).toString() }.getOrNull()
        val name = titleName.find(html)?.groupValues?.get(1)?.let(::decode)?.trim().orEmpty()
        val portrait = portraitImage.find(html)?.groupValues?.get(1)?.let(::absolute)
            ?.takeIf { sameOrigin(it, serviceUrl) != null }.orEmpty()
        val credits = html.split(CARD).drop(1).mapNotNull { card -> credit(card, ::absolute, serviceUrl) }
            .distinctBy { it.item.contentUrl }
        val own = profilePath.find(base.rawPath.orEmpty())
        val last = if (own == null) 1 else Regex(
            """/archive/person/${own.groupValues[1]}/[^/'"]+/([0-9]+)/"""
        ).findAll(html).mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: 1
        val current = own?.groupValues?.get(3)?.toIntOrNull() ?: 1
        return PersonPage(name, portrait, credits, maxOf(last, current))
    }

    private fun credit(card: String, absolute: (String) -> String?, serviceUrl: String): PersonCredit? {
        val heading = cardTitle.find(card) ?: return null
        val url = absolute(heading.groupValues[1])
            ?.let { FilmRoozPromoPolicy.titlePage(it, serviceUrl) } ?: return null
        val kind = if ("/post/series/" in url) CatalogKind.SERIES else CatalogKind.MOVIE
        val label = decode(heading.groupValues[2]).trim()
        val year = trailingYear.find(label)?.groupValues?.get(1).orEmpty()
        val title = label.replace(trailingYear, "").trim().ifBlank { return null }
        val poster = posterImage.find(card)?.groupValues?.get(1)?.let(absolute)
            ?.takeIf { sameOrigin(it, serviceUrl) != null }.orEmpty()
        val roleLine = roleBox.find(card)?.groupValues?.get(1)?.let { decode(it.replace(tags, "")) }
            ?.replace(Regex("""\s+"""), " ")?.trim().orEmpty()
        val acting = roleLine.substringAfter(" as ", "").trim()
        val job = roleLine.substringAfter(" / ", "").trim()
        val dubbed = card.contains(DUB_BADGE)
        val runtimeText = runtime.find(card)?.groupValues?.get(1)?.trim().orEmpty()
        return PersonCredit(
            item = CatalogItem(
                title = title, kind = kind, contentUrl = url, posterUrl = poster, serviceId = "filmrooz",
                year = year, rating = rating.find(card)?.groupValues?.get(1)?.let(::latinDigits).orEmpty(),
                runtime = runtimeText, hasPersianDub = dubbed,
                hasPersianSubtitle = card.contains("fa-closed-captioning"),
                sourceTitle = label
            ),
            role = acting.ifBlank { job },
            acted = acting.isNotBlank(),
            directed = job.contains("کارگردان"),
            available = !card.contains("ناموجود")
        )
    }

    /** Reads one page with the signed-in FilmRooz session; null when the site did not answer. */
    suspend fun load(profile: String, number: Int, serviceUrl: String): PersonPage? = withContext(Dispatchers.IO) {
        val url = profileUrl(profile, serviceUrl)?.let { pageUrl(it, number) } ?: return@withContext null
        runCatching {
            val session = CookieManager.getInstance().getCookie(url).orEmpty()
            if (session.isBlank()) return@runCatching null
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                // A redirect must never forward the session cookie to another page.
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 5_000
                connection.readTimeout = 8_000
                connection.setRequestProperty("User-Agent", UserAgentMode.DESKTOP.value)
                connection.setRequestProperty("Cookie", session)
                connection.setRequestProperty("Accept", "text/html")
                if (connection.responseCode != 200) return@runCatching null
                val html = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    val buffer = CharArray(8_192)
                    val out = StringBuilder()
                    while (out.length < 600_000) {
                        val count = reader.read(buffer)
                        if (count < 0) break
                        out.append(buffer, 0, count)
                    }
                    out.toString()
                }
                parse(html, url, serviceUrl)
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    private fun sameOrigin(raw: String, serviceUrl: String): URI? {
        val candidate = https(raw) ?: return null
        val service = https(serviceUrl) ?: return null
        if (candidate.host == null || !candidate.host.equals(service.host, true)) return null
        if ((if (candidate.port < 0) 443 else candidate.port) != (if (service.port < 0) 443 else service.port)) return null
        return candidate
    }

    private fun https(url: String): URI? = runCatching { URI(url.trim()) }.getOrNull()
        ?.takeIf { it.scheme.equals("https", true) && it.rawUserInfo == null }

    private fun decode(value: String) = value
        .replace("&amp;", "&").replace("&#039;", "'").replace("&#39;", "'")
        .replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")

    private fun latinDigits(value: String) = buildString {
        value.trim().forEach { c ->
            append(when (c) { in '۰'..'۹' -> '0' + (c - '۰'); in '٠'..'٩' -> '0' + (c - '٠'); '٫' -> '.'; else -> c })
        }
    }

    private const val CARD = "postMeta\">"
    private const val DUB_BADGE = "<span class='badge badge-gray'>دوبله</span>"
    private val titleName = Regex("""<title>[^<]*?فیلم های\s+([^<]+?)(?:\s+-\s+صفحه\s+[0-9]+)?\s*</title>""")
    private val portraitImage = Regex("""["'(]((?:https://[^/"')]+)?/img/[0-9]+-[0-9]+/cast/[a-zA-Z0-9._%-]+)""")
    private val cardTitle = Regex("""<h3[^>]*>\s*<a href="([^"]+)"[^>]*>([^<]+)""")
    private val posterImage = Regex("""data-src="(/img/[0-9]+-[0-9]+/[a-zA-Z0-9._-]+)"""")
    private val roleBox = Regex("""<div class='col-12 mt-2 p-2 text-center ltr bg-light'>(.*?)</div>""", RegexOption.DOT_MATCHES_ALL)
    private val rating = Regex("""fa-star'></i>\s*([۰-۹0-9.٫]+)\s*از""")
    private val runtime = Regex("""fa-hourglass-half"[^>]*></i>\s*([^<]+)""")
    private val trailingYear = Regex("""\s*\(([0-9]{4})\)\s*$""")
    private val tags = Regex("""<[^>]+>""")
}
