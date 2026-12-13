package com.amin.tvos.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged

/** Puts the remote back on the «نمایش بیشتر» button that opened the full list. */
internal class ReturnFocus(private val saved: MutableState<String>) {
    val requester = FocusRequester()
    var arrived = false

    var title: String
        get() = saved.value
        set(value) { saved.value = value }

    fun target(rowTitle: String): Modifier =
        if (rowTitle == title) Modifier.focusRequester(requester).onFocusChanged { if (it.hasFocus) arrived = true }
        else Modifier
}

@Composable
internal fun rememberReturnFocus(): ReturnFocus {
    val saved = rememberSaveable { mutableStateOf("") }
    val focus = remember { ReturnFocus(saved) }
    LaunchedEffect(Unit) {
        if (focus.title.isEmpty()) return@LaunchedEffect
        // The row may need a few frames to be laid out. With touch or mouse nothing takes
        // focus, so the attempts simply end.
        repeat(RETURN_FOCUS_FRAMES) {
            withFrameNanos { }
            if (focus.arrived) return@LaunchedEffect
            runCatching { focus.requester.requestFocus() }
        }
    }
    return focus
}

private const val RETURN_FOCUS_FRAMES = 30
