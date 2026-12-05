package com.amin.tvos.data

import java.net.URI

/** Only the provider's ordinary trailer page, never its expiring media-file URL. */
internal object FilmRoozPromoPolicy {
    private val page = Regex("""/trailer/play/[0-9]+/[a-zA-Z0-9_-]+/?""")
    private val film = Regex("""/post/film/([0-9]+)(?:/.*)?""")
    private val art = Regex("""/img/([0-9]+)-([0-9]+)/[a-zA-Z0-9._-]+""")

    fun trailerUrl(raw: String, serviceUrl: String): String? =
        sameOrigin(raw, serviceUrl)?.takeIf { uri ->
            uri.rawQuery == null && uri.rawFragment == null && page.matches(uri.rawPath)
        }?.toString()

    fun titlePage(raw: String, serviceUrl: String): String? =
        sameOrigin(raw, serviceUrl)?.takeIf { uri ->
            uri.rawQuery == null && uri.rawFragment == null && film.matches(uri.rawPath)
        }?.toString()

    private val anchorHref = Regex("""<a\b[^>]*?\shref\s*=\s*(['"])([^'"]+)\1""", RegexOption.IGNORE_CASE)

    fun findTrailerPage(html: String, pageUrl: String, serviceUrl: String): String? {
        val base = parse(pageUrl) ?: return null
        if (titlePage(pageUrl, serviceUrl) == null) return null
        return anchorHref.findAll(html)
            .map { it.groupValues[2] }
            .filter { it.contains("/trailer/play/") }
            .mapNotNull { raw -> runCatching { base.resolve(raw).toString() }.getOrNull() }
            .firstNotNullOfOrNull { trailerUrl(it, serviceUrl) }
    }

    fun filmKey(url: String): String? = parse(url)?.let { uri ->
        val id = film.matchEntire(uri.rawPath.orEmpty())?.groupValues?.get(1) ?: return@let null
        uri.host?.lowercase()?.let { "$it:$id" }
    }

    fun backdropUrl(raw: String, serviceUrl: String): String? =
        sameOrigin(raw, serviceUrl)?.takeIf { uri ->
            val match = art.matchEntire(uri.rawPath.orEmpty()) ?: return@takeIf false
            val width = match.groupValues[1].toIntOrNull() ?: return@takeIf false
            val height = match.groupValues[2].toIntOrNull() ?: return@takeIf false
            uri.rawQuery == null && uri.rawFragment == null &&
                width >= 480 && height >= 250 && width.toFloat() / height in 1.4f..2.2f
        }?.toString()

    private fun sameOrigin(raw: String, serviceUrl: String): URI? {
        val candidate = parse(raw) ?: return null
        val service = parse(serviceUrl) ?: return null
        if (candidate.host == null || !candidate.host.equals(service.host, true) ||
            effectivePort(candidate) != effectivePort(service)) return null
        return candidate
    }

    private fun effectivePort(uri: URI): Int = if (uri.port < 0) 443 else uri.port

    private fun parse(url: String): URI? =
        runCatching { URI(url) }.getOrNull()?.takeIf {
            it.scheme.equals("https", true) && it.rawUserInfo == null
        }
}
