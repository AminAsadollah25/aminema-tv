package com.amin.tvos.ui.livetv

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.view.View
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.amin.tvos.AminTvApp
import com.amin.tvos.browser.BrowserActivity
import com.amin.tvos.data.LiveChannelCategory
import com.amin.tvos.data.LiveChannelScope
import com.amin.tvos.data.LiveChannelSource
import com.amin.tvos.data.LiveStation
import com.amin.tvos.data.LiveStationStatus
import com.amin.tvos.data.isCuratedPublicLiveRoute
import com.amin.tvos.data.liveStationStatus
import com.amin.tvos.data.liveChannelMatchesScope
import com.amin.tvos.data.liveChannelSections
import com.amin.tvos.data.liveChannelKey
import com.amin.tvos.data.liveChannelSources
import com.amin.tvos.data.liveHealthIsFresh
import com.amin.tvos.data.liveStations
import com.amin.tvos.data.localizedLiveName
import com.amin.tvos.data.model.LiveHealthStatus
import com.amin.tvos.ui.theme.AminTvTheme
import kotlinx.coroutines.delay
import java.net.URI
import com.amin.tvos.ui.theme.AminShapes

class LiveTvActivity : BrowserActivity() {
    private val app get() = application as AminTvApp
    private var backupRoute: LiveChannelSource? = null
    private var selectedStationId by mutableStateOf("")
    private var focusReturn by mutableIntStateOf(0)
    private val selectedFocus = FocusRequester()

