package com.amin.tvos.data

import java.net.URI

/** Recovery opens only the provider's ordinary series detail page. */
internal object EpisodeSourceFallback {
    private val knownTitlePath = Regex(
        """/(?:medias/series/[0-9]+|tvshows/[^/]+|post/series/[^/]+|fa/shows/[^/]+)/?"""
    )
    private val myMovizTitlePath = Regex("/tvshows/[0-9]+/[a-z0-9][a-z0-9-]*/?", RegexOption.IGNORE_CASE)
    private val mediaExtension = Regex("""\.(?:mp4|m3u8|mpd|mkv|webm|mov|zip)/?$""", RegexOption.IGNORE_CASE)

    fun titlePage(url: String, providerUrl: String?): String? = runCatching {
        val source = URI(providerUrl ?: return null)
        val page = URI(url)
        if (
            !page.scheme.equals("https", true) || !source.scheme.equals("https", true) ||
            page.host.isNullOrBlank() || !page.host.equals(source.host, true) ||
            page.rawUserInfo != null || source.rawUserInfo != null ||
            page.port !in setOf(-1, 443) || source.port !in setOf(-1, 443) ||
            !(knownTitlePath.matches(page.path.orEmpty()) ||
                (source.host.equals("mymoviz.co", true) && myMovizTitlePath.matches(page.path.orEmpty()))) ||
            page.path.split('/').any { it == "." || it == ".." || '\\' in it } ||
            mediaExtension.containsMatchIn(page.path)
        ) return null
        "https://${page.host}${page.rawPath}"
    }.getOrNull()
}
