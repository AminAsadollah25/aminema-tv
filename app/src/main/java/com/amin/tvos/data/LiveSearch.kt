package com.amin.tvos.data

import com.amin.tvos.data.model.CatalogItem
import java.text.Normalizer
import java.util.Locale

/**
 * Search-as-you-type over titles already on the device.
 *
 * Every keystroke is matched instantly against the cached catalogue, so results appear from the
 * second letter and narrow as the query grows. Scores order the results; a near spelling (one
 * wrong, missing or extra letter in a word) still counts as a weaker "similar" match, which is
 * how a half-remembered or differently spelled title is still found.
 */
object LiveSearch {
    const val MIN_QUERY = 2

    private const val EXACT = 100
    private const val PREFIX = 90
    private const val WORD_PREFIXES = 80
    private const val CONTAINS = 60
    private const val SIMILAR = 35

    /** Same folding as [CanonicalText.normalizeTitle], but words stay separate. */
    fun fold(value: String): List<String> {
        val folded = Normalizer.normalize(CanonicalText.displayTitle(value), Normalizer.Form.NFKD)
            .lowercase(Locale.ROOT)
            .toLatinDigits()
            .replace("&", " and ")
            .replace('ي', 'ی')
            .replace('ى', 'ی')
            .replace('ك', 'ک')
            .replace('ة', 'ه')
            .replace('ۀ', 'ه')
            .replace('‌', ' ') // zero-width non-joiner: "می‌ترسم" == "می ترسم"
        return folded.map { if (it.isLetterOrDigit()) it else ' ' }
            .joinToString("")
            .split(' ')
            .filter { it.isNotEmpty() }
    }

    /** 0 = no match. Higher is better; [titles] are every name the title is known by. */
    fun score(query: String, titles: List<String>): Int {
        val q = fold(query)
        return score(q, q.joinToString(""), titles)
    }

    private fun score(q: List<String>, qJoined: String, titles: List<String>): Int {
        if (qJoined.length < MIN_QUERY) return 0
        return titles.filter { it.isNotBlank() }.maxOfOrNull { title ->
            val words = fold(title)
            val joined = words.joinToString("")
            when {
                joined.isEmpty() -> 0
                joined == qJoined -> EXACT
                joined.startsWith(qJoined) -> PREFIX
                allWordsPrefix(q, words) -> WORD_PREFIXES
                joined.contains(qJoined) -> CONTAINS
                similar(q, words) -> SIMILAR
                else -> 0
            }
        } ?: 0
    }

    /** Best local matches, highest score first; ties keep catalogue order. */
    fun match(query: String, items: List<CatalogItem>, limit: Int = 60): List<Pair<CatalogItem, Int>> {
        val q = fold(query)
        val joined = q.joinToString("")
        if (joined.length < MIN_QUERY) return emptyList()
        return items.asSequence()
            .map { it to score(q, joined, listOf(it.title, it.sourceTitle)) }
            .filter { it.second > 0 }
            .distinctBy { ContentMetadataPolicy.canonicalContentUrl(it.first.contentUrl) }
            .sortedByDescending { it.second }
            .take(limit)
            .toList()
    }

    /** "the gr" finds "The Great Escape": each typed word starts some word of the title, in order. */
    private fun allWordsPrefix(query: List<String>, words: List<String>): Boolean {
        if (query.isEmpty()) return false
        var from = 0
        for (part in query) {
            val at = (from until words.size).firstOrNull { words[it].startsWith(part) } ?: return false
            from = at + 1
        }
        return true
    }

    /**
     * Near spelling: the last typed word, against the start of any title word, differs by one
     * edit (two for long words). Only from five letters: a shorter, half-typed word would
     * otherwise match its neighbours ("استخ" must not find "است" or "استاد").
     */
    private fun similar(query: List<String>, words: List<String>): Boolean {
        val part = query.lastOrNull() ?: return false
        if (part.length < 5) return false
        val allowed = if (part.length >= 7) 2 else 1
        return words.any { word ->
            if (word.length + allowed < part.length) return@any false
            // Compare with the same-length start of the word (± allowed), as the user may not
            // have finished typing it yet.
            (maxOf(1, part.length - allowed)..minOf(word.length, part.length + allowed)).any { n ->
                editDistance(part, word.take(n), allowed) <= allowed
            }
        }
    }

    /** Levenshtein distance with an early exit once it exceeds [cap]. */
    internal fun editDistance(a: String, b: String, cap: Int = Int.MAX_VALUE): Int {
        if (kotlin.math.abs(a.length - b.length) > cap) return cap + 1
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            var rowMin = current[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
                rowMin = minOf(rowMin, current[j])
            }
            if (rowMin > cap) return cap + 1
            val swap = previous; previous = current; current = swap
        }
        return previous[b.length]
    }

    private fun String.toLatinDigits(): String = map { c ->
        when (c) {
            in '۰'..'۹' -> '0' + (c - '۰')
            in '٠'..'٩' -> '0' + (c - '٠')
            else -> c
        }
    }.joinToString("")
}
