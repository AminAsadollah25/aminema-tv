package com.amin.tvos.data

import java.net.URI

/** Only the provider's ordinary trailer page, never its expiring media-file URL. */
internal object FilmRoozPromoPolicy {
    private val page = Regex("""/trailer/play/[0-9]+/[a-zA-Z0-9_-]+/?""")
    // Film and series title pages both link their trailer the same way (verified on the site).
    private val film = Regex("""/post/(film|series)/([0-9]+)(?:/.*)?""")
    // Wide art lives in /img/W-H/<file> (banners, the play page) or /img/W-H/trailer/<file>.
    private val art = Regex("""/img/([0-9]+)-([0-9]+)/(?:[a-z]+/)?[a-zA-Z0-9._-]+""")
    // The title's own play page: /stream/<stream id>/<title id>/ (the site's play buttons).
    private val stream = Regex("""/stream/([0-9]+)/([0-9]+)/""")
    // A title page as the trailer surface: one exact id plus an optional slug (never . or ..).
    private val inlinePage = Regex("""/post/(film|series)/[0-9]+(?:/(?!\.{1,2}(?:/|$))[^/]+)?/?""")
    // The page's own trailer player (JW "ap_box", flagged issettrailer) and its still image.
    private val playerImage =
        Regex("""\bimage\s*:\s*["']((?:https://[^/"']+)?/img/[0-9]+-[0-9]+/(?:[a-z]+/)?[a-zA-Z0-9._-]+)["']""")

    fun trailerUrl(raw: String, serviceUrl: String): String? =
        sameOrigin(raw, serviceUrl)?.takeIf { uri ->
            uri.rawQuery == null && uri.rawFragment == null && page.matches(uri.rawPath)
        }?.toString()

    /**
     * Where Home and the title page may play a trailer: the provider's trailer page, or a title
     * page that carries the same trailer player itself (many titles have no separate link).
     */
    fun playableTrailerUrl(raw: String, serviceUrl: String): String? =
        trailerUrl(raw, serviceUrl) ?: sameOrigin(raw, serviceUrl)?.takeIf { uri ->
            uri.rawQuery == null && uri.rawFragment == null && inlinePage.matches(uri.rawPath.orEmpty())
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
            ?: pageUrl.takeIf { hasInlineTrailer(html) }?.let { playableTrailerUrl(it, serviceUrl) }
    }

    /** The title page plays its own trailer when it sets up the trailer player. */
    fun hasInlineTrailer(html: String): Boolean =
        html.contains("issettrailer") && html.contains("jwplayer(\"ap_box\")")

    /**
     * A player's landscape picture: on the play page the poster shown before play (the same
     * picture the site uses for its banners), on the title page the trailer's still.
     */
    fun findBackdrop(html: String, pageUrl: String, serviceUrl: String): String? {
        val base = parse(pageUrl) ?: return null
        if (titlePage(pageUrl, serviceUrl) == null && streamPage(pageUrl, serviceUrl) == null) return null
        return playerImage.findAll(html)
            .mapNotNull { runCatching { base.resolve(it.groupValues[1]).toString() }.getOrNull() }
            .firstNotNullOfOrNull { backdropUrl(it, serviceUrl) }
    }

    /**
     * The play page of this title, as its own play buttons open it (lowest quality; only the
     * page is read for its poster, never its media). Null unless the link names this title id.
     */
    fun findStreamPage(html: String, pageUrl: String, serviceUrl: String): String? {
        val page = titlePage(pageUrl, serviceUrl) ?: return null
        val titleId = film.matchEntire(parse(page)?.rawPath.orEmpty())?.groupValues?.get(2) ?: return null
        val match = stream.findAll(html).firstOrNull { it.groupValues[2] == titleId } ?: return null
        return parse(serviceUrl)?.resolve("/stream/${match.groupValues[1]}/$titleId/?lang=original&h=480")
            ?.toString()?.let { streamPage(it, serviceUrl) }
    }

    private fun streamPage(raw: String, serviceUrl: String): String? =
        sameOrigin(raw, serviceUrl)?.takeIf { uri ->
            uri.rawFragment == null && stream.matches(uri.rawPath.orEmpty()) &&
                (uri.rawQuery == null || uri.rawQuery.matches(Regex("""lang=original&h=[0-9]{3,4}""")))
        }?.toString()

    fun filmKey(url: String): String? = parse(url)?.let { uri ->
        val match = film.matchEntire(uri.rawPath.orEmpty()) ?: return@let null
        val kind = match.groupValues[1]
        val id = match.groupValues[2]
        // Film and series ids are separate number spaces: the kind stays in the key.
        uri.host?.lowercase()?.let { if (kind == "film") "$it:$id" else "$it:$kind:$id" }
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