    override fun createLiveGuide(): View = ComposeView(this).apply {
        isFocusable = true
        isFocusableInTouchMode = true
        descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS
        setContent {
            AminTvTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ChannelGuide()
                }
            }
        }
    }

    override fun restoreLiveGuideFocus() {
        focusReturn++
    }

    override fun openBackupLiveRoute(): Boolean {
        val source = backupRoute ?: return false
        backupRoute = null
        Toast.makeText(this, "دارم منبع دوم شبکه را امتحان می‌کنم…", Toast.LENGTH_SHORT).show()
        return openRoute(source)
    }

    private fun selectStation(station: LiveStation) {
        if (station.primary.channel.manualPage) {
            openRoute(station.primary)
            return
        }
        if (selectedStationId == station.id && hasConfirmedLivePlayback()) {
            focusLiveMonitor()
            return
        }
        selectedStationId = station.id
        backupRoute = station.alternate
        if (openRoute(station.primary)) focusLiveGuide() else selectedStationId = ""
    }

    private fun openRoute(source: LiveChannelSource): Boolean {
        val url = runCatching { URI(source.service.url).resolve(source.channel.path) }.getOrNull()
            ?: return false
        if (!url.scheme.equals("https", ignoreCase = true) || url.host.isNullOrBlank() ||
            (source.channel.publicHls && !isCuratedPublicLiveRoute(source, url))
        ) {
            Toast.makeText(this, "آدرس امن این شبکه در دسترس نیست.", Toast.LENGTH_SHORT).show()
            return false
        }
        if (source.channel.manualPage) openOfficialPage(Uri.parse(url.toString()))
        else tuneLiveRoute(source, url.toString())
        return true
    }

    private fun openOfficialPage(uri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        val handler = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        if (handler != null && handler.activityInfo.packageName != "com.android.tv.frameworkpackagestubs") {
            try {
                startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // Android TV may not have a real browser.
            }
        }
        Toast.makeText(this, "برای باز کردن سایت رسمی، یک مرورگر سازگار لازم است.", Toast.LENGTH_LONG).show()
    }

    @Composable
    private fun ChannelGuide() {
        val services by app.servicesRepository.services.collectAsState()
        val health by app.liveChannelHealthCoordinator.health.collectAsState()
        var healthClock by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(15_000)
                healthClock = System.currentTimeMillis()
            }
        }
        // The small delay does not make a newly recorded result look like a future timestamp.
        val now = remember(health, healthClock) { maxOf(healthClock, System.currentTimeMillis()) }
        val freshHealth = remember(health, now) {
            health.mapValues { (_, reading) ->
                if (liveHealthIsFresh(reading, now)) reading
                else reading.copy(status = LiveHealthStatus.UNKNOWN, definitiveFailure = false)
            }
        }
        var scope by rememberSaveable { mutableStateOf(LiveChannelScope.IRAN_FA) }
        var category by rememberSaveable { mutableStateOf<String?>(null) }
        var confirmedOnly by rememberSaveable { mutableStateOf(false) }
        val listState = rememberLazyListState()
        var showCategories by remember { mutableStateOf(false) }
        val firstFocus = remember { FocusRequester() }
        val sources = remember(services) { liveChannelSources(services) }
        LaunchedEffect(sources) {
            app.liveChannelHealthCoordinator.retainOnly(sources.map(::liveChannelKey).toSet())
        }
        val stations = remember(sources, freshHealth) { liveStations(sources, freshHealth) }
        val scoped = remember(stations, scope) { stations.filter { liveChannelMatchesScope(it.primary, scope) } }
        val sections = remember(scoped, scope) { liveChannelSections(scoped, scope) }
        val shown = remember(sections, category, confirmedOnly, freshHealth, selectedStationId) {
            sections.mapNotNull { section ->
                if (category != null && category != section.category.id) return@mapNotNull null
                val filtered = if (confirmedOnly) section.stations.filter { station ->
                    station.id == selectedStationId || liveStationStatus(station, freshHealth) == LiveStationStatus.PLAYED
                } else section.stations
                section.copy(stations = filtered).takeIf { filtered.isNotEmpty() }
            }
        }
        LaunchedEffect(focusReturn) {
            if (focusReturn == 0) return@LaunchedEffect
            // The selected row may attach its requester one frame later. Never leave focus
            // on the first focusable view (the Back arrow): OK would then close Live TV.
            repeat(3) {
                withFrameNanos { }
                if (runCatching { selectedFocus.requestFocus() }.isSuccess) return@LaunchedEffect
            }
            runCatching { firstFocus.requestFocus() }
        }
        Column(
            Modifier.fillMaxSize()
                .background(Color(LiveGuideStyle.Rail))
                .padding(start = 20.dp, end = 20.dp, top = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "پخش زنده",
                    fontWeight = FontWeight.Bold,
                    color = Color(LiveGuideStyle.Primary),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.semantics { heading() }
                )
                GuideControl(null, onClick = { finish() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "بازگشت", Modifier.size(22.dp),
                        tint = Color(LiveGuideStyle.Secondary))
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                LiveChannelScope.entries.forEach { item ->
                    GuideControl(
                        active = item == scope,
                        modifier = Modifier.weight(1f).then(
                            if (item == scope) Modifier.focusRequester(firstFocus) else Modifier
                        ),
                        role = Role.Tab,
                        onClick = {
                            scope = item
                            category = null
                            confirmedOnly = false
                            listState.requestScrollToItem(0)
                        }
                    ) {
                        Text(
                            if (item == LiveChannelScope.ALL) "همه" else item.label,
                            color = Color(if (item == scope) LiveGuideStyle.Primary else LiveGuideStyle.Secondary),
                            maxLines = 1,
                            style = MaterialTheme.typography.labelLarge
                        )
                        if (item == scope) {
                            Box(Modifier.align(Alignment.BottomCenter).width(28.dp).height(2.dp)
                                .background(Color(LiveGuideStyle.Accent)))
                        }
                    }
                }
            }
            HorizontalDivider(color = Color(LiveGuideStyle.Divider))
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val categoryLabel = sections.firstOrNull { it.category.id == category }?.category?.label ?: "همهٔ دسته‌ها"
                Box(Modifier.weight(1f)) {
                    GuideControl(null, modifier = Modifier.fillMaxWidth(), onClick = { showCategories = true }) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(categoryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                                color = Color(LiveGuideStyle.Primary), style = MaterialTheme.typography.bodyMedium)
                            Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(20.dp), tint = Color(LiveGuideStyle.Secondary))
                        }
                    }
                    DropdownMenu(
                        expanded = showCategories,
                        onDismissRequest = { showCategories = false },
                        modifier = Modifier.widthIn(min = 200.dp).heightIn(max = 360.dp),
                        containerColor = Color(LiveGuideStyle.Surface)
                    ) {
                        DropdownMenuItem(
                            text = { Text("همهٔ دسته‌ها") },
                            onClick = {
                                category = null
                                showCategories = false
                                listState.requestScrollToItem(0)
                            },
                            trailingIcon = if (category == null) ({ Icon(Icons.Filled.Check, null) }) else null
                        )
                        sections.forEach { section ->
                            DropdownMenuItem(
                                text = { Text(section.category.label) },
                                onClick = {
                                    category = section.category.id
                                    showCategories = false
                                    listState.requestScrollToItem(0)
                                },
                                trailingIcon = if (category == section.category.id) ({ Icon(Icons.Filled.Check, null) }) else null
                            )
                        }
                    }
                }
                GuideControl(
                    active = confirmedOnly,
                    onClick = {
                        confirmedOnly = !confirmedOnly
                        listState.requestScrollToItem(0)
                    }
                ) {
                    Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (confirmedOnly) Icons.Filled.Check else Icons.Filled.Tune, null, Modifier.size(17.dp),
                            tint = Color(LiveGuideStyle.Secondary))
                        Spacer(Modifier.width(6.dp))
                        Text("پخش‌شده‌ها", color = Color(LiveGuideStyle.Primary), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            HorizontalDivider(color = Color(LiveGuideStyle.Divider))
            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("شبکه‌ای برای این فیلتر نیست", color = Color(LiveGuideStyle.Secondary), textAlign = TextAlign.Center)
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    shown.forEach { section ->
                        item("header:" + section.category.id) {
                            Text(
                                section.category.label,
                                color = Color(LiveGuideStyle.Secondary),
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 8.dp).semantics { heading() }
                            )
                        }
                        items(section.stations, key = { it.id }) { station ->
                            ChannelRow(station, liveStationStatus(station, freshHealth),
                                section.category == LiveChannelCategory.GEM)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun GuideControl(
        active: Boolean?,
        modifier: Modifier = Modifier,
        role: Role = Role.Button,
        onClick: () -> Unit,
        content: @Composable BoxScope.() -> Unit
    ) {
        val interaction = remember { MutableInteractionSource() }
        val focused by interaction.collectIsFocusedAsState()
        val hovered by interaction.collectIsHoveredAsState()
        val shape = AminShapes.Small
        val fill = when {
            focused || hovered -> Color(LiveGuideStyle.Focused)
            active == true && role != Role.Tab -> Color(LiveGuideStyle.Selected)
            else -> Color.Transparent
        }
        Box(
            modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .clip(shape).background(fill)
                .then(if (focused) Modifier.border(2.dp, Color(LiveGuideStyle.FocusRing), shape) else Modifier)
                .semantics { if (active != null) selected = active }
                .hoverable(interaction)
                .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(),
                    role = role, onClick = onClick),
            contentAlignment = Alignment.Center,
            content = content
        )
    }

    @Composable
    private fun ChannelRow(station: LiveStation, status: LiveStationStatus, gem: Boolean) {
        val source = station.primary
        val name = localizedLiveName(source)
        val logoUrl = source.channel.logoUrl
        val active = station.id == selectedStationId
        val statusLabel = when (status) {
            LiveStationStatus.PLAYED -> "پخش موفق"
            LiveStationStatus.FAILED -> "پخش ناموفق"
            LiveStationStatus.UNTESTED -> "تست‌نشده"
            LiveStationStatus.UNCERTAIN -> "نتیجه نامشخص"
        }
        val statusColor = when (status) {
            LiveStationStatus.PLAYED -> LiveGuideStyle.Played
            LiveStationStatus.FAILED -> LiveGuideStyle.Failed
            LiveStationStatus.UNTESTED, LiveStationStatus.UNCERTAIN -> LiveGuideStyle.Unverified
        }
        var logoLoaded by remember(logoUrl) { mutableStateOf(false) }
        val logo = remember(logoUrl) { ImageRequest.Builder(this).data(logoUrl).size(128, 128).build() }
        val focusModifier = if (active) Modifier.focusRequester(selectedFocus) else Modifier
        GuideControl(
            active = active,
            modifier = focusModifier.fillMaxWidth()
                .onPreviewKeyEvent { key ->
                    key.type == KeyEventType.KeyDown && key.key == Key.DirectionRight && focusLiveMonitor()
                },
            onClick = { selectStation(station) }
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(5.dp))
                        .background(Color(if (gem) LiveGuideStyle.LogoMatte else LiveGuideStyle.Surface)),
                    contentAlignment = Alignment.Center
                ) {
                    if (!logoLoaded) {
                        Text(
                            name.substringBefore(' ').take(3).uppercase(),
                            fontWeight = FontWeight.Bold,
                            color = Color(if (gem) LiveGuideStyle.Rail else LiveGuideStyle.Secondary),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    if (logoUrl.isNotBlank()) AsyncImage(
                        logo, contentDescription = null, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(4.dp),
                        onSuccess = { logoLoaded = true },
                        onError = { logoLoaded = false }
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color(LiveGuideStyle.Primary),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold
                    )
                    val subtitle = when {
                        source.channel.manualPage -> "سایت رسمی"
                        station.alternate != null -> "دو مسیر پخش"
                        else -> source.service.sourceLabel.ifBlank { source.service.name }
                    }
                    Text("$statusLabel · $subtitle", color = Color(LiveGuideStyle.Secondary),
                        style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) {
                    if (active) Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp), tint = Color(LiveGuideStyle.Accent))
                }
                Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(9.dp).background(Color(statusColor), CircleShape))
                }
            }
        }
    }
}
