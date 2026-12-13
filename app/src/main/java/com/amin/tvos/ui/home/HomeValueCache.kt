package com.amin.tvos.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

/**
 * Last computed Home values, kept by the ViewModel while another page covers Home.
 *
 * Home derives its rows off the main thread. Without this, every return started with no rows:
 * the list restored its position against a much shorter page and the rows then appeared above
 * it, so the user landed several rows lower than they left.
 */
class HomeValueCache {
    private class Entry(val inputs: List<Any?>, val value: Any?)
    private val entries = HashMap<String, Entry>()

    @Suppress("UNCHECKED_CAST")
    fun <T> lastOr(name: String, initial: T): T = entries[name]?.let { it.value as T } ?: initial

    /** Same objects, not merely equal ones: comparing whole archives would cost a frame. */
    fun isCurrent(name: String, inputs: List<Any?>): Boolean {
        val known = entries[name]?.inputs ?: return false
        return known.size == inputs.size && known.indices.all { known[it] === inputs[it] }
    }

    fun put(name: String, inputs: List<Any?>, value: Any?) {
        entries[name] = Entry(inputs, value)
    }
}

/** Like produceState, but starts from the last result and skips work that is already done. */
@Composable
internal fun <T> rememberHomeValue(
    cache: HomeValueCache,
    name: String,
    initial: T,
    vararg inputs: Any?,
    compute: suspend () -> T
): State<T> {
    val state = remember(cache, name) { mutableStateOf(cache.lastOr(name, initial)) }
    LaunchedEffect(cache, name, *inputs) {
        val current = inputs.toList()
        if (!cache.isCurrent(name, current)) {
            val value = compute()
            cache.put(name, current, value)
            state.value = value
        }
    }
    return state
}
