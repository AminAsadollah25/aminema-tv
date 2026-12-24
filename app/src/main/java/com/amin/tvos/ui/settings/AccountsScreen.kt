package com.amin.tvos.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.amin.tvos.ui.theme.AminShapes
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.amin.tvos.browser.SourceAccess
import com.amin.tvos.data.model.CatalogSection
import com.amin.tvos.data.model.StreamingService
import com.amin.tvos.ui.components.FocusableCard
import com.amin.tvos.ui.theme.CinemaRed
import com.amin.tvos.ui.theme.TextSecondary

/** Two plain answers per source: is the user signed in, and does the site answer at all. */
internal data class AccessLine(val login: String, val loginColor: Color, val link: String, val linkColor: Color)

internal fun accessLine(state: SourceAccess.State): AccessLine = when (state) {
    SourceAccess.State.SIGNED_IN -> AccessLine("وارد شده", Good, "وصل", Good)
    SourceAccess.State.SIGNED_OUT -> AccessLine("وارد نشده", CinemaRed, "وصل", Good)
    SourceAccess.State.PUBLIC -> AccessLine("ورود لازم نیست", Good, "وصل", Good)
    SourceAccess.State.PUBLIC_CATALOGUE -> AccessLine("ورود فقط برای پخش", Good, "وصل", Good)
    SourceAccess.State.UNAVAILABLE -> AccessLine("نامشخص", TextSecondary, "قطع", Warn)
    SourceAccess.State.UNKNOWN -> AccessLine("بررسی نشده", TextSecondary, "بررسی نشده", TextSecondary)
}

/** "۳ وصل · ۱ قطع", for the single Settings entry. */
internal fun accessSummary(services: List<StreamingService>, sections: List<CatalogSection>): String {
    val states = services.filter { SourceAccess.isTracked(it.id) }
        .map { s -> SourceAccess.state(s.id, sections.firstOrNull { it.serviceId == s.id }, System.currentTimeMillis()) }
    val connected = states.count { it != SourceAccess.State.UNAVAILABLE && it != SourceAccess.State.UNKNOWN }
    val down = states.count { it == SourceAccess.State.UNAVAILABLE }
    val signedOut = states.count { it == SourceAccess.State.SIGNED_OUT }
    return buildList {
        add("${persian(connected)} وصل")
        if (down > 0) add("${persian(down)} قطع")
        if (signedOut > 0) add("${persian(signedOut)} بدون ورود")
    }.joinToString("  ·  ")
}

internal fun persianCount(n: Int) = persian(n)

private fun persian(n: Int) = n.toString().map { "۰۱۲۳۴۵۶۷۸۹"[it - '0'] }.joinToString("")

