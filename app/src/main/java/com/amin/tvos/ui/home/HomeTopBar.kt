package com.amin.tvos.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.amin.tvos.R
import com.amin.tvos.ui.components.FocusableCard
import com.amin.tvos.ui.theme.AminShapes
import com.amin.tvos.ui.theme.CinemaRed

/**
 * The only row above the first rail: brand on one side, one glass bar with every action on the
 * other. The suggestion that fits this moment ([SmartGreeting]) is the first entry of that bar
 * and only appears when the catalog can serve it; its sentences are not shown for now.
 */
@Composable
fun HomeTopBar(
    greeting: SmartGreeting,
    onAction: (GreetingAction) -> Unit,
    onSearch: () -> Unit,
    onLiveTv: () -> Unit,
    syncing: Boolean,
    onSync: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().padding(horizontal = 48.dp)
    ) {
        coil.compose.AsyncImage(
            model = remember(context) {
                coil.request.ImageRequest.Builder(context)
                    .data(R.drawable.aminema_mascot)
                    .size(108, 108)
                    .build()
            },
            contentDescription = "Aminema",
            modifier = Modifier.size(54.dp).clip(AminShapes.Card)
        )
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text("AMINEMA", style = MaterialTheme.typography.headlineMedium, maxLines = 1)
            Text(
                "سینمای فارسی‌زبانان کهکشان",
                style = MaterialTheme.typography.bodyMedium,
                color = CinemaRed,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(24.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .background(Color(0xFF1B1B25).copy(alpha = 0.72f), AminShapes.Panel)
                .border(1.dp, Color.White.copy(alpha = 0.10f), AminShapes.Panel)
                .padding(4.dp)
        ) {
            if (greeting.action != GreetingAction.NONE && greeting.actionLabel.isNotBlank()) {
                BarItem(Icons.Filled.AutoAwesome, greeting.actionLabel, iconTint = CinemaRed) {
                    onAction(greeting.action)
                }
                Spacer(
                    Modifier.padding(horizontal = 4.dp).width(1.dp).height(22.dp)
                        .background(Color.White.copy(alpha = 0.14f))
                )
            }
            BarItem(Icons.Filled.Search, "جستجو", onClick = onSearch)
            BarItem(Icons.Filled.SmartDisplay, "پخش زنده", onClick = onLiveTv)
            BarItem(
                Icons.Filled.Sync, "بروزرسانی آرشیوها", iconOnly = true,
                iconTint = if (syncing) CinemaRed else null, onClick = onSync
            )
            BarItem(Icons.Filled.Settings, "تنظیمات", iconOnly = true, onClick = onSettings)
        }
    }
}

/** Frameless until focused, so five actions read as one bar instead of five boxes. */
@Composable
private fun BarItem(
    icon: ImageVector,
    label: String,
    iconOnly: Boolean = false,
    iconTint: Color? = null,
    onClick: () -> Unit
) {
    FocusableCard(shape = AminShapes.Control, flat = true, onClick = onClick) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.height(42.dp).padding(horizontal = if (iconOnly) 11.dp else 14.dp)
        ) {
            Icon(
                icon,
                contentDescription = if (iconOnly) label else null,
                tint = iconTint ?: LocalContentColor.current,
                modifier = Modifier.size(20.dp)
            )
            if (!iconOnly) Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}
