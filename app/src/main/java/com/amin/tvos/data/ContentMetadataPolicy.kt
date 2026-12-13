package com.amin.tvos.data

import java.net.URI

/**
 * Shared trust policy for normal title-page metadata.
 *
 * WebView callbacks are asynchronous, so URL identity and generic shell-title rejection
 * are kept in one tested place for Browser capture, persistence repair and Home display.
 */
object ContentMetadataPolicy {

    fun canonicalContentUrl(value: String): String = runCatching {
        val uri = URI(value.trim())
        val path = uri.path.orEmpty().trimEnd('/').ifBlank { "/" }
        "${uri.scheme?.lowercase()}://${uri.host?.lowercase()}$path"
    }.getOrElse {
        value.substringBefore('#').substringBefore('?').trimEnd('/')
    }

    fun isSameTopLevelPage(first: String, second: String): Boolean =
        first.isNotBlank() &&
            second.isNotBlank() &&
            canonicalContentUrl(first) == canonicalContentUrl(second)

    /** These two services only publish Iranian titles, whatever upload year they show. */
    fun isIranianService(serviceId: String): Boolean =
        serviceId.equals("parsiflix", true) || serviceId.equals("farsiland", true)

    private fun isIranianServicePage(contentUrl: String): Boolean {
        val host = runCatching { URI(contentUrl.trim()).host.orEmpty().lowercase() }.getOrDefault("")
        return listOf("parsiflix.com", "farsiland.com", "farsiplex.com").any { host == it || host.endsWith(".$it") }
    }

    /**
     * Details of a foreign namesake that an older lookup stored for an Iranian title, e.g. the
     * French "Swimming Pool" (in Persian also "استخر"). Such a record is dropped and fetched again.
     */
    fun isForeignNamesake(contentUrl: String, country: String): Boolean =
        isIranianServicePage(contentUrl) && country.any(Char::isLetter) &&
            !country.contains("ایران") && !country.contains("Iran", ignoreCase = true)

    /** Wikidata must say Iran, or Persian when no country is given; no statement is no proof. */
    fun isIranianWork(countryIds: List<String>, languageIds: List<String>): Boolean =
        if (countryIds.isNotEmpty()) "Q794" in countryIds else "Q9168" in languageIds

    fun isGenericShellTitle(
        title: String,
        serviceId: String,
        serviceName: String = ""
    ): Boolean {
        val normalized = title.replace(Regex("""\s+"""), " ").trim()
        if (normalized.isBlank() || normalized.equals(serviceName, true)) return true
        return when (serviceId) {
            "parsiflix" ->
                normalized.contains("Parsiflix", ignoreCase = true) &&
                    (
                        normalized.contains("Watch Persian", ignoreCase = true) ||
                            normalized.length < 24
                    )
            "filmrooz" -> normalized.equals("فیلم خارجی", ignoreCase = true)
            else -> false
        }
    }
}