@Composable
fun AccountsScreen(
    onBack: () -> Unit,
    onCheckSource: (String) -> Unit,
    onOpenSource: (StreamingService) -> Unit,
    viewModel: SettingsViewModel = viewModel()
) {
    val services by viewModel.services.collectAsState()
    val sections by viewModel.catalogSections.collectAsState()
    val refreshing by viewModel.refreshingSources.collectAsState()
    val tracked = services.filter { SourceAccess.isTracked(it.id) }
    val others = services.filterNot { SourceAccess.isTracked(it.id) }
    val anyChecking = tracked.any { it.id in refreshing }
    // The page answers "am I signed in now", so an older answer is checked again on opening.
    LaunchedEffect(tracked.isNotEmpty() && sections.isNotEmpty()) {
        val now = System.currentTimeMillis()
        tracked.filter { it.id in SourceAccess.LOGIN_SOURCES && it.id !in refreshing }
            .filter { s -> now - (sections.firstOrNull { it.serviceId == s.id }?.syncedAt ?: 0L) > SourceAccess.STALE_RETRY_MS }
            .forEach { onCheckSource(it.id) }
    }
    var showAdd by remember { mutableStateOf(false) }
    var pendingRemoval by remember { mutableStateOf<StreamingService?>(null) }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 48.dp, vertical = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FocusableCard(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت",
                        modifier = Modifier.padding(12.dp))
                }
                Spacer(Modifier.width(20.dp))
                Text("حساب‌ها و سرویس‌ها", style = MaterialTheme.typography.displayMedium)
                Spacer(Modifier.weight(1f))
                FocusableCard(onClick = { tracked.forEach { onCheckSource(it.id) } }) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (anyChecking) "در حال بررسی…" else "بررسی وضعیت همه")
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            tracked.forEach { service ->
                AccountRow(
                    service = service,
                    state = SourceAccess.state(service.id, sections.firstOrNull { it.serviceId == service.id }, System.currentTimeMillis()),
                    checking = service.id in refreshing,
                    onCheck = { onCheckSource(service.id) },
                    onOpen = { onOpenSource(service) },
                    onRemove = { pendingRemoval = service }
                )
                Spacer(Modifier.height(10.dp))
            }
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("سایر سرویس‌ها", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.width(12.dp))
                Text(persian(others.size), color = TextSecondary)
                Spacer(Modifier.weight(1f))
                FocusableCard(onClick = { showAdd = true }) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("افزودن سرویس")
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            // Two compact columns: the long channel list stays one screen tall.
            others.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    pair.forEach { service ->
                        ServiceChipRow(service, Modifier.weight(1f), onRemove = { pendingRemoval = service })
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "وضعیت از پاسخ خود سایت‌ها خوانده می‌شود؛ رمز و کوکی خوانده یا ذخیره نمی‌شود.",
                color = TextSecondary, style = MaterialTheme.typography.bodyMedium
            )
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("افزودن سرویس") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it },
                        label = { Text("نام") }, singleLine = true)
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(value = url, onValueChange = { url = it },
                            label = { Text("URL (https://…)") }, singleLine = true)
                    }
                }
            },
            confirmButton = {
                TextButton(shape = AminShapes.Control, onClick = {
                    viewModel.addService(name, url)
                    showAdd = false
                }) { Text("افزودن", color = CinemaRed) }
            },
            dismissButton = {
                TextButton(shape = AminShapes.Control, onClick = { showAdd = false }) { Text("انصراف") }
            }
        )
    }

    pendingRemoval?.let { service ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text("حذف ${service.name}؟") },
            text = { Text("این سرویس از فهرست Aminema حذف می‌شود.") },
            confirmButton = {
                TextButton(shape = AminShapes.Control, onClick = {
                    viewModel.removeService(service.id)
                    pendingRemoval = null
                }) { Text("حذف", color = CinemaRed) }
            },
            dismissButton = {
                TextButton(shape = AminShapes.Control, onClick = { pendingRemoval = null }) { Text("انصراف") }
            }
        )
    }
}

@Composable
private fun ServiceChipRow(service: StreamingService, modifier: Modifier, onRemove: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.clip(RoundedCornerShape(14.dp)).background(Color(0x0FFFFFFF))
            .padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(service.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Text(
                runCatching { java.net.URI(service.url).host }.getOrNull() ?: service.url,
                color = TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1
            )
        }
        FocusableCard(onClick = onRemove) {
            Icon(Icons.Filled.Delete, contentDescription = "حذف ${service.name}", tint = CinemaRed,
                modifier = Modifier.padding(8.dp))
        }
    }
}

@Composable
private fun AccountRow(
    service: StreamingService,
    state: SourceAccess.State,
    checking: Boolean,
    onCheck: () -> Unit,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    val line = accessLine(state)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x14FFFFFF))
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Text(service.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (checking) {
            Text("در حال بررسی…", color = TextSecondary)
        } else {
            StatusChip("ورود", line.login, line.loginColor)
            StatusChip("اتصال", line.link, line.linkColor)
        }
        when (state) {
            SourceAccess.State.SIGNED_OUT -> FocusableCard(onClick = onOpen) {
                Text("ورود", color = CinemaRed, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
            }
            SourceAccess.State.SIGNED_IN, SourceAccess.State.PUBLIC_CATALOGUE -> FocusableCard(onClick = onOpen) {
                Text("مدیریت", Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
            }
            else -> Unit
        }
        FocusableCard(onClick = onCheck) {
            Icon(Icons.Filled.Refresh, contentDescription = "بررسی ${service.name}", modifier = Modifier.padding(10.dp))
        }
        FocusableCard(onClick = onRemove) {
            Icon(Icons.Filled.Delete, contentDescription = "حذف ${service.name}", tint = CinemaRed,
                modifier = Modifier.padding(10.dp))
        }
    }
}

@Composable
private fun StatusChip(title: String, value: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text("$title: $value", color = color, style = MaterialTheme.typography.bodyMedium)
    }
}

private val Good = Color(0xFF4CC38A)
private val Warn = Color(0xFFE0A23B)
