package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogItem
import com.amin.tvos.data.model.CatalogKind
import java.net.URI
import java.util.Locale

/**
 * Explicit page pairs checked against the Persian original title on FarsiLand's
 * public detail page and ParsiFlix's own catalogue on 2026-11-01 and 2026-12-01.
 * This is a partial crosswalk, not a transliteration algorithm or complete archive.
 */
internal object IranianVerifiedPairs {
    private val series = mapOf(
        "ostokhan-sooz" to "392", "taxi" to "393", "yal" to "390",
        "nimrokh" to "377", "shah-gol" to "367", "eteraf-mikonam" to "363",
        "hamkalaam" to "366", "koori" to "359", "jimy-jaam" to "348",
        "befarmaeed-jaam" to "349", "kalagh" to "345", "man-too-man" to "344",
        "bist-o-yek" to "328", "delroba" to "317", "manshoor" to "315",
        "1001-nights" to "282", "bamdade-khomar" to "265",
        "marde-se-hezar-chehre" to "378", "backstream-boyz" to "385",
        // 2026-12-24: same Persian original title, and the same series on both posters.
        "meymoone-mast" to "394", "zarrafeh" to "399", "gole-sang" to "327", "khoonsard" to "351",
        "chehreh-sho" to "319", "bi-atefeh" to "307", "hezartoo" to "310", "anjomane-ashbah" to "266",
        "seven-2023" to "191", "bachelors-degree-holders" to "338", "yaghi-series" to "324",
        "roozi-roozegari-merikh-serial1" to "323", "moo-be-moo" to "288", "gol-ya-pooch" to "13",
        "vahshi" to "179", "aknoon" to "52", "shish-maheh" to "289", "mahkoum" to "246", "shoghal" to "236",
        "robate-salibi" to "267", "pump" to "249", "nime-shab" to "157", "karnaval" to "222",
        "az-yad-rafteh-2025" to "230", "savushun" to "214", "ajale-moalagh" to "213", "jazromad" to "215",
        "arezoohaye-chapaki" to "221", "elclasico" to "177", "shekargah" to "227", "tasian" to "155",
        "ringo" to "158", "joker" to "8", "sedato" to "165", "serial-daftare-yaddasht" to "219",
        "pikolo" to "217", "concertino" to "212", "div-mah-pishooni-2023-series" to "160",
        "aban-2025" to "150", "khosoof" to "204", "sayehbaz" to "195", "occasion" to "194",
        "die-hard" to "136", "lalaei" to "190", "amsterdam" to "189", "rahayam-kon-irani-serial-2023" to "188",
        "belite-yek-tarafeh" to "168", "dont-be-embarassed" to "180", "khatoon-2021" to "185",
        "pooste-shir" to "181", "capital" to "178", "azaazil" to "143",
        "the-girls-of-the-alley-of-sorrow" to "166", "fathers-coffee" to "48", "shahrzad" to "55",
        "zakhme-kari-se2" to "36", "sarzamine-madari" to "122", "forbidden" to "118", "chidemaneh" to "117",
        "shookhi-kardam" to "114", "mankan-2019" to "113", "cankel" to "192", "karnavaltar" to "229",
        "mafia-don" to "147", "aalijenab" to "151", "siavash-series-1399" to "112",
        "beretta-dastane-yek-aslahe" to "271"
    )
    private val movies = mapOf(
        "mahoor" to "384", "antik" to "388", "sarriz" to "375",
        "rokhe-niloo" to "380", "kamion" to "381", "dokhtar-barghi" to "371",
        "peperoni-baraye-diktator" to "373", "zaabet" to "369",
        "nekbat" to "368", "vahshy" to "370", "outcry" to "364",
        "a-hundred-years-to-these-years" to "362", "cloture" to "361",
        "harekate-akhar" to "358", "two-days-later" to "357",
        "the-man-who-became-a-horse" to "354", "in-the-form-of-love" to "353",
        "woman-and-child" to "350", "high-copy" to "347"
    )
    fun key(item: CatalogItem): String? = runCatching {
        val u = URI(item.contentUrl)
        if (!u.scheme.equals("https", true) || u.userInfo != null || u.port !in listOf(-1, 443))
            return null
        val host = u.host?.lowercase(Locale.ROOT).orEmpty()
        val path = u.path.orEmpty().trimEnd('/')
        val isSeries = item.kind == CatalogKind.SERIES
        val pairs = if (isSeries) series else movies
        val id = when {
            item.serviceId == "farsiland" && host in setOf("farsiland.com", "www.farsiland.com") -> {
                val prefix = if (isSeries) "/tvshows/" else "/movies/"
                if (!path.startsWith(prefix)) null else pairs[path.removePrefix(prefix)]
            }
            item.serviceId == "parsiflix" && host == "app.parsiflix.com" -> {
                val prefix = if (isSeries) "/medias/series/" else "/medias/movies/"
                val candidate = path.removePrefix(prefix)
                candidate.takeIf { path.startsWith(prefix) && it in pairs.values }
            }
            else -> null
        }
        id?.let { "${item.kind}:$it" }
    }.getOrNull()

    private val farsiLandByParsi by lazy(LazyThreadSafetyMode.PUBLICATION) {
        series.entries.associate { (slug, id) -> id to "https://farsiland.com/tvshows/$slug/" }
    }

    /** FarsiLand's page of a ParsiFlix series, when that pair was checked. */
    fun farsiLandPage(item: CatalogItem): String? =
        if (item.serviceId != "parsiflix" || item.kind != CatalogKind.SERIES) null
        else key(item)?.let { farsiLandByParsi[it.substringAfter(':')] }

    fun isPaired(item: CatalogItem): Boolean = key(item) != null

    fun matches(a: CatalogItem, b: CatalogItem): Boolean =
        a.kind == b.kind && a.serviceId != b.serviceId &&
            key(a)?.let { it == key(b) } == true
}
