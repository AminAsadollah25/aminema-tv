package com.amin.tvos.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amin.tvos.R
import com.amin.tvos.ui.components.GlassBar
import com.amin.tvos.ui.components.GlassBarDivider
import com.amin.tvos.ui.components.GlassBarItem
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
    onMore: () -> Unit,
    moreModifier: Modifier = Modifier,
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
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = CinemaRed,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(24.dp))
        GlassBar {
            if (greeting.action != GreetingAction.NONE && greeting.actionLabel.isNotBlank()) {
                GlassBarItem(
                    Icons.Filled.AutoAwesome, greeting.actionLabel, text = greeting.actionLabel, iconTint = CinemaRed
                ) { onAction(greeting.action) }
                GlassBarDivider()
            }
            GlassBarItem(Icons.Filled.Search, "جستجو", text = "جستجو", onClick = onSearch)
            GlassBarItem(Icons.Filled.SmartDisplay, "پخش زنده", text = "پخش زنده", onClick = onLiveTv)
            GlassBarItem(Icons.Filled.GridView, "بیشتر", moreModifier, text = "بیشتر", onClick = onMore)
            GlassBarItem(
                Icons.Filled.Sync, "بروزرسانی آرشیوها",
                iconTint = if (syncing) CinemaRed else null, onClick = onSync
            )
            GlassBarItem(Icons.Filled.Settings, "تنظیمات", onClick = onSettings)
        }
    }
}
