package com.amin.tvos.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.amin.tvos.ui.theme.AminShapes
import com.amin.tvos.ui.theme.CinemaRed
import com.amin.tvos.ui.theme.TextPrimary
import com.amin.tvos.ui.theme.TextSecondary

/** Back, title with one quiet line of facts, and at the far side the page's only button group. */
@Composable
fun PageHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backModifier: Modifier = Modifier,
    actions: (@Composable RowScope.() -> Unit)? = null
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        FocusableCard(modifier = backModifier.size(48.dp), shape = AminShapes.Control, onClick = onBack) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت", tint = TextPrimary)
            }
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title, style = MaterialTheme.typography.headlineMedium, color = TextPrimary,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) Text(
                // The line starts with a number; without an explicit direction it lands on the wrong side.
                subtitle, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Rtl),
                color = TextSecondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (actions != null) {
            Spacer(Modifier.width(18.dp))
            GlassBar(content = actions)
        }
    }
}

/** One quiet glass bar for the actions of a page, instead of a frame around every button. */
@Composable
fun GlassBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .background(Color(0xFF1B1B25).copy(alpha = 0.72f), AminShapes.Panel)
            .border(1.dp, Color.White.copy(alpha = 0.10f), AminShapes.Panel)
            .padding(4.dp),
        content = content
    )
}

@Composable
fun GlassBarDivider() {
    Spacer(
        Modifier.padding(horizontal = 4.dp).width(1.dp).height(22.dp)
            .background(Color.White.copy(alpha = 0.14f))
    )
}

/** Frameless until focused. Without [text] it is an icon whose [description] is read aloud. */
@Composable
fun GlassBarItem(
    icon: ImageVector?,
    description: String,
    modifier: Modifier = Modifier,
    text: String? = null,
    iconTint: Color? = null,
    textColor: Color? = null,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    FocusableCard(modifier = modifier, shape = AminShapes.Control, flat = true, enabled = enabled, onClick = onClick) { focused ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.height(42.dp).padding(horizontal = if (text == null) 11.dp else 14.dp)
        ) {
            if (icon != null) Icon(
                icon,
                contentDescription = if (text == null) description else null,
                tint = iconTint?.takeUnless { focused } ?: LocalContentColor.current,
                modifier = Modifier.size(20.dp)
            )
            if (text != null) Text(
                text,
                // Red on the light focus surface is hard to read from the sofa.
                color = textColor?.takeUnless { focused } ?: LocalContentColor.current,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1
            )
            trailing?.invoke()
        }
    }
}

/**
 * A choice that stays one word in the bar and opens its options below it. [options] starts with
 * the neutral choice; while that is selected the bar shows [label], otherwise the choice itself.
 */
@Composable
fun GlassBarMenu(
    label: String,
    options: List<String>,
    selected: String,
    onSelected: (String) -> Unit,
    columns: Int = 1
) {
    var open by remember { mutableStateOf(false) }
    var wasOpen by remember { mutableStateOf(false) }
    val itemFocus = remember { FocusRequester() }
    // Closing hands focus back to the bar, never to nothing.
    LaunchedEffect(open) {
        if (open) wasOpen = true
        else if (wasOpen) {
            withFrameNanos { }
            runCatching { itemFocus.requestFocus() }
        }
    }
    val active = selected != options.firstOrNull()
    Box {
        GlassBarItem(
            icon = null,
            description = label,
            text = if (active) selected else label,
            textColor = if (active) CinemaRed else null,
            modifier = Modifier.focusRequester(itemFocus),
            trailing = {
                Icon(Icons.Filled.KeyboardArrowDown, null, tint = TextSecondary, modifier = Modifier.size(18.dp))
            },
            onClick = { open = true }
        )
        if (open) OptionsPopup(
            options = options,
            selected = selected,
            columns = columns,
            onPick = { open = false; onSelected(it) },
            onDismiss = { open = false }
        )
    }
}

@Composable
private fun OptionsPopup(
    options: List<String>,
    selected: String,
    columns: Int,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val gap = with(LocalDensity.current) { 10.dp.roundToPx() }
    val edge = with(LocalDensity.current) { 48.dp.roundToPx() }
    val selectedFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(10) {
            withFrameNanos { }
            if (runCatching { selectedFocus.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    Popup(
        popupPositionProvider = remember(gap, edge) { BelowAnchor(gap, edge) },
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .width(when { columns >= 4 -> 148 * columns + 16; columns > 1 -> 186 * columns + 16; else -> 208 }.dp)
                .background(Color(0xFF15151E), AminShapes.Panel)
                .border(1.dp, Color.White.copy(alpha = 0.14f), AminShapes.Panel)
                .padding(8.dp)
        ) {
            options.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { option ->
                        val chosen = option == selected
                        FocusableCard(
                            modifier = Modifier.weight(1f)
                                .then(if (chosen) Modifier.focusRequester(selectedFocus) else Modifier),
                            shape = AminShapes.Control,
                            focusedScale = 1.02f,
                            flat = true,
                            onClick = { onPick(option) }
                        ) { focused ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 12.dp)
                            ) {
                                Text(
                                    option,
                                    color = if (chosen && !focused) CinemaRed else LocalContentColor.current,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (chosen) Icon(Icons.Filled.Check, null, tint = if (focused) LocalContentColor.current else CinemaRed, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

private class BelowAnchor(private val gap: Int, private val edge: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset = IntOffset(
        // Under its own word, but never outside the page margin.
        anchorBounds.left
            .coerceAtMost(windowSize.width - edge - popupContentSize.width)
            .coerceAtLeast(0),
        (anchorBounds.bottom + gap).coerceAtMost((windowSize.height - popupContentSize.height).coerceAtLeast(0))
    )
}
