package com.amin.tvos.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.GraphicsLayerScope

/**
 * A slow Ken Burns phase (0..1 and back) for landscape artwork that is waiting for, or has
 * just finished, a trailer. Only a draw-time transform: nothing recomposes per frame, and an
 * inactive drift costs no animation at all.
 */
@Composable
fun rememberArtworkDrift(active: Boolean, periodMs: Int = 16_000): State<Float> {
    if (!active) return remember { mutableFloatStateOf(0f) }
    return rememberInfiniteTransition(label = "artworkDrift").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(periodMs, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "artworkDriftPhase"
    )
}

/**
 * Holds the picture slightly past the frame and pans it across while the zoom eases in.
 * At [phase] 0 this is the plain [base] crop, so starting or stopping never jumps.
 */
fun GraphicsLayerScope.artworkDrift(phase: Float, base: Float = 1.04f, zoom: Float = 0.06f, pan: Float = 0.018f) {
    val scale = base + zoom * phase
    scaleX = scale
    scaleY = scale
    translationX = -size.width * pan * phase
    translationY = -size.height * pan * 0.5f * phase
}
