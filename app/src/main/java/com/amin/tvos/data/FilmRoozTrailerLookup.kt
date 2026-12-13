package com.amin.tvos.data

import android.util.LruCache
import android.webkit.CookieManager
import com.amin.tvos.data.model.UserAgentMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** What one FilmRooz title page offers a preview: its trailer surface and its landscape still. */
internal data class FilmRoozPromo(val trailer: String = "", val backdrop: String = "")

/** Reads only the title page for the single preview the viewer has settled on. */
internal object FilmRoozTrailerLookup {
    private data class Result(val promo: FilmRoozPromo, val timestamp: Long)
    private val cache = LruCache<String, Result>(96)
    private val network = Semaphore(1)

    suspend fun find(page: String, serviceUrl: String): FilmRoozPromo {
        val safePage = FilmRoozPromoPolicy.titlePage(page, serviceUrl) ?: return FilmRoozPromo()
        val key = FilmRoozPromoPolicy.filmKey(safePage) ?: return FilmRoozPromo()
        fun cached() = cache.get(key)?.takeIf {
            val empty = it.promo.trailer.isBlank() && it.promo.backdrop.isBlank()
            System.currentTimeMillis() - it.timestamp < if (empty) 60_000L else 1_800_000L
        }
        cached()?.let { return it.promo }
        return network.withPermit {
            cached()?.promo ?: withContext(Dispatchers.IO) {
                val promo = read(safePage, serviceUrl)
                // Failed networks and signed-out pages are not persistent negative results.
                if (promo != null) cache.put(key, Result(promo, System.currentTimeMillis()))
                promo ?: FilmRoozPromo()
            }
        }
    }

    private fun read(page: String, serviceUrl: String): FilmRoozPromo? = runCatching {
        val session = CookieManager.getInstance().getCookie(page).orEmpty()
        if (session.isBlank()) return@runCatching null
        // Films carry the trailer link and player in the first ~100 KB; series put them after
        // their episode lists (measured up to ~2 MB). Stop once the player is read.
        val html = fetch(page, session, 3_000_000, END_OF_PLAYER) ?: return@runCatching null
        if (!html.contains("/user/panel")) return@runCatching null
        // The play page's poster is the picture the site itself shows before play and in its
        // banners. Only that page's HTML is read (no media, no player); the trailer still is
        // the fallback.
        val poster = FilmRoozPromoPolicy.findStreamPage(html, page, serviceUrl)?.let { stream ->
            fetch(stream, session, 400_000, null)
                ?.let { FilmRoozPromoPolicy.findBackdrop(it, stream, serviceUrl) }
        }
        FilmRoozPromo(
            trailer = FilmRoozPromoPolicy.findTrailerPage(html, page, serviceUrl).orEmpty(),
            backdrop = poster ?: FilmRoozPromoPolicy.findBackdrop(html, page, serviceUrl).orEmpty()
        )
    }.getOrNull()

    private fun fetch(url: String, session: String, limit: Int, stopAfter: String?): String? {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            // A redirect must never forward the session cookie or return another title.
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 4_000
            connection.readTimeout = 6_000
            connection.setRequestProperty("User-Agent", UserAgentMode.DESKTOP.value)
            connection.setRequestProperty("Cookie", session)
            connection.setRequestProperty("Accept", "text/html")
            if (connection.responseCode != 200) return null
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buffer = CharArray(8_192)
                val result = StringBuilder()
                while (result.length < limit) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    val from = (result.length - (stopAfter?.length ?: 0)).coerceAtLeast(0)
                    result.append(buffer, 0, count)
                    if (stopAfter != null && result.indexOf(stopAfter, from) >= 0) break
                }
                result.toString()
            }
        } finally {
            connection.disconnect()
        }
    }

    // The trailer player's setup ends with its playlist and this rendering option.
    private const val END_OF_PLAYER = "primary: renderingMode"
}
