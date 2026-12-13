package com.amin.tvos.ui.spotlight

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.border
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import coil.compose.AsyncImage
import com.amin.tvos.data.model.PersonRef
import com.amin.tvos.ui.components.authenticatedPosterModel
import kotlinx.coroutines.delay

/**
 * Director and lead cast as a small overlapping stack of portraits, as before. When one is
 * focused it lifts out of the stack and grows, its neighbours glide apart to make room, and a
 * name card rises above it. Every motion is a draw-time transform: the row never changes size.
 */
@Composable
internal fun CastStrip(
    people: List<Pair<PersonRef, Boolean>>,
    pageUrl: String,
    onOpen: (PersonRef, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    if (people.isEmpty()) return
    var focusedIndex by remember(people) { mutableIntStateOf(-1) }
    // Row order is reading order; in RTL the first portrait sits on the right.
    val sign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    Row(modifier, horizontalArrangement = Arrangement.spacedBy((-14).dp), verticalAlignment = Alignment.CenterVertically) {
        people.forEachIndexed { index, (person, director) ->
            // Neighbours part around the focused portrait: before it one way, after it the other.
            val shift = when {
                focusedIndex < 0 || index == focusedIndex -> 0f
                index < focusedIndex -> -1f
                else -> 1f
            } * sign
            CastCircle(
                person = person, director = director, pageUrl = pageUrl, order = index,
                stackDepth = people.size - index,
                focused = focusedIndex == index, shift = shift,
                onFocusChanged = { focused ->
                    if (focused) focusedIndex = index else if (focusedIndex == index) focusedIndex = -1
                },
                onClick = { onOpen(person, director) }
            )
        }
    }
}

@Composable
private fun CastCircle(
    person: PersonRef,
    director: Boolean,
    pageUrl: String,
    order: Int,
    stackDepth: Int,
    focused: Boolean,
    shift: Float,
    onFocusChanged: (Boolean) -> Unit,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    var dpadFocused by remember { mutableStateOf(false) }
    val active = focused || hovered
    LaunchedEffect(dpadFocused, hovered) { onFocusChanged(dpadFocused || hovered) }

    // Arrival: the portraits slide into the stack one after another.
    val arrival = remember(person.name) { Animatable(0f) }
    LaunchedEffect(person.name) {
        delay(90L + order * 70L)
        arrival.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessLow))
    }
    val soft = spring<Float>(dampingRatio = 0.72f, stiffness = 380f)
    val lift by animateFloatAsState(if (active) 1f else 0f, soft, label = "castLift")
    val press by animateFloatAsState(if (pressed && active) 1f else 0f, spring(stiffness = 900f), label = "castPress")
    val part by animateFloatAsState(shift, soft, label = "castPart")

    Box(
        Modifier
            .zIndex(if (active) 50f else stackDepth.toFloat())
            .size(46.dp)
            .graphicsLayer {
                val a = arrival.value
                alpha = a.coerceIn(0f, 1f)
                translationX = (1f - a) * 14.dp.toPx() + part * 13.dp.toPx()
                val s = 0.8f + 0.2f * a
                scaleX = s; scaleY = s
            }
            .onFocusChanged { dpadFocused = it.isFocused }
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = person.name },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                translationY = -lift * 5.dp.toPx()
                val s = 1f + 0.3f * lift - 0.08f * press
                scaleX = s; scaleY = s
                shadowElevation = lift * 14.dp.toPx()
                shape = CircleShape
                clip = false
            }.clip(CircleShape).background(initialsColor(person.name))
                .border(1.5.dp, Color.White.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(person.name.trim().take(1).uppercase(), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            if (person.imageUrl.isNotBlank()) AsyncImage(
                model = authenticatedPosterModel(person.imageUrl, pageUrl, 128, 128),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().padding(1.5.dp).clip(CircleShape)
            )
        }
        // The name card floats above the lifted portrait and takes no room in the row.
        Box(
            Modifier.align(Alignment.TopCenter).layout { measurable, _ ->
                val card = measurable.measure(Constraints())
                layout(0, 0) {
                    val rise = (46.dp * 0.15f * lift + 5.dp * lift + 6.dp).roundToPx()
                    card.place(-card.width / 2, -card.height - rise)
                }
            }
        ) {
            AnimatedVisibility(
                visible = active,
                enter = fadeIn(tween(180)) +
                    scaleIn(spring(dampingRatio = 0.65f, stiffness = 480f), initialScale = 0.75f,
                        transformOrigin = TransformOrigin(0.5f, 1f)) +
                    slideInVertically(spring(dampingRatio = 0.75f, stiffness = 480f)) { it / 3 },
                exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.9f, transformOrigin = TransformOrigin(0.5f, 1f))
            ) { NameCard(person.name, if (director) "کارگردان" else "بازیگر") }
        }
    }
}

@Composable
private fun NameCard(name: String, role: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier
                .background(Color.White.copy(alpha = 0.96f), RoundedCornerShape(9.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(name, color = Color(0xFF14161E), fontSize = 13.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(role, color = Color(0xFF5B6070), fontSize = 11.sp, maxLines = 1)
        }
        Canvas(Modifier.size(12.dp, 6.dp)) {
            drawPath(Path().apply {
                moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2f, size.height); close()
            }, Color.White.copy(alpha = 0.96f))
        }
    }
}

/** A steady, muted tint per name for portraits without a photo. */
private fun initialsColor(name: String): Color {
    val palette = listOf(0xFF3E4A66, 0xFF5A4656, 0xFF46604E, 0xFF665A3E, 0xFF4E4666, 0xFF3E5E66)
    return Color(palette[(name.hashCode() and 0x7fffffff) % palette.size])
}
