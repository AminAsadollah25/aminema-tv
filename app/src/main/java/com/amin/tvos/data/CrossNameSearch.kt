package com.amin.tvos.data

import com.amin.tvos.data.model.SearchResult

/**
 * FilmRooz's own search does not know the Persian name of many foreign titles: «امیلی در پاریس»
 * answers with unrelated films, while "Emily in Paris" finds the series. MyMoviz knows both
 * names, so the English name it shows for a Persian query is asked from FilmRooz once more.
 */
object CrossNameSearch {
    /** How many English names are asked again, one after another. */
    private const val MAX_NAMES = 2

    private fun isPersian(text: String) = text.any { it in '\u0600'..'\u06FF' }

    private fun same(a: SearchResult, b: SearchResult): Boolean =
        a.kind == b.kind &&
            LiveSearch.fold(a.title).joinToString("") == LiveSearch.fold(b.title).joinToString("") &&
            (a.year.isBlank() || b.year.isBlank() || a.year == b.year)

    /** English names worth asking FilmRooz for: MyMoviz's best answers FilmRooz did not give. */
    fun namesToAsk(query: String, myMoviz: List<SearchResult>, filmRooz: List<SearchResult>): List<String> {
        if (!isPersian(query)) return emptyList()
        return myMoviz.take(MAX_NAMES)
            .filter { hit -> !isPersian(hit.title) && filmRooz.none { same(it, hit) } }
            .map { it.title.trim() }
            .filter { LiveSearch.fold(it).joinToString("").length >= LiveSearch.MIN_QUERY }
            .distinctBy { LiveSearch.fold(it) }
    }

    /** FilmRooz's answer to an English name: only the titles MyMoviz named, nothing similar. */
    fun confirmed(answer: List<SearchResult>, myMoviz: List<SearchResult>): List<SearchResult> =
        answer.filter { hit -> myMoviz.take(MAX_NAMES).any { same(it, hit) } }

    /**
     * For titles written in the other script than the query, which local matching can not judge:
     * those two sites agree on come first, then MyMoviz (it knows Persian names), then the rest.
     */
    fun trustOrder(results: List<SearchResult>): List<SearchResult> {
        val buckets = results.groupBy { it.kind to LiveSearch.fold(it.title).joinToString("") }
        val priorities = HashMap<SearchResult, Int>()
        for (bucket in buckets.values) for (hit in bucket) {
            priorities[hit] = when {
                bucket.any { it.serviceId != hit.serviceId &&
                    (it.year.isBlank() || hit.year.isBlank() || it.year == hit.year) } -> 0
                hit.serviceId == "mymoviz" -> 1
                else -> 2
            }
        }
        return results.sortedBy { priorities.getValue(it) }
    }

    /** "FilmRooz: وارد نشده", for sites that gave no answer; empty when all of them did. */
    fun problems(errors: Map<String, String>): String = errors.entries.joinToString("  ·  ") { (name, error) ->
        if (error.startsWith("Login", ignoreCase = true)) "$name: وارد نشده" else "$name جواب نداد"
    }
}
