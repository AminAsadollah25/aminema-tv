package com.amin.tvos.browser

import com.amin.tvos.data.model.CatalogSection

/** Keep automatic startup work to one public, one-page refresh per opening. */
object CatalogBootstrapPolicy {
    const val SERVICE_ID = "farsiland"
    const val PAGE_LIMIT = 1
    const val QUIET_DELAY_MS = 1_500L
    const val SAVED_ATTEMPT = "farsiland_bootstrap_attempted"
    private const val STALE_MS = 20 * 60 * 1_000L
    private val publicProviders = listOf(SERVICE_ID, "mymoviz")

    fun startupProvider(
        cacheReady: Boolean,
        attempted: Boolean,
        introVisible: Boolean,
        serviceIds: Set<String>,
        sections: List<CatalogSection>,
        now: Long = System.currentTimeMillis()
    ): String? {
        if (!cacheReady || attempted) return null
        if (!introVisible) return SERVICE_ID.takeIf {
            needsBootstrap(cacheReady, attempted, serviceIds, sections)
        }
        return publicProviders.asSequence()
            .filter { it in serviceIds }
            .map { id ->
                val section = sections.firstOrNull { it.serviceId == id }
                val lastSync = section?.takeIf {
                    it.all.isNotEmpty() || it.movies.isNotEmpty() || it.series.isNotEmpty()
                }?.syncedAt ?: 0L
                id to lastSync
            }
            .filter { (_, lastSync) -> lastSync <= 0L || now - lastSync >= STALE_MS }
            .minByOrNull { (_, lastSync) -> lastSync }
            ?.first
    }

    fun needsBootstrap(
        cacheReady: Boolean,
        attempted: Boolean,
        serviceIds: Set<String>,
        sections: List<CatalogSection>
    ): Boolean {
        if (!cacheReady || attempted || SERVICE_ID !in serviceIds) return false
        val section = sections.firstOrNull { it.serviceId == SERVICE_ID }
        return section == null ||
            (section.all.isEmpty() && section.movies.isEmpty() && section.series.isEmpty())
    }
}
