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

/** Reads only the title page for the single preview the viewer has settled on. */
internal object FilmRoozTrailerLookup {
    private data class Result(val url: String, val timestamp: Long)
    private val cache = LruCache<String, Result>(96)
    private val network = Semaphore(1)

    suspend fun find(page: String, serviceUrl: String): String {
        val safePage = FilmRoozPromoPolicy.titlePage(page, serviceUrl) ?: return ""
        val key = FilmRoozPromoPolicy.filmKey(safePage) ?: return ""
        fun cached() = cache.get(key)?.takeIf {
            System.currentTimeMillis() - it.timestamp < if (it.url.isBlank()) 60_000L else 1_800_000L
        }
        cached()?.let { return it.url }
        return network.withPermit {
            cached()?.url ?: withContext(Dispatchers.IO) {
                val url = read(safePage, serviceUrl)
                // Failed networks and signed-out pages are not persistent negative results.
                if (url != null) cache.put(key, Result(url, System.currentTimeMillis()))
                url.orEmpty()
            }
        }
    }

    private fun read(page: String, serviceUrl: String): String? = runCatching {
        val session = CookieManager.getInstance().getCookie(page).orEmpty()
        if (session.isBlank()) return@runCatching null
        val connection = URL(page).openConnection() as HttpURLConnection
        try {
            // A redirect must never forward the session cookie or return another title.
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 2_500
            connection.readTimeout = 3_000
            connection.setRequestProperty("User-Agent", UserAgentMode.DESKTOP.value)
            connection.setRequestProperty("Cookie", session)
            connection.setRequestProperty("Accept", "text/html")
            if (connection.responseCode != 200) return@runCatching null
            val html = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buffer = CharArray(8_192)
                val result = StringBuilder()
                while (result.length < 1_572_864) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    result.append(buffer, 0, count)
                }
                result.toString()
            }
            if (!html.contains("/user/panel")) return@runCatching null
            FilmRoozPromoPolicy.findTrailerPage(html, page, serviceUrl).orEmpty()
        } finally {
            connection.disconnect()
        }
    }.getOrNull()
}
