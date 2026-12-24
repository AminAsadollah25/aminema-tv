package com.amin.tvos.data.trailer

import java.net.URI
import java.net.URLDecoder

/**
 * The only trailer pages outside FilmRooz the app opens: Aparat's official embed page, a Namava
 * title page (its own «پیش نمایش» button plays the preview) and YouTube's privacy-enhanced
 * embed. Every other address is refused, so a stored or forged value cannot open anything else.
 */
internal object ExternalTrailerPolicy {
    enum class Provider { APARAT, NAMAVA, YOUTUBE }

    data class Page(val provider: Provider, val url: String, val videoId: String = "")

    private val aparatUid = Regex("[A-Za-z0-9]{4,12}")
    private val youTubeId = Regex("[A-Za-z0-9_-]{11}")
    private val aparatPath = Regex("/video/video/embed/videohash/([A-Za-z0-9]{4,12})/vt/frame")
    private val namavaPath = Regex("/(movie|series)/[0-9]{1,9}-[^/?#]{0,200}")
    private val youTubePath = Regex("/embed/([A-Za-z0-9_-]{11})")

    fun aparatPage(uid: String): String =
        if (aparatUid.matches(uid)) "https://www.aparat.com/video/video/embed/videohash/$uid/vt/frame" else ""

    fun youTubePage(id: String): String =
        if (youTubeId.matches(id)) "https://www.youtube-nocookie.com/embed/$id" else ""

    /** Namava's own title page, normalised to https://www.namava.ir with an encoded path. */
    fun namavaPage(raw: String): String? {
        val uri = runCatching { URI(raw.trim().replace(" ", "%20")) }.getOrNull() ?: return null
        if (uri.scheme != "https" || uri.host != "www.namava.ir" || uri.port != -1) return null
        val path = uri.rawPath ?: return null
        val decoded = runCatching { URLDecoder.decode(path, "UTF-8") }.getOrNull() ?: return null
        if (!namavaPath.matches(decoded)) return null
        return "https://www.namava.ir" + encodePath(decoded)
    }

    fun parse(raw: String): Page? {
        val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return null
        if (uri.scheme != "https" || uri.port != -1 || uri.rawQuery != null || uri.rawFragment != null) return null
        val path = uri.rawPath.orEmpty()
        return when (uri.host) {
            "www.aparat.com" -> aparatPath.matchEntire(path)?.let {
                Page(Provider.APARAT, aparatPage(it.groupValues[1]), it.groupValues[1])
            }
            "www.namava.ir" -> namavaPage(raw)?.let { Page(Provider.NAMAVA, it) }
            "www.youtube-nocookie.com" -> youTubePath.matchEntire(path)?.let {
                Page(Provider.YOUTUBE, youTubePage(it.groupValues[1]), it.groupValues[1])
            }
            else -> null
        }
    }

    fun isExternal(raw: String): Boolean = parse(raw) != null

    /** Ad and tracking hosts never loaded inside a trailer page. */
    private val adHosts = listOf(
        "sabavision.com", "yektanet.com", "yektanet.ir", "mediaad.org", "clickyab.com", "tapsell.ir",
        "adivery.com", "tavoos.net", "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "google-analytics.com", "googletagmanager.com", "imasdk.googleapis.com", "adnxs.com", "criteo.com"
    )

    fun isBlockedHost(host: String?): Boolean {
        val h = host?.lowercase() ?: return false
        return adHosts.any { h == it || h.endsWith(".$it") }
    }

    private fun encodePath(decoded: String): String = buildString {
        for (c in decoded) {
            if (c.code < 128 && (c.isLetterOrDigit() || c in "/-._~")) append(c)
            else for (b in c.toString().toByteArray(Charsets.UTF_8)) append('%').append("%02X".format(b.toInt() and 0xff))
        }
    }
}
