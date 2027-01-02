package com.amin.tvos.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.http.SslError
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.WebViewFeature
import androidx.webkit.WebViewCompat
import android.webkit.WebViewClient
import android.webkit.WebResourceResponse
import android.widget.FrameLayout
import android.widget.Toast
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.amin.tvos.AminTvApp
import com.amin.tvos.data.ContentMetadataPolicy
import com.amin.tvos.data.LiveChannelSource
import com.amin.tvos.data.isDefinitiveLivePageFailure
import com.amin.tvos.data.liveChannelKey
import com.amin.tvos.data.localizedLiveName
import com.amin.tvos.data.model.ResumeStrategy
import com.amin.tvos.data.model.StreamingService
import com.amin.tvos.data.model.UserAgentMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Mouse-first browser shell for Android TV.
 *
 * Important rules:
 *  - The content/player is never covered by floating controls.
 *  - Login/QR pages may use the configured reduced scale.
 *  - Content and player pages always render at 100%.
 *  - Video fullscreen is handled by WebChromeClient's native custom-view path.
 *  - No stream extraction, authentication bypass, or protected-content access.
 */
open class BrowserActivity : ComponentActivity() {

    private enum class KeyboardPhase {
        CLOSED,
        EDITING,
        MOVING_NEXT,
        SUBMITTING
    }

    private data class BrowserKeyboardSession(
        val phase: KeyboardPhase = KeyboardPhase.CLOSED,
        val sessionId: Long = 0L,
        val targetToken: String = "",
        val inputKind: KeyboardInputKind = KeyboardInputKind.TEXT
    )

    companion object {
        private const val EXTRA_SERVICE_ID = "service_id"
        private const val EXTRA_URL = "url"
        private const val EXTRA_RESUME_POSITION = "resume_position"
        private const val EXTRA_CONTENT_URL = "content_url"
        private const val EXTRA_CONTENT_TITLE = "content_title"
        private const val EXTRA_CONTENT_POSTER = "content_poster"
        private const val EXTRA_CONTENT_BACKDROP = "content_backdrop"
        private const val EXTRA_EPISODE_LABEL = "episode_label"
        private const val EXTRA_AUTO_RESUME = "auto_resume"
        private const val EXTRA_RESUME_STRATEGY = "resume_strategy"
        private const val EXTRA_ACTION_BUTTON_PATTERNS = "action_button_patterns"
        private const val EXTRA_DIRECT_PLAY = "direct_play"
        private const val EXTRA_LIVE_THEATER_MODE = "live_theater_mode"
        private const val EXTRA_LIVE_PLAYER_ID = "live_player_id"
        private const val EXTRA_LIVE_CHANNEL_KEY = "live_channel_key"
        private const val EXTRA_SM_SEASON = "sm_season"
        private const val EXTRA_SM_QUALITY = "sm_quality"
        private const val EXTRA_SM_EPISODE = "sm_episode"
        private const val PLAYBACK_PREPARATION_TIMEOUT_MS = 20_000L
        private const val LIVE_SLOW_START_PASSES = 2
        private const val LIVE_SLOW_START_STEP_MS = 4_000L
        private const val ACTION_RETRY_COOLDOWN_MS = 850L

        fun intent(
            context: Context,
            serviceId: String,
            url: String,
            resumePosition: Long = 0L,
            contentUrl: String = "",
            contentTitle: String = "",
            contentPoster: String = "",
            contentBackdrop: String = "",
            autoResume: Boolean = false,
            /** Follow the site's own best Play-online option instead of stopping on detail. */
            directPlay: Boolean = false,
            resumeStrategyOverride: ResumeStrategy? = null,
            actionButtonTextPatterns: List<String> = emptyList(),
            liveTheaterMode: Boolean = false,
            livePlayerId: String? = null,
            smSeason: String? = null,
            smQuality: String? = null,
            smEpisode: String? = null,
            liveChannelKey: String? = null,
            episodeLabel: String? = null
        ): Intent =
            Intent(context, if(serviceId == FarsiLandPolicy.ID) FarsiLandActivity::class.java else BrowserActivity::class.java)
                .putExtra(EXTRA_SERVICE_ID, serviceId)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_RESUME_POSITION, resumePosition)
                .putExtra(EXTRA_CONTENT_URL, contentUrl)
                .putExtra(EXTRA_CONTENT_TITLE, contentTitle)
                .putExtra(EXTRA_CONTENT_POSTER, contentPoster)
                .putExtra(EXTRA_CONTENT_BACKDROP, contentBackdrop)
                .putExtra(EXTRA_EPISODE_LABEL, episodeLabel)
                .putExtra(EXTRA_AUTO_RESUME, autoResume)
                .putExtra(EXTRA_DIRECT_PLAY, directPlay)
                .putExtra(EXTRA_LIVE_THEATER_MODE, liveTheaterMode)
                .putExtra(EXTRA_LIVE_PLAYER_ID, livePlayerId)
                .putExtra(EXTRA_LIVE_CHANNEL_KEY, liveChannelKey)
                .putExtra(EXTRA_RESUME_STRATEGY, resumeStrategyOverride?.name)
                .putExtra(EXTRA_SM_SEASON, smSeason)
                .putExtra(EXTRA_SM_QUALITY, smQuality)
                .putExtra(EXTRA_SM_EPISODE, smEpisode)
                .putStringArrayListExtra(
                    EXTRA_ACTION_BUTTON_PATTERNS,
                    ArrayList(actionButtonTextPatterns)
                )
    }

    private lateinit var root: FrameLayout
    private lateinit var webView: WebView
    private lateinit var playbackLoadingView: PlaybackLoadingView
    private lateinit var errorView: TvErrorView
    private lateinit var mouseKeyboard: MouseKeyboardOverlay
    private lateinit var quickMenu: QuickMenuOverlay
    lateinit var playbackSessionController: PlaybackSessionController
    private var livePrePlayOverlay: LivePrePlayOverlay? = null

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private var serviceId = ""
    private var serviceName = ""
    private var serviceProfile: StreamingService? = null
    private var serviceAdapter: ServiceAdapter? = null
    private var loginZoomPercent = 85
    private var lastFailedUrl: String? = null
    private var requestedResumePosition = 0L
    private var resumeApplied = false
    private var autoResumeRequested = false
    private var autoResumeActionTriggered = false
    private var directPlayRequested = false
    private var directPlayTriggered = false
    private var directPlayProbeInFlight = false
    private var playbackAutoStartConfirmed = false
    private var playbackAutoStartScheduledUrl = ""
    private var continueProbeInFlight = false
    private var playbackAutomationTimedOut = false
    private var lastDirectPlayAttemptAt = 0L
    private var lastContinueAttemptAt = 0L
    private var liveTheaterModeRequested = false
    private var liveTheaterModeApplied = false
    private var liveProviderPageUrl = ""
    private var liveOptimizedPageUrl = ""
    private var liveEmbedFallbackUsed = false
    private var livePlaybackConfirmed = false
    private var livePreviewFrame: LivePreviewFrame? = null
    private var activeLiveChannelKey: String? = null
    private var tunedLiveSource: LiveChannelSource? = null
    private var publicLivePlayer: PublicLivePlayer? = null
    private var liveTuneGeneration = 0L
    private var liveGuideAwaitingPage = false
    private var liveGuideNavigationStarted = false
    private var requestedLivePlayerId: String? = null
    private var livePlayerCandidates: List<String> = emptyList()
    private var livePlayerAttemptIndex = -1
    private var livePlayerAttemptToken = 0L
    private var liveFallbackScheduledToken = Long.MIN_VALUE
    private var liveSlowStartPasses = 0
    private var liveOfflineGeneration = Long.MIN_VALUE
    private var livePlayerSelectionApplied = false
    private var requestedResumeStrategy: ResumeStrategy? = null
    private var requestedActionButtonPatterns: List<String> = emptyList()
    private var smSeason: String? = null
    private var smQuality: String? = null
    private var smEpisode: String? = null
    private var episodeSelectionDispatched = false
    private var pendingEpisodeAction = ""

    private var keyboardOpenSuppressedUntil = 0L
    private var keyboardSessionSequence = 0L
    private var keyboardSession = BrowserKeyboardSession()

    private var lastContentUrl = ""
    private var lastContentTitle = ""
    private var lastContentPoster = ""
    private var lastContentBackdrop = ""

    private var currentTitle = ""
    private var currentPoster = ""
    private var currentResumePosition = 0L
    private var currentDuration = 0L
    private var currentIsPlayable = false

    // Remote shortcut for the site's own skip-intro / next-episode button (see PlayerAssist).
    private var assistChip: PlayerAssistChip? = null
    private var assistKeyConsumed = false
    private var assistQuietUntil = 0L
    private var assistShownAt = 0L
    private var assistStartLeft = -1.0
    private var assistAutoFiredFor: String? = null
    private var assistEpisodeKey: String? = null
    private var pendingNextStart: String? = null
    private var nextStartDeadline = 0L
    private val assistHandler = Handler(Looper.getMainLooper())
    private val assistRunnable = object : Runnable {
        override fun run() {
            val chip = assistChip ?: return
            val config = PlayerAssist.config(serviceId) ?: return
            if (!::webView.isInitialized || isFinishing || isDestroyed) return
            if (quickMenu.isShowing || mouseKeyboard.isShowing ||
                playbackLoadingView.isShowing || System.currentTimeMillis() < assistQuietUntil) {
                hideAssistChip()
            } else {
                webView.evaluateJavascript(PlayerAssist.probeScript(config)) { answer ->
                    updateAssistChip(config, PlayerAssist.parse(answer))
                }
            }
            assistHandler.postDelayed(this, 500L)
        }
    }

    private fun hideAssistChip() {
        assistChip?.hide()
        assistShownAt = 0L
        assistStartLeft = -1.0
    }

    private fun updateAssistChip(config: PlayerAssist.Config, probe: PlayerAssist.Probe?) {
        pendingNextStart?.let { previous ->
            if (android.os.SystemClock.elapsedRealtime() > nextStartDeadline) {
                pendingNextStart = null
            } else if (probe != null && probe.duration > 0 && probe.left > 60 &&
                PlayerAssist.episodeKey(webView.url, probe) != previous) {
                pendingNextStart = null
                if (PlayerAssist.needsStart(previous, webView.url, probe)) {
                    webView.evaluateJavascript(PlayerAssist.startScript(), null)
                }
            }
        }
        val chip = assistChip ?: return
        val action = PlayerAssist.decide(config, probe)
        if (probe == null || action == null) {
            hideAssistChip()
            return
        }
        val now = System.currentTimeMillis()
        if (assistShownAt == 0L || chip.action != action) {
            assistShownAt = now
            assistStartLeft = probe.left
        }
        // Seeking back while the chip is up restarts the countdown bar from there.
        if (probe.left > assistStartLeft) assistStartLeft = probe.left
        if (action == PlayerAssist.Action.NEXT_EPISODE) {
            val key = PlayerAssist.episodeKey(webView.url, probe)
            assistEpisodeKey = key
            if (PlayerAssist.shouldAutoAdvance(probe, now - assistShownAt, assistAutoFiredFor == key)) {
                assistAutoFiredFor = key
                pressAssist(config, action, automatic = true)
                return
            }
            chip.show(action, PlayerAssist.secondsUntilAuto(probe),
                PlayerAssist.progress(assistStartLeft, probe.left))
        } else {
            chip.show(action, null, 0f)
        }
        chip.bringToFront()
    }

    private fun pressAssist(config: PlayerAssist.Config, action: PlayerAssist.Action, automatic: Boolean) {
        hideAssistChip()
        // One press, one click: no repeat until the page has had time to react.
        assistQuietUntil = System.currentTimeMillis() + 5_000L
        Log.i("AminPlayerAssist", "press service=$serviceId action=$action auto=$automatic")
        if ((serviceId == "filmrooz" || serviceId == "mymoviz") &&
            action == PlayerAssist.Action.NEXT_EPISODE) {
            pendingNextStart = assistEpisodeKey
            nextStartDeadline = android.os.SystemClock.elapsedRealtime() + 15_000L
        }
        webView.evaluateJavascript(PlayerAssist.clickScript(config, action), null)
    }

    private val metadataHandler = Handler(Looper.getMainLooper())
    private val playbackAutomationHandler = Handler(Looper.getMainLooper())
    private val playbackStartupGate = FarsiLandStartupGate()
    private var observingPlaybackStart = false
    private val playbackAutomationTimeout = Runnable {
        if (
            !directPlayTriggered &&
            !autoResumeActionTriggered &&
            ::playbackLoadingView.isInitialized
        ) {
            playbackAutomationTimedOut = true
            playbackLoadingView.hide()
            Toast.makeText(
                this,
                "پخش خودکار آماده نشد؛ صفحه فیلم برای انتخاب دستی باز است.",
                Toast.LENGTH_LONG
            ).show()
            webView.requestFocus()
        }
    }
    private val metadataRunnable = object : Runnable {
        override fun run() {
            if (::webView.isInitialized && !isFinishing && !isDestroyed) {
                webView.url?.let { captureResumeMetadata(it) }
                metadataHandler.postDelayed(this, 15_000L)
            }
        }
    }

    private val app get() = application as AminTvApp

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemUi()

        serviceId = intent.getStringExtra(EXTRA_SERVICE_ID).orEmpty()
        activeLiveChannelKey = intent.getStringExtra(EXTRA_LIVE_CHANNEL_KEY)
        val startUrl = intent.getStringExtra(EXTRA_URL).orEmpty()
        liveProviderPageUrl = startUrl
        requestedResumePosition = intent.getLongExtra(EXTRA_RESUME_POSITION, 0L)
        lastContentUrl = intent.getStringExtra(EXTRA_CONTENT_URL).orEmpty()
        lastContentTitle = intent.getStringExtra(EXTRA_CONTENT_TITLE).orEmpty()
        lastContentPoster = intent.getStringExtra(EXTRA_CONTENT_POSTER).orEmpty()
        lastContentBackdrop = intent.getStringExtra(EXTRA_CONTENT_BACKDROP).orEmpty()
        autoResumeRequested = intent.getBooleanExtra(EXTRA_AUTO_RESUME, false)
        directPlayRequested = intent.getBooleanExtra(EXTRA_DIRECT_PLAY, false)
        liveTheaterModeRequested =
            intent.getBooleanExtra(EXTRA_LIVE_THEATER_MODE, false)
        requestedLivePlayerId = intent.getStringExtra(EXTRA_LIVE_PLAYER_ID)
        requestedResumeStrategy = intent.getStringExtra(EXTRA_RESUME_STRATEGY)
            ?.let { name ->
                ResumeStrategy.entries.firstOrNull { it.name == name }
            }
        requestedActionButtonPatterns =
            intent.getStringArrayListExtra(EXTRA_ACTION_BUTTON_PATTERNS).orEmpty()
        smSeason = intent.getStringExtra(EXTRA_SM_SEASON)
        smQuality = intent.getStringExtra(EXTRA_SM_QUALITY)
        smEpisode = intent.getStringExtra(EXTRA_SM_EPISODE)

        root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            isFocusable = true
            isFocusableInTouchMode = true
        }
        webView = KeyboardSafeWebView(this).apply {
            setBackgroundColor(Color.BLACK)
            isFocusable = true
            isFocusableInTouchMode = true
        }
        errorView = TvErrorView(this) { retry() }.apply { visibility = View.GONE }

        root.addView(
            webView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        playbackLoadingView = PlaybackLoadingView(this)
        root.addView(
            playbackLoadingView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        root.addView(
            errorView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        mouseKeyboard = MouseKeyboardOverlay(
            this,
            onValueChanged = { sessionId, value ->
                updateFocusedWebInput(
                    sessionId = sessionId,
                    value = value,
                    action = null
                )
            },
            onAction = { sessionId, value, action ->
                updateFocusedWebInput(
                    sessionId = sessionId,
                    value = value,
                    action = action
                )
            },
            onDismissed = { sessionId -> releaseFocusedWebInput(sessionId) },
            onInteraction = { sessionId -> reinforceKeyboardTarget(sessionId) }
        )
        root.addView(
            mouseKeyboard,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        quickMenu = QuickMenuOverlay(this) { handleQuickAction(it) }
        playbackSessionController = PlaybackSessionController(this, webView)
        root.addView(
            quickMenu,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        if (PlayerAssist.config(serviceId) != null) {
            val dp = resources.displayMetrics.density
            assistChip = PlayerAssistChip(this).also { chip ->
                // A mouse click must land on the chip, not fall through to the
                // player below (a click there toggles pause on FilmRooz).
                chip.setOnClickListener { pressAssistByUser() }
                root.addView(
                    chip,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM or Gravity.RIGHT
                    ).apply { setMargins((56 * dp).toInt(), 0, (56 * dp).toInt(), (120 * dp).toInt()) }
                )
            }
        }
        val contentView = createLiveGuide()?.let { guide ->
            LivePreviewFrame(this, root, guide, ::restoreLiveGuideFocus).also { livePreviewFrame = it }
        } ?: root
        setContentView(contentView)
        if (autoResumeRequested || directPlayRequested) {
            playbackLoadingView.showPreparing(
                isContinue = autoResumeRequested,
                episodeLabel = requestedEpisodeLabel(),
                titleText = lastContentTitle,
                backdropUrl = lastContentBackdrop,
                posterUrl = lastContentPoster,
                pageUrl = lastContentUrl
            )
            playbackAutomationHandler.postDelayed(
                playbackAutomationTimeout,
                PLAYBACK_PREPARATION_TIMEOUT_MS
            )
        }

        configureWebView()
        setupBackNavigation()
        // The guide starts silent and does not navigate until a station is selected.
        if (livePreviewFrame != null) return

        lifecycleScope.launch {
            serviceProfile = app.servicesRepository.services.value
                .firstOrNull { it.id == serviceId }
            // BrowserActivity can also be restored or launched before Home's
            // ViewModel has populated the repository. Never continue without
            // the adapter rules: they distinguish details, roots and players.
            if (serviceProfile == null) {
                app.servicesRepository.load()
                serviceProfile = app.servicesRepository.services.value
                    .firstOrNull { it.id == serviceId }
            }
            serviceName = serviceProfile?.name ?: serviceId
            serviceAdapter = serviceProfile?.let(::ServiceAdapter)
            showFilmRoozLandscape()
            if (liveTheaterModeRequested) {
                // The provider's JW/HLS/HTML5 list describes player engines for a custom
                // URL form, not real mirrors for every channel. Start with the provider's
                // own default and only add server controls that are actually present.
                livePlayerCandidates = listOfNotNull(
                    requestedLivePlayerId?.trim()?.takeIf { it.isNotBlank() }
                )
                livePlayerAttemptIndex = if (livePlayerCandidates.isEmpty()) -1 else 0
                liveOptimizedPageUrl = optimizedLivePageUrl(startUrl)
            }
            loginZoomPercent = serviceProfile?.loginZoomPercent
                ?: app.settingsRepository.browserZoom.first()
            applyUserAgent()

            if (savedInstanceState == null) {
                val targetUrl = liveOptimizedPageUrl.ifBlank { startUrl }
                if (targetUrl != startUrl && startUrl.isNotBlank()) {
                    webView.loadUrl(targetUrl, mapOf("Referer" to startUrl))
                } else {
                    webView.loadUrl(targetUrl)
                }
            } else {
                webView.restoreState(savedInstanceState)
            }
            webView.requestFocus()
        }
    }

    protected open fun createLiveGuide(): View? = null
    protected open fun restoreLiveGuideFocus() = Unit
    protected open fun openBackupLiveRoute(): Boolean = false
    protected fun focusLiveMonitor(): Boolean = livePreviewFrame?.focusMonitor() == true
    protected fun focusLiveGuide() { livePreviewFrame?.focusGuide() }
    protected fun hasConfirmedLivePlayback(): Boolean = livePlaybackConfirmed

    protected fun tuneLiveRoute(source: LiveChannelSource, url: String) {
        val preview = livePreviewFrame ?: return
        val generation = ++liveTuneGeneration
        tunedLiveSource = source
        liveGuideAwaitingPage = true
        liveGuideNavigationStarted = false
        livePlayerAttemptToken++
        customView?.let { webView.webChromeClient?.onHideCustomView() }
        disposePublicLivePlayer()
        webView.stopLoading()
        // Stop the previous station while the next page is being fetched.
        webView.evaluateJavascript("document.querySelectorAll('video').forEach(v=>v.pause());", null)
        errorView.visibility = View.GONE
        serviceId = source.service.id
        serviceProfile = source.service
        serviceAdapter = ServiceAdapter(source.service)
        serviceName = source.service.name
        activeLiveChannelKey = liveChannelKey(source)
        lastContentTitle = localizedLiveName(source)
        lastContentPoster = source.channel.logoUrl
        liveTheaterModeRequested = true
        liveTheaterModeApplied = false
        livePlaybackConfirmed = false
        liveEmbedFallbackUsed = false
        livePlayerSelectionApplied = false
        liveFallbackScheduledToken = Long.MIN_VALUE
        liveSlowStartPasses = 0
        requestedLivePlayerId = null
        livePlayerCandidates = emptyList()
        livePlayerAttemptIndex = -1
        liveProviderPageUrl = url
        liveOptimizedPageUrl = optimizedLivePageUrl(url)
        preview.tune(lastContentTitle)
        attachLiveOverlay()
        recordLiveFailure(definitive = false)

        if (source.channel.publicHls) {
            openPublicLiveStream(url, generation)
            return
        }
        webView.visibility = View.VISIBLE

        lifecycleScope.launch {
            val defaultZoom = app.settingsRepository.browserZoom.first()
            val defaultAgent = app.settingsRepository.userAgentMode.first()
            if (generation != liveTuneGeneration || isFinishing) return@launch
            loginZoomPercent = source.service.loginZoomPercent ?: defaultZoom
            val agent = source.service.userAgent?.let { value -> UserAgentMode.entries.firstOrNull { it.name == value } }
                ?: defaultAgent
            webView.settings.userAgentString = agent.value
            val target = liveOptimizedPageUrl.ifBlank { url }
            if (target != url) webView.loadUrl(target, mapOf("Referer" to url)) else webView.loadUrl(url)
        }
    }

    private fun openPublicLiveStream(url: String, generation: Long) {
        webView.loadUrl("about:blank")
        webView.visibility = View.GONE
        val player = PublicLivePlayer(
            context = this,
            url = url,
            onFrame = { acknowledgeLivePlaying(generation) },
            onFailure = { definitive ->
                if (generation == liveTuneGeneration && !isFinishing && !isDestroyed) {
                    livePlaybackConfirmed = false
                    recordLiveFailure(definitive)
                    if (!openBackupLiveRoute()) {
                        livePreviewFrame?.markInterrupted()
                        livePrePlayOverlay?.showManualStart()
                    }
                }
            }
        )
        publicLivePlayer = player
        root.addView(player, 0, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
    }

    private fun disposePublicLivePlayer() {
        val player = publicLivePlayer ?: return
        publicLivePlayer = null
        player.release()
        root.removeView(player)
    }

    private fun retryTunedLiveRoute(): Boolean {
        val source = tunedLiveSource ?: return false
        if (liveProviderPageUrl.isBlank()) return false
        tuneLiveRoute(source, liveProviderPageUrl)
        return true
    }

    private fun attachLiveOverlay() {
        livePrePlayOverlay?.let { old ->
            old.animate().cancel()
            root.removeView(old)
        }
        livePrePlayOverlay = LivePrePlayOverlay(
            context = this,
            channelName = lastContentTitle.ifBlank { serviceName.ifBlank { "پخش زنده" } },
            posterUrl = lastContentPoster,
            onStartRequested = ::startLiveFromOverlay,
            focusRetry = livePreviewFrame == null
        ).also { overlay ->
            root.addView(overlay, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            overlay.showConnecting()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        // The Activity remains hardware accelerated. Let it composite the
        // transformed live surface without a separate cached WebView layer.
        webView.setLayerType(
            if (livePreviewFrame != null) View.LAYER_TYPE_NONE else View.LAYER_TYPE_HARDWARE,
            null
        )
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = WebSettings.LOAD_DEFAULT
            setSupportMultipleWindows(false)
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }
        // Inline trailers run JW Player on the same provider origin; JW persists mute in
        // localStorage, which used to start the real film silent. Playback never inherits a
        // stored mute: clear it before any player script reads it.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            runCatching {
                WebViewCompat.addDocumentStartJavaScript(
                    webView,
                    "try{localStorage.removeItem('jwplayer.mute');}catch(e){}",
                    setOf("*")
                )
            }
        }
        webView.addJavascriptInterface(KeyboardBridge(), "AminKeyboard")
        webView.addJavascriptInterface(PlaybackBridge(), "AminPlayback")
        webView.addJavascriptInterface(PosterBridge(), "AminPoster")
        webView.addJavascriptInterface(LiveOverlayBridge(), "AminLiveOverlay")

        if (liveTheaterModeRequested) attachLiveOverlay()

        webView.webViewClient = object : WebViewClient() {

            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? {
                if (serviceId != "parsatv" && serviceId != "babaktv") {
                    return super.shouldInterceptRequest(view, request)
                }
                val url = request.url.toString().lowercase()
                val isBabakRedirectAd = serviceId == "babaktv" &&
                    url.contains("babaktv.com/redirect/ads/")
                val babakAdPath = serviceId == "babaktv" &&
                    BABAK_AD_PATH.containsMatchIn(url)
                val isAd = isBabakRedirectAd || babakAdPath || LIVE_AD_DOMAINS.any { url.contains(it) }

                if (isAd) {
                    return WebResourceResponse("text/plain", "UTF-8", java.io.ByteArrayInputStream(ByteArray(0)))
                }

                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                // BabakTV's server links pass through a visible redirect page, so keep
                // that route working. Block only its explicit advertising redirect and
                // known ad hosts; never block the channel page or its player iframe.
                if (serviceId == "babaktv" && isBlockedBabakAdUrl(url)) return true
                return false
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                if (liveGuideAwaitingPage && !liveGuideNavigationStarted) {
                    if (url != liveProviderPageUrl && url != liveOptimizedPageUrl) return
                    liveGuideNavigationStarted = true
                }
                errorView.visibility = View.GONE
                if (liveTheaterModeRequested) {
                    livePlaybackConfirmed = false
                    liveTheaterModeApplied = false
                    livePlayerSelectionApplied = false
                    livePlayerAttemptToken += 1
                    liveFallbackScheduledToken = Long.MIN_VALUE
                    livePrePlayOverlay?.showConnecting()
                }
                observePlaybackNavigation(url)
                currentTitle = ""
                currentPoster = ""
                currentResumePosition = 0L
                currentDuration = 0L
                currentIsPlayable = false
                if (serviceAdapter?.isPlaybackUrl(url) != true) {
                    playbackAutoStartConfirmed = false
                    playbackAutoStartScheduledUrl = ""
                }
                // Remove a scale left by a previous SPA route immediately.
                view.evaluateJavascript(
                    "document.documentElement.style.zoom='100%';" +
                        "if(document.body)document.body.style.zoom='100%';",
                    null
                )
                if (liveTheaterModeRequested) {
                    // Do not wait for ads, analytics or Cloudflare's trailing iframe to
                    // finish. The first-party embed mounts its player much earlier.
                    view.postDelayed({ scheduleLiveTheaterMode(view) }, 180L)
                    view.postDelayed({ startLiveAutomatically(view) }, 220L)
                }
            }

            override fun onPageCommitVisible(view: WebView, url: String) {
                super.onPageCommitVisible(view, url)
                preferMyMovizDub(view, url)
                if (liveGuideAwaitingPage && !liveGuideNavigationStarted) return
                liveGuideAwaitingPage = false
                // Live pages can keep loading while the stream is already visible. Install
                // the provider-scoped guard here so delayed overlays are covered even when
                // onPageFinished is postponed by a long-running player request.
                installParsaTvAdGuard(view)
                if (liveTheaterModeRequested) {
                    scheduleLiveTheaterMode(view)
                    startLiveAutomatically(view)
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (livePreviewFrame != null && (url != view.url ||
                        (liveGuideAwaitingPage && !liveGuideNavigationStarted))
                ) return
                liveGuideAwaitingPage = false
                CookieManager.getInstance().flush()
                installParsaTvAdGuard(view)
                validateOptimizedLivePage(view, url)
                observePlaybackNavigation(url)
                if (isLoginRoute(url)) cancelPlaybackAutomation()
                installAdaptivePageScale(view)
                installMouseKeyboardBridge(view)
                installPlaybackBridge(view)
                schedulePlaybackAutoStart(view, url)
                captureResumeMetadata(url)
                tryRestoreResumePosition(view)
                scheduleSiteContinue(view)
                scheduleDirectPlay(view)
                scheduleLiveTheaterMode(view)
                startLiveAutomatically(view)
                scheduleLivePlayerSelection(view)
                scheduleLivePlayerFallback(view, livePlayerAttemptToken)

                if (
                    smSeason != null &&
                    smEpisode != null &&
                    !episodeSelectionDispatched &&
                    serviceAdapter?.isContentUrl(url) == true
                ) {
                    episodeSelectionDispatched = true
                    playbackSessionController.markEpisodePlaybackStarted()
                    playbackSessionController.executeFilmRoozStateMachine(smSeason!!, smQuality ?: "", smEpisode!!)
                }
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                // ParsiFlix is an SPA; route changes often do not call onPageFinished.
                view.postDelayed({ installAdaptivePageScale(view) }, 350)
                view.postDelayed({ installMouseKeyboardBridge(view) }, 400)
                view.postDelayed({ installPlaybackBridge(view) }, 450)
                view.postDelayed({ installParsaTvAdGuard(view) }, 500)
                url?.let { changedUrl ->
                    observePlaybackNavigation(changedUrl)
                    preferMyMovizDub(view, changedUrl)
                    view.postDelayed(
                        { schedulePlaybackAutoStart(view, changedUrl) },
                        500
                    )
                    view.postDelayed({ captureResumeMetadata(changedUrl) }, 900)
                    view.postDelayed({ tryRestoreResumePosition(view) }, 1_100)
                    view.postDelayed({ scheduleSiteContinue(view) }, 1_200)
                    view.postDelayed({ scheduleDirectPlay(view) }, 1_200)
                    view.postDelayed({ scheduleLiveTheaterMode(view) }, 1_250)
                    view.postDelayed({ startLiveAutomatically(view) }, 1_275)
                    view.postDelayed({ scheduleLivePlayerSelection(view) }, 1_350)
                    view.postDelayed(
                        { scheduleLivePlayerFallback(view, livePlayerAttemptToken) },
                        1_400
                    )
                }
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (publicLivePlayer != null) return
                if (request.isForMainFrame) {
                    if (
                        liveTheaterModeRequested &&
                        request.url.toString().contains("/embed.php", ignoreCase = true) &&
                        fallbackToProviderLivePage(view)
                    ) return
                    if (request.url.toString() == liveProviderPageUrl) recordLiveFailure(definitive = false)
                    if (
                        error.errorCode in setOf(ERROR_HOST_LOOKUP, ERROR_CONNECT, ERROR_IO) &&
                        reportLiveRouteFailure(request.url.toString())
                    ) return
                    livePrePlayOverlay?.visibility = View.GONE
                    cancelPlaybackAutomation()
                    lastFailedUrl = request.url.toString()
                    errorView.show(
                        title = "اتصال به $serviceName ممکن نیست",
                        message = "اتصال اینترنت را بررسی کنید و دوباره تلاش کنید."
                    )
                }
            }

            override fun onReceivedHttpError(
                view: WebView,
                request: WebResourceRequest,
                errorResponse: WebResourceResponse
            ) {
                if (!request.isForMainFrame || !liveTheaterModeRequested || livePlaybackConfirmed) return
                val code = errorResponse.statusCode
                val failedUrl = request.url.toString()
                val definitive = isDefinitiveLivePageFailure(code, failedUrl, liveProviderPageUrl)
                if (failedUrl == liveProviderPageUrl) recordLiveFailure(definitive)
                if (code != 404 && code != 410 && code !in 500..599) return
                if (failedUrl != liveProviderPageUrl && failedUrl == liveOptimizedPageUrl &&
                    fallbackToProviderLivePage(view)
                ) return
                if (reportLiveRouteFailure(failedUrl)) return
                if (definitive && livePreviewFrame != null) {
                    livePrePlayOverlay?.visibility = View.GONE
                    errorView.show(
                        title = "مسیر پخش پیدا نشد",
                        message = "صفحهٔ این شبکه در منبع فعلی موجود نیست."
                    )
                }
            }

            override fun onReceivedSslError(
                view: WebView,
                handler: SslErrorHandler,
                error: SslError
            ) {
                val errorHost = runCatching { Uri.parse(error.url).host }.getOrNull()
                val pageHost = runCatching { Uri.parse(view.url.orEmpty()).host }.getOrNull()
                val sameHost = !errorHost.isNullOrBlank() && errorHost == pageHost
                Log.w(
                    "AminemaSSL",
                    "SSL error code=${error.primaryError} host=$errorHost pageHost=$pageHost url=${error.url}"
                )

                // ParsaTV's visible JWPlayer page loads its player modules from this
                // separate CDN. The Android TV WebView rejects that CDN certificate even
                // though the normal provider page is reachable. Allow only this exact,
                // non-page subresource host so JWPlayer can initialize; never accept a
                // certificate error for the provider page or an arbitrary host.
                val trustedParsaPlayerCdn =
                    serviceId == "parsatv" &&
                        errorHost == "ssl.p.jwpcdn.com" &&
                        !sameHost
                if (trustedParsaPlayerCdn) {
                    Log.w("AminemaSSL", "Allowing known ParsaTV JWPlayer CDN subresource")
                    handler.proceed()
                    return
                }
                handler.cancel()
                if (sameHost) {
                    cancelPlaybackAutomation()
                    lastFailedUrl = error.url
                    errorView.show(
                        title = "اتصال امن برقرار نشد",
                        message = "گواهی امنیتی این سایت قابل تأیید نیست. تاریخ دستگاه و نسخه WebView را بررسی کنید."
                    )
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (customView != null) {
                    callback.onCustomViewHidden()
                    return
                }

                customView = view
                customViewCallback = callback
                webView.visibility = View.GONE
                errorView.visibility = View.GONE
                mouseKeyboard.dismiss()
                quickMenu.dismiss()
                (view.parent as? ViewGroup)?.removeView(view)
                root.addView(
                    view,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                if (playbackLoadingView.isShowing) {
                    playbackLoadingView.bringToFront()
                    observePlaybackStart()
                }
                if (livePreviewFrame == null || livePreviewFrame?.expanded == true) view.requestFocus()
                hideSystemUi()
            }

            override fun onHideCustomView() {
                val fullscreenView = customView ?: return
                root.removeView(fullscreenView)
                customView = null
                customViewCallback?.onCustomViewHidden()
                customViewCallback = null
                webView.visibility = View.VISIBLE
                if (livePreviewFrame == null || livePreviewFrame?.expanded == true) webView.requestFocus()
                hideSystemUi()
            }
        }
    }

    private suspend fun applyUserAgent() {
        val configuredMode = serviceProfile?.userAgent
            ?.let { value -> UserAgentMode.entries.firstOrNull { it.name == value } }
            ?: app.settingsRepository.userAgentMode.first()
        configuredMode.value?.let { webView.settings.userAgentString = it }
    }

    /**
     * ParsaTV publishes a first-party embed page for every channel. It contains only the
     * provider player, starts it automatically and avoids loading the full directory page.
     * The original channel page is passed as Referer; no media URL is read or constructed.
     */
    private fun optimizedLivePageUrl(pageUrl: String): String {
        if (serviceId != "parsatv" || !liveTheaterModeRequested) return pageUrl
        val marker = "/name="
        val channelName = pageUrl.substringAfter(marker, "")
            .substringBefore('?')
            .substringBefore('#')
            .trim('/')
        if (channelName.isBlank()) return pageUrl
        val source = Uri.parse(pageUrl)
        return Uri.Builder()
            .scheme(source.scheme ?: "https")
            .authority(source.authority ?: "www.parsatv.com")
            .appendPath("embed.php")
            .appendQueryParameter("name", channelName)
            .appendQueryParameter("auto", "true")
            .build()
            .toString()
    }

    private fun validateOptimizedLivePage(view: WebView, pageUrl: String) {
        if (
            !liveTheaterModeRequested ||
            !pageUrl.contains("/embed.php", ignoreCase = true) ||
            liveEmbedFallbackUsed
        ) return
        val generation = liveTuneGeneration
        view.postDelayed({
            if (generation != liveTuneGeneration || pageUrl != view.url) return@postDelayed
            view.evaluateJavascript(
                """
                    (function() {
                      var hasPlayer = !!document.querySelector(
                        '#jwliveplayer,.jwplayer,video,iframe[allowfullscreen]'
                      );
                      var text = (document.body && document.body.innerText || '').toLowerCase();
                      var rejected = text.indexOf('please visit the page from its main source') >= 0 ||
                                     text.indexOf('error 404') >= 0;
                      return JSON.stringify({hasPlayer:hasPlayer,rejected:rejected});
                    })();
                """.trimIndent()
            ) { raw ->
                val result = decodeJavascriptJson(raw)
                if (generation == liveTuneGeneration && (
                    result?.optBoolean("rejected") == true ||
                    result?.optBoolean("hasPlayer") == false
                )) {
                    fallbackToProviderLivePage(view)
                }
            }
        }, 650L)
    }

    private fun recordLiveFailure(definitive: Boolean) {
        if (livePreviewFrame == null || !liveTheaterModeRequested || livePlaybackConfirmed || isFinishing) return
        activeLiveChannelKey?.let { app.liveChannelHealthCoordinator.recordPlaybackFailure(it, definitive) }
    }

    private fun reportLiveRouteFailure(url: String): Boolean {
        if (livePreviewFrame == null || !liveTheaterModeRequested || livePlaybackConfirmed || isFinishing ||
            url.isBlank() || (url != liveProviderPageUrl && url != liveOptimizedPageUrl)
        ) return false
        return openBackupLiveRoute()
    }

    private fun fallbackToProviderLivePage(view: WebView): Boolean {
        if (
            liveEmbedFallbackUsed ||
            liveProviderPageUrl.isBlank() ||
            liveProviderPageUrl == view.url
        ) return false
        liveEmbedFallbackUsed = true
        livePrePlayOverlay?.showConnecting()
        view.loadUrl(liveProviderPageUrl)
        return true
    }

    /**
     * Applies reduced scale only to login/QR routes. Player/content routes remain
     * at 100%, preventing the clipped player seen in the prototype.
     *
     * A MutationObserver handles QR dialogs and video players mounted later by
     * ParsiFlix's single-page application.
     */
    private fun installAdaptivePageScale(view: WebView = webView) {
        val zoom = loginZoomPercent.coerceIn(60, 100)
        val playerSelector = JSONObject.quote(
            serviceAdapter?.playerSelectors.orEmpty().joinToString(",").ifBlank {
                "video,iframe[allowfullscreen],.video-js,.plyr," +
                    "[class*='video-player' i],[class*='player-wrapper' i]"
            }
        )
        val script = """
            (function() {
              window.__aminLoginZoom = $zoom;
              window.__aminPlayerSelector = $playerSelector;

              function visible(el) {
                if (!el) return false;
                var r = el.getBoundingClientRect();
                var s = window.getComputedStyle(el);
                return r.width > 24 && r.height > 24 &&
                       s.display !== 'none' && s.visibility !== 'hidden';
              }

              function isPlayerPage() {
                var video = Array.from(document.querySelectorAll('video')).some(visible);
                var player = Array.from(
                  document.querySelectorAll(window.__aminPlayerSelector)
                ).some(visible);
                return video || player || !!document.fullscreenElement ||
                       !!document.webkitFullscreenElement;
              }

              function isLoginOrQrPage() {
                var path = (location.pathname + location.hash).toLowerCase();
                var route = /login|signin|sign-in|auth|device|pair|qr/.test(path);
                var qr = Array.from(document.querySelectorAll(
                  '[class*="qr" i], [id*="qr" i], img[src*="qr" i], canvas'
                )).some(function(el) {
                  if (!visible(el)) return false;
                  var r = el.getBoundingClientRect();
                  return r.width > 100 && r.height > 100;
                });
                return route || qr;
              }

              window.__aminApplyScale = function() {
                var scale = isPlayerPage() ? 100 :
                            (isLoginOrQrPage() ? window.__aminLoginZoom : 100);
                document.documentElement.style.setProperty('zoom', scale + '%', 'important');
                if (document.body) {
                  document.body.style.setProperty('zoom', '100%', 'important');
                }
                return scale;
              };

              window.__aminApplyScale();

              if (window.__aminScaleObserver) window.__aminScaleObserver.disconnect();
              var timer = 0;
              window.__aminScaleObserver = new MutationObserver(function() {
                clearTimeout(timer);
                timer = setTimeout(window.__aminApplyScale, 120);
              });
              window.__aminScaleObserver.observe(
                document.documentElement,
                { childList: true, subtree: true, attributes: true,
                  attributeFilter: ['class', 'style', 'src'] }
              );
            })();
        """.trimIndent()
        view.evaluateJavascript(script, null)
    }

    /** Hooks normal website inputs to Aminema's mouse-clickable keyboard. */
    private fun installMouseKeyboardBridge(view: WebView = webView) {
        val script = """
            (function() {
              if (window.__aminKeyboardInstalled) return;
              window.__aminKeyboardInstalled = true;
              window.__aminKeyboardTokens = new WeakMap();
              window.__aminKeyboardTokenSequence = 0;

              function editable(el) {
                if (!el) return false;
                var tag = (el.tagName || '').toLowerCase();
                var type = (el.type || 'text').toLowerCase();
                return (tag === 'input' || tag === 'textarea' ||
                        el.isContentEditable) &&
                       !/button|submit|checkbox|radio|file|range|color/.test(type);
              }

              function targetToken(el) {
                if (!el) return '';
                var token = window.__aminKeyboardTokens.get(el);
                if (!token) {
                  token = String(++window.__aminKeyboardTokenSequence);
                  window.__aminKeyboardTokens.set(el, token);
                }
                return token;
              }
              window.__aminKeyboardTargetToken = targetToken;

              function markExplicitTarget(event) {
                var el = event.target;
                if (!editable(el)) return;
                window.__aminExplicitKeyboardTarget = el;
                window.__aminExplicitKeyboardTargetAt = Date.now();
              }
              document.addEventListener('pointerdown', markExplicitTarget, true);
              document.addEventListener('mousedown', markExplicitTarget, true);
              document.addEventListener('touchstart', markExplicitTarget, true);

              document.addEventListener('focusin', function(event) {
                if (Date.now() < (window.__aminKeyboardSuppressUntil || 0)) return;
                var el = event.target;
                if (!editable(el)) return;
                var type = (el.type || 'text').toLowerCase();

                var explicit = window.__aminExplicitKeyboardTarget === el &&
                  Date.now() - (window.__aminExplicitKeyboardTargetAt || 0) < 1200;
                var locked = window.__aminKeyboardTarget;

                // Caps/language rebuilds on some boxes briefly restore WebView
                // focus to the first input. Keep Password locked unless the
                // user actually clicked/touched another website field.
                if (
                  locked && locked !== el &&
                  (locked.type || '').toLowerCase() === 'password' &&
                  !explicit
                ) {
                  // Refocusing synchronously from inside focusin is ignored by
                  // some older WebView builds. Repeat on the next event-loop
                  // turn so the visible website focus also returns to Password.
                  setTimeout(function() {
                    if (window.__aminKeyboardTarget !== locked) return;
                    try { locked.focus({preventScroll:true}); }
                    catch (_) { try { locked.focus(); } catch (_) {} }
                  }, 0);
                  return;
                }

                window.__aminActiveInput = el;
                window.__aminKeyboardTarget = el;
                var value = type === 'password' ? '' : (el.value || el.textContent || '');
                if (window.AminKeyboard) {
                  window.AminKeyboard.open(
                    type,
                    String(value).slice(0, 160),
                    explicit,
                    targetToken(el)
                  );
                }
              }, true);
            })();
        """.trimIndent()
        view.evaluateJavascript(script, null)
    }

    /**
     * Reports only real HTML5 playback events. The bridge intentionally sends
     * the top-level page URL and never reads or stores video.currentSrc.
     */
    private fun installPlaybackBridge(view: WebView = webView) {
        val script = """
            (function() {
              if (window.__aminPlaybackInstalled) return;
              window.__aminPlaybackInstalled = true;
              window.__aminLastPlaybackReport = 0;
              // Only suppress the player surface outline, never the controls.
              if (location.origin === 'https://app.parsiflix.com') {
                var playerStyle = document.createElement('style');
                playerStyle.textContent = 'div[class*="_playerWrapper_"][tabindex]:focus { outline:none!important; }';
                document.head.appendChild(playerStyle);
              }

              // The already-verified ParsiFlix episode rows supply semantic numbers.
              // Observe ordinary user clicks; never read their playback href/src.
              document.addEventListener('click', function(event) {
                var target = event.target;
                var row = target && target.closest && target.closest('[class*="_episodeItem_"]');
                if (!row || !target.closest('button,a,[role="button"]')) return;
                var season = row.closest('[class*="_seasonItem_"]');
                var seasons = Array.from(document.querySelectorAll('[class*="_seasonItem_"]'));
                var seasonIndex = seasons.indexOf(season);
                var numberNode = row.querySelector('[class*="_episodeNumber_"]');
                var text = (numberNode ? numberNode.textContent : row.textContent) || '';
                text = text.replace(/[۰-۹]/g, function(c) { return '۰۱۲۳۴۵۶۷۸۹'.indexOf(c); })
                  .replace(/[٠-٩]/g, function(c) { return '٠١٢٣٤٥٦٧٨٩'.indexOf(c); });
                var number = text.trim().match(/^([0-9]+)$/) || text.match(/قسمت\s*([0-9]+)/);
                if (seasonIndex >= 0 && number && window.AminPlayback) {
                  window.AminPlayback.selectEpisode('#parsiflix-s' + seasonIndex + '-epnum-' + number[1]);
                }
              }, true);

              function report(video, reason) {
                if (!video || !window.AminPlayback) return;
                // A loaded poster/video is not evidence of playback. Checkpoints
                // must not create a Continue record for an unplayed episode.
                if (reason === 'play' || (video.played && video.played.length > 0)) {
                  video.__aminPlaybackStarted = true;
                }
                if (!video.__aminPlaybackStarted) return;
                var now = Date.now();
                if (reason === 'timeupdate' &&
                    now - window.__aminLastPlaybackReport < 10000) return;
                window.__aminLastPlaybackReport = now;
                var duration = isFinite(video.duration)
                  ? Math.round(video.duration * 1000) : 0;
                var position = isFinite(video.currentTime)
                  ? Math.round(video.currentTime * 1000) : 0;
                var heading = Array.from(document.querySelectorAll('h1,h2'))
                  .find(function(el) {
                    var text = (el.innerText || '').trim();
                    return text.length > 1 && text.length < 140;
                  });
                window.AminPlayback.update(JSON.stringify({
                  pageUrl: location.href,
                  referrer: document.referrer || '',
                  title: heading ? heading.innerText.trim() : (document.title || ''),
                  poster: video.poster || '',
                  position: position,
                  duration: duration,
                  reason: reason
                }));
              }

              window.__aminReportActivePlayback = function(reason) {
                var video = document.querySelector('video');
                if (video) report(video, reason || 'checkpoint');
              };

              document.addEventListener('play', function(event) {
                if (event.target && event.target.tagName === 'VIDEO') {
                  report(event.target, 'play');
                }
              }, true);
              document.addEventListener('timeupdate', function(event) {
                if (event.target && event.target.tagName === 'VIDEO') {
                  report(event.target, 'timeupdate');
                }
              }, true);
              document.addEventListener('pause', function(event) {
                if (event.target && event.target.tagName === 'VIDEO') {
                  report(event.target, 'pause');
                }
              }, true);
              document.addEventListener('ended', function(event) {
                if (event.target && event.target.tagName === 'VIDEO') {
                  report(event.target, 'ended');
                }
              }, true);
            })();
        """.trimIndent()
        view.evaluateJavascript(script, null)
    }

    private inner class KeyboardBridge {
        @JavascriptInterface
        fun open(
            inputType: String?,
            initialValue: String?,
            explicitUserTarget: Boolean,
            targetToken: String?
        ) {
            runOnUiThread {
                if (SystemClock.uptimeMillis() < keyboardOpenSuppressedUntil) {
                    return@runOnUiThread
                }
                val requestedType = inputType.orEmpty().take(24)
                val requestedToken = targetToken.orEmpty().take(40)
                if (requestedToken.isBlank()) return@runOnUiThread

                when (keyboardSession.phase) {
                    KeyboardPhase.MOVING_NEXT,
                    KeyboardPhase.SUBMITTING -> return@runOnUiThread

                    KeyboardPhase.EDITING -> {
                        // Refocus/recomposition of the same DOM node must not
                        // reset the native password buffer. A different field
                        // may only take ownership after a real pointer/touch.
                        if (keyboardSession.targetToken == requestedToken) {
                            reinforceKeyboardTarget(keyboardSession.sessionId)
                            return@runOnUiThread
                        }
                        if (!explicitUserTarget) return@runOnUiThread
                    }

                    KeyboardPhase.CLOSED -> Unit
                }

                openKeyboardSession(
                    targetToken = requestedToken,
                    inputType = requestedType,
                    initialValue = initialValue.orEmpty().take(160)
                )
            }
        }
    }

    private inner class PlaybackBridge {
        @JavascriptInterface
        fun selectEpisode(action: String?) {
            if (serviceId != "parsiflix") return
            val safe = com.amin.tvos.data.EpisodeResumePolicy.safeAction(action.orEmpty())
            if (!safe.startsWith("#parsiflix-")) return
            runOnUiThread { pendingEpisodeAction = safe }
        }

        @JavascriptInterface
        fun update(payload: String?) {
            val data = runCatching { JSONObject(payload.orEmpty()) }.getOrNull()
                ?: return
            runOnUiThread {
                val playbackUrl = data.optString("pageUrl").take(2_000)
                val referrer = data.optString("referrer").take(2_000)
                val adapter = serviceAdapter ?: return@runOnUiThread
                if (pendingEpisodeAction.isNotBlank()) {
                    // A click is not playback. Ignore the old video's pause/checkpoint
                    // until the newly selected episode actually emits play.
                    if (data.optString("reason") != "play") return@runOnUiThread
                    smEpisode = pendingEpisodeAction
                    smSeason = com.amin.tvos.data.EpisodeResumePolicy.season(smEpisode.orEmpty())
                    pendingEpisodeAction = ""
                }
                if (playbackLoadingView.isShowing && data.optString("reason") == "play" &&
                    ContentMetadataPolicy.isSameTopLevelPage(playbackUrl, webView.url.orEmpty())) {
                    observePlaybackStart()
                } else if (!playbackLoadingView.isShowing && data.optLong("position") >= 1_000L) {
                    confirmPlaybackReady()
                }
                val contentUrl = lastContentUrl.ifBlank {
                    referrer.takeIf { adapter.isContentUrl(it) }.orEmpty()
                }.ifBlank {
                    playbackUrl.takeIf { adapter.isContentUrl(it) }.orEmpty()
                }
                if (contentUrl.isBlank()) return@runOnUiThread

                val position = data.optLong("position").coerceAtLeast(0L)
                val duration = data.optLong("duration").coerceAtLeast(0L)
                val title = lastContentTitle.ifBlank {
                    data.optString("title").trim()
                }
                val poster = lastContentPoster.ifBlank {
                    data.optString("poster").trim()
                }
                currentResumePosition = position
                currentDuration = duration
                currentIsPlayable = true

                lifecycleScope.launch {
                    app.libraryRepository.recordPlayback(
                        serviceId = serviceId,
                        serviceName = serviceName,
                        contentUrl = contentUrl,
                        playbackUrl = playbackUrl,
                        title = title,
                        posterUrl = poster,
                        resumePosition = position,
                        duration = duration,
                        resumeStrategy = adapter.resumeStrategy,
                        episodeAction = smEpisode.orEmpty(),
                        episodeQuality = smQuality.orEmpty()
                    )
                }
            }
        }
    }

    private inner class PosterBridge {
        @JavascriptInterface
        fun save(
            pageUrl: String?,
            imageUrl: String?,
            mimeType: String?,
            encoded: String?
        ) {
            val page = pageUrl.orEmpty().take(2_000)
            val image = imageUrl.orEmpty().take(2_000)
            val mime = mimeType.orEmpty().lowercase().substringBefore(';')
            val payload = encoded.orEmpty()
            if (payload.length > 2_100_000) return
            val sameHost = runCatching {
                android.net.Uri.parse(page).host.equals(
                    android.net.Uri.parse(image).host,
                    ignoreCase = true
                )
            }.getOrDefault(false)
            if (!sameHost || serviceAdapter?.isContentUrl(page) != true) return
            val bytes = runCatching {
                Base64.decode(payload, Base64.DEFAULT)
            }.getOrNull() ?: return
            lifecycleScope.launch {
                val localUrl = app.libraryRepository.saveLocalPoster(
                    contentUrl = page,
                    mimeType = mime,
                    bytes = bytes
                ) ?: return@launch
                if (lastContentUrl == page) {
                    lastContentPoster = localUrl
                    currentPoster = localUrl
                }
            }
        }
    }

    private inner class LiveOverlayBridge {
        @JavascriptInterface
        fun playing(generation: String) {
            runOnUiThread {
                if (publicLivePlayer == null && !liveGuideAwaitingPage) {
                    generation.toLongOrNull()?.let(::acknowledgeLivePlaying)
                }
            }
        }

        /** The embed gave up on every real source and switched to its offline clip. */
        @JavascriptInterface
        fun offline(generation: String) {
            runOnUiThread {
                if (publicLivePlayer == null && !liveGuideAwaitingPage) {
                    generation.toLongOrNull()?.let(::acknowledgeLiveOffline)
                }
            }
        }
    }

    private fun acknowledgeLiveOffline(generation: Long) {
        if (generation != liveTuneGeneration || liveOfflineGeneration == generation || isFinishing || isDestroyed) return
        if (livePreviewFrame == null || !liveTheaterModeRequested) return
        liveOfflineGeneration = generation
        activeLiveChannelKey?.let { app.liveChannelHealthCoordinator.recordPlaybackFailure(it, definitive = false) }
        // The page keeps showing its own "server offline" clip when there is no backup.
        openBackupLiveRoute()
    }

    private fun acknowledgeLivePlaying(generation: Long) {
        if (generation != liveTuneGeneration || livePlaybackConfirmed || isFinishing || isDestroyed) return
        livePlaybackConfirmed = true
        if (liveTheaterModeRequested) {
            val key = activeLiveChannelKey
            val knownChannel = serviceProfile?.liveTv?.channels.orEmpty().any {
                key == "$serviceId:${it.id}"
            }
            if (key != null && knownChannel) app.liveChannelHealthCoordinator.recordPlayback(key)
        }
        livePlayerAttemptToken += 1
        liveFallbackScheduledToken = Long.MIN_VALUE
        livePrePlayOverlay?.hideWhenPlaying()
        livePreviewFrame?.markPlaying()
        hideSystemUi()
    }

    private fun openKeyboardSession(
        targetToken: String,
        inputType: String,
        initialValue: String
    ) {
        val sessionId = ++keyboardSessionSequence
        keyboardSession = BrowserKeyboardSession(
            phase = KeyboardPhase.EDITING,
            sessionId = sessionId,
            targetToken = targetToken,
            inputKind = KeyboardInputKind.fromHtmlType(inputType)
        )
        keyboardOpenSuppressedUntil = 0L
        hideSystemKeyboard()
        mouseKeyboard.open(
            sessionId = sessionId,
            initialValue = initialValue,
            inputType = inputType
        )
        root.postDelayed({ hideSystemKeyboard() }, 120L)
        root.postDelayed({ hideSystemKeyboard() }, 400L)
    }

    private fun updateFocusedWebInput(
        sessionId: Long,
        value: String,
        action: KeyboardAction?,
        retryCount: Int = 0
    ) {
        val active = keyboardSession
        if (active.sessionId != sessionId || active.targetToken.isBlank()) return

        val finalizing = action != null
        val submit = action == KeyboardAction.SUBMIT
        if (!finalizing && active.phase != KeyboardPhase.EDITING) return
        if (
            finalizing &&
            active.phase != KeyboardPhase.EDITING &&
            !(active.phase == KeyboardPhase.MOVING_NEXT && retryCount > 0)
        ) return

        if (finalizing) {
            keyboardSession = active.copy(
                phase = if (submit) KeyboardPhase.SUBMITTING else KeyboardPhase.MOVING_NEXT
            )
            val expectedPhase = keyboardSession.phase
            root.postDelayed(
                {
                    val pending = keyboardSession
                    if (
                        pending.sessionId != sessionId ||
                        pending.phase != expectedPhase
                    ) return@postDelayed

                    if (!submit && retryCount == 0 && mouseKeyboard.isShowing) {
                        updateFocusedWebInput(
                            sessionId = sessionId,
                            value = value,
                            action = KeyboardAction.NEXT,
                            retryCount = 1
                        )
                    } else {
                        mouseKeyboard.dismiss()
                    }
                },
                if (submit) 1_200L else 900L
            )
        }

        val quoted = JSONObject.quote(value)
        val expectedToken = JSONObject.quote(active.targetToken)
        val script = """
            (function() {
              var el = window.__aminKeyboardTarget ||
                       window.__aminActiveInput ||
                       document.activeElement;
              if (!el) return JSON.stringify({action:'missing'});

              function tokenFor(field) {
                return window.__aminKeyboardTargetToken
                  ? String(window.__aminKeyboardTargetToken(field) || '') : '';
              }
              if (tokenFor(el) !== $expectedToken) {
                return JSON.stringify({action:'stale'});
              }

              function editableFields(scope) {
                return Array.from((scope || document).querySelectorAll(
                  "input:not([type='hidden']):not([disabled])," +
                  "textarea:not([disabled]),[contenteditable='true']"
                )).filter(function(field) {
                  var type = (field.type || 'text').toLowerCase();
                  var r = field.getBoundingClientRect();
                  var style = window.getComputedStyle(field);
                  return !/button|submit|checkbox|radio|file|range|color/.test(type) &&
                         r.width > 20 && r.height > 15 &&
                         style.display !== 'none' && style.visibility !== 'hidden';
                });
              }

              var fieldsBefore = editableFields(document);
              var currentIndex = fieldsBefore.indexOf(el);
              var currentName = el.name || '';
              var currentId = el.id || '';
              if (document.activeElement !== el) {
                try { el.focus({preventScroll:true}); }
                catch (_) { try { el.focus(); } catch (_) {} }
              }
              if ('value' in el) {
                var setter = Object.getOwnPropertyDescriptor(
                  HTMLInputElement.prototype, 'value'
                );
                if (setter && el instanceof HTMLInputElement) {
                  setter.set.call(el, $quoted);
                } else {
                  el.value = $quoted;
                }
              } else {
                el.textContent = $quoted;
              }
              el.dispatchEvent(new Event('input', {bubbles:true}));
              if (!$finalizing) {
                return JSON.stringify({action:'updated'});
              }
              el.dispatchEvent(new Event('change', {bubbles:true}));
              if ($submit) {
                try {
                  ['keydown','keypress','keyup'].forEach(function(name) {
                    el.dispatchEvent(new KeyboardEvent(name, {
                      key:'Enter', code:'Enter', keyCode:13, which:13, bubbles:true
                    }));
                  });
                } catch (_) {}
                if (el.form && (el.type === 'search' || el.type === 'password')) {
                  if (el.form.requestSubmit) {
                    el.form.requestSubmit();
                  } else {
                    var submitButton = el.form.querySelector(
                      "button[type='submit'],input[type='submit']"
                    );
                    if (submitButton) submitButton.click();
                  }
                }
                return JSON.stringify({action:'submitted'});
              }

              // Frameworks may replace Username after change. Re-find it before
              // resolving Password, then lock Password before focusin fires.
              var fields = editableFields(document);
              var live = document.contains(el) ? el : fields.find(function(field) {
                return (currentId && field.id === currentId) ||
                       (currentName && field.name === currentName);
              });
              var scope = live && live.form ? live.form : document;
              var scopedFields = editableFields(scope);
              var next = scopedFields.find(function(field) {
                return field !== live &&
                       (field.type || '').toLowerCase() === 'password';
              });
              if (!next) {
                var index = scopedFields.indexOf(live);
                next = index >= 0 ? scopedFields[index + 1] : null;
              }
              if (!next && currentIndex >= 0) {
                next = fields[currentIndex + 1] || null;
              }
              if (next) {
                var nextToken = tokenFor(next);
                window.__aminActiveInput = next;
                window.__aminKeyboardTarget = next;
                try { next.scrollIntoView(false); } catch (_) {}
                try { next.focus({preventScroll:true}); }
                catch (_) { try { next.focus(); } catch (_) {} }
                return JSON.stringify({
                  action:'next',
                  type:(next.type || 'text').toLowerCase(),
                  token:nextToken
                });
              }
              if (el.blur) el.blur();
              window.__aminActiveInput = null;
              window.__aminKeyboardTarget = null;
              return JSON.stringify({action:'done'});
            })();
        """.trimIndent()
        webView.evaluateJavascript(script) { raw ->
            val result = decodeJavascriptJson(raw)
            val current = keyboardSession
            if (current.sessionId != sessionId) return@evaluateJavascript

            if (!finalizing) {
                hideSystemKeyboard()
                return@evaluateJavascript
            }

            if (result?.optString("action") == "next") {
                val nextToken = result.optString("token").take(40)
                if (nextToken.isNotBlank()) {
                    openKeyboardSession(
                        targetToken = nextToken,
                        inputType = result.optString("type").ifBlank { "text" },
                        initialValue = ""
                    )
                } else {
                    mouseKeyboard.dismiss()
                }
            } else if (!submit && retryCount == 0) {
                webView.postDelayed(
                    {
                        updateFocusedWebInput(
                            sessionId = sessionId,
                            value = value,
                            action = KeyboardAction.NEXT,
                            retryCount = 1
                        )
                    },
                    120L
                )
            } else {
                mouseKeyboard.dismiss()
            }
            hideSystemKeyboard()
        }
    }

    private fun releaseFocusedWebInput(sessionId: Long) {
        if (!::webView.isInitialized) return
        if (
            keyboardSession.sessionId != sessionId &&
            keyboardSession.phase != KeyboardPhase.CLOSED
        ) return
        keyboardSession = BrowserKeyboardSession()
        keyboardOpenSuppressedUntil = SystemClock.uptimeMillis() + 1_200L
        webView.evaluateJavascript(
            """
                (function() {
                  window.__aminKeyboardSuppressUntil = Date.now() + 1200;
                  var el = window.__aminKeyboardTarget ||
                           window.__aminActiveInput ||
                           document.activeElement;
                  if (el && el.blur) el.blur();
                  var active = document.activeElement;
                  if (active && active !== el && active.blur) active.blur();
                  window.__aminActiveInput = null;
                  window.__aminKeyboardTarget = null;
                  window.__aminExplicitKeyboardTarget = null;
                  window.__aminExplicitKeyboardTargetAt = 0;
                })();
            """.trimIndent(),
            null
        )
        hideSystemKeyboard()
        webView.clearFocus()
        root.requestFocus()
    }

    /**
     * Reassert the target belonging to this exact keyboard session. Mode controls
     * can never revive a target from a previous Username/Password transition.
     */
    private fun reinforceKeyboardTarget(sessionId: Long) {
        val active = keyboardSession
        if (
            !mouseKeyboard.isShowing ||
            active.phase != KeyboardPhase.EDITING ||
            active.sessionId != sessionId
        ) return
        val expectedToken = JSONObject.quote(active.targetToken)
        val script = """
            (function() {
              var target = window.__aminKeyboardTarget;
              if (!target || !document.contains(target)) return false;
              var token = window.__aminKeyboardTargetToken
                ? String(window.__aminKeyboardTargetToken(target) || '') : '';
              if (token !== $expectedToken) return false;
              window.__aminActiveInput = target;
              try { target.focus({preventScroll:true}); }
              catch (_) { try { target.focus(); } catch (_) {} }
              return document.activeElement === target;
            })();
        """.trimIndent()
        webView.evaluateJavascript(script, null)
        root.postDelayed(
            {
                val current = keyboardSession
                if (
                    mouseKeyboard.isShowing &&
                    current.phase == KeyboardPhase.EDITING &&
                    current.sessionId == sessionId
                ) {
                    webView.evaluateJavascript(script, null)
                }
            },
            180L
        )
    }

    private fun hideSystemKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(webView.windowToken, 0)
    }

    /**
     * Remote shortcut for sites whose fullscreen control is hard to reach:
     * MENU/red/F11 or long-press OK asks the actual player to enter native
     * fullscreen. Normal mouse clicks on the website's own control remain the
     * preferred path.
     */
    private fun requestPlayerFullscreen() {
        if (livePreviewFrame?.expand() == true) return
        val selectors = serviceProfile?.fullscreenSelectors.orEmpty().joinToString(",")
            .ifBlank {
                "button[aria-label*='fullscreen' i],button[title*='fullscreen' i]," +
                    ".vjs-fullscreen-control,.plyr__control[data-plyr='fullscreen']," +
                    "[class*='fullscreen' i]"
            }
        val safeSelectors = selectors.replace("\\", "\\\\").replace("'", "\\'")
        val script = """
            (function() {
              var buttons = Array.from(document.querySelectorAll('$safeSelectors'));
              var button = buttons.find(function(el) {
                var r = el.getBoundingClientRect();
                return r.width > 0 && r.height > 0;
              });
              if (button) {
                button.click();
                return 'button';
              }

              var video = document.querySelector('video');
              var target = video || document.querySelector('iframe[allowfullscreen]');
              if (!target) return 'none';

              try {
                if (video && video.webkitEnterFullscreen) {
                  video.webkitEnterFullscreen();
                  return 'webkit-video';
                }
                var fn = target.requestFullscreen || target.webkitRequestFullscreen;
                if (fn) {
                  fn.call(target);
                  return 'request';
                }
              } catch (e) {}
              return 'blocked';
            })();
        """.trimIndent()
        webView.evaluateJavascript(script, null)
    }

    private fun openQuickMenu() {
        if (customView != null) return
        if (quickMenu.isShowing) {
            quickMenu.dismiss()
            webView.requestFocus()
            return
        }
        mouseKeyboard.dismiss()
        val url = webView.url.orEmpty()
        val favoriteUrl = if (serviceAdapter?.isPlaybackUrl(url) == true) {
            lastContentUrl.ifBlank { url }
        } else {
            url
        }
        quickMenu.open(
            title = displayPageTitle(),
            serviceName = serviceName,
            isFavorite = app.libraryRepository.isFavorite(favoriteUrl),
            canGoBack = webView.canGoBack()
        )
    }

    private fun handleQuickAction(action: QuickAction) {
        when (action) {
            QuickAction.FULLSCREEN -> requestPlayerFullscreen()
            QuickAction.FAVORITE -> toggleCurrentFavorite()
            QuickAction.SEARCH -> requestSiteSearch()
            QuickAction.RELOAD -> webView.reload()
            QuickAction.BACK -> {
                if (liveTheaterModeRequested) {
                    finish()
                } else if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
            QuickAction.HOME -> finish()
        }
    }

    private fun toggleCurrentFavorite() {
        val pageUrl = webView.url.orEmpty()
        val onPlaybackPage = serviceAdapter?.isPlaybackUrl(pageUrl) == true
        val url = if (onPlaybackPage) lastContentUrl.ifBlank { pageUrl } else pageUrl
        if (url.isBlank()) return
        lifecycleScope.launch {
            val favorite = app.libraryRepository.toggleFavoriteForPage(
                serviceId = serviceId,
                serviceName = serviceName,
                url = url,
                title = if (onPlaybackPage) {
                    lastContentTitle.ifBlank { displayPageTitle() }
                } else {
                    displayPageTitle()
                },
                posterUrl = if (onPlaybackPage) {
                    lastContentPoster.ifBlank { currentPoster }
                } else {
                    currentPoster
                },
                resumePosition = currentResumePosition,
                duration = currentDuration,
                isPlayable = currentIsPlayable
            )
            Toast.makeText(
                this@BrowserActivity,
                if (favorite) "Added to Favorites" else "Removed from Favorites",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun requestSiteSearch() {
        val selector = JSONObject.quote(
            serviceAdapter?.searchSelectors.orEmpty().joinToString(",").ifBlank {
                "input[type='search'],input[placeholder*='search' i]," +
                    "input[placeholder*='جست' i],a[href*='search' i]," +
                    "[class*='search' i] input"
            }
        )
        val script = """
            (function() {
              try {
                function findInput() {
                  return document.querySelector(
                    "input[type='search'],input[placeholder*='search' i]," +
                    "input[placeholder*='جست' i],[class*='search' i] input"
                  );
                }
                function focusInput(input) {
                  if (!input) return false;
                  input.scrollIntoView({block:'center', behavior:'smooth'});
                  input.click();
                  input.focus();
                  return true;
                }
                var candidates = Array.from(document.querySelectorAll($selector));
                var target = candidates.find(function(el) {
                  var r = el.getBoundingClientRect();
                  return r.width > 0 && r.height > 0;
                }) || candidates[0];
                if (!target) {
                  target = Array.from(document.querySelectorAll(
                    "a,button,[role='button']"
                  )).find(function(el) {
                    return /search|جستجو|جست‌وجو/i.test(
                      (el.innerText || el.textContent || '').trim()
                    );
                  });
                }
                if (!target) return 'none';
                if (target.matches("input,textarea,[contenteditable='true']")) {
                  focusInput(target);
                  return 'focused';
                }
                target.click();
                setTimeout(function() { focusInput(findInput()); }, 300);
                setTimeout(function() { focusInput(findInput()); }, 900);
                return 'opened';
              } catch (e) {
                return 'none';
              }
            })();
        """.trimIndent()
        webView.evaluateJavascript(script) { result ->
            if (result?.contains("none") == true) {
                Toast.makeText(
                    this,
                    "Search control was not found on this page",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun displayPageTitle(): String {
        if (
            serviceAdapter?.isPlaybackUrl(webView.url.orEmpty()) == true &&
            lastContentTitle.isNotBlank()
        ) return lastContentTitle.take(100)
        val raw = currentTitle.ifBlank { webView.title.orEmpty() }.trim()
        val looksLikeAsset = Regex(
            """(?:^[a-f0-9]{20,}\.(?:jpe?g|png|webp)$)|(?:\.(?:jpe?g|png|webp)$)""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(raw)
        return if (raw.isBlank() || looksLikeAsset) serviceName else raw.take(100)
    }

    private fun scheduleLiveTheaterMode(view: WebView = webView) {
        if (!liveTheaterModeRequested) return
        // Players and same-origin iframe wrappers can mount after onPageFinished. The
        // coordinator is idempotent, so these retries also cover a provider-side swap.
        val generation = liveTuneGeneration
        listOf(0L, 250L, 700L, 1_400L, 2_600L, 4_200L).forEach { delay ->
            view.postDelayed({ if (generation == liveTuneGeneration) applyLiveTheaterMode(view) }, delay)
        }
    }

    private fun isBlockedBabakAdUrl(url: String): Boolean {
        val normalized = url.lowercase()
        val host = runCatching { Uri.parse(normalized).host.orEmpty() }.getOrDefault("")
        val adDomains = listOf(
            "yektanet.com", "mediaad.org", "sabavision.com", "clickyab.com",
            "tapsell.ir", "tavoos.net", "poshtiban.com", "doubleclick.net",
            "googlesyndication.com", "google-analytics.com", "ad.ir", "adro.ir",
            "kaprila.com", "magnetadservices.com", "mgid.com", "popads.net",
            "exoclick.com", "propellerads.com", "adnxs.com", "criteo.com",
            "outbrain.com", "taboola.com", "adsterra.com", "monetag.com",
            "juicyads.com", "trafficjunky.com", "onclickads.com", "clickadu.com",
            "push.house", "hilltopads.net"
        )
        val babakAdPath = serviceId == "babaktv" &&
            Regex("/(?:ads?|advert|banner|popunder|popup|clickunder)(?:[/?#]|$)")
                .containsMatchIn(normalized)
        return (
            host == "babaktv.com" || host.endsWith(".babaktv.com")
        ) && (Uri.parse(normalized).path.orEmpty().startsWith("/redirect/ads/") || babakAdPath) ||
            adDomains.any { normalized.contains(it) }
    }

    /**
     * ParsaTV can mount an MGID overlay after the initial page load. Keep this
     * provider-scoped and target only identifiable ad containers; generic
     * banners or player controls must never be hidden globally.
     */
    private fun installParsaTvAdGuard(view: WebView = webView) {
        if (serviceId != "parsatv" && serviceId != "babaktv") return
        val script = """
            (function() {
              if (window.__aminemaLiveAdGuardInstalled) return;
              window.__aminemaLiveAdGuardInstalled = true;
              var babakMode = ${if (serviceId == "babaktv") "true" else "false"};
              var selectors = [
                '[id*="mgid" i]', '[class*="mgid" i]', '[data-mgid]',
                '[id*="mgbox" i]', '[class*="mgbox" i]',
                'iframe[src*="mgid" i]', '[data-ad-provider*="mgid" i]',
                'iframe[src*="/ad/" i]', 'iframe[src*="/ads/" i]',
                'iframe[src*="advert" i]', 'iframe[src*="banner" i]',
                'iframe[src*="popup" i]', 'iframe[src*="popunder" i]'
              ];
              if (babakMode) {
                selectors = selectors.concat([
                  '#pop-overlay',
                  '#overlay001.vidoverlay',
                  '[id^="overlay"][class*="vidoverlay" i]',
                  'iframe[id^="container-"][class^="container-"]',
                  'iframe[src*="/redirect/ads/" i]',
                  'a[href*="/redirect/ads/" i]',
                  'iframe[width="300"][height="250"]'
                ]);
              }
              var css = selectors.join(',') +
                '{display:none !important;visibility:hidden !important;opacity:0 !important;pointer-events:none !important;}';
              var interstitialText = /click\s+to\s+continue|video\s+resumes?\s+after\s+(?:a\s+)?short\s+ad|continue\s+after\s+(?:a\s+)?(?:short\s+)?ad/i;
              var adMarker = /(^|[-_\s])(?:ad|ads|advert|advertising|banner|popup|popunder|clickunder)([-_\s]|$)|mgid|mgbox|doubleclick|googlesyndication|adnxs|criteo|outbrain|taboola|adsterra|monetag|juicyads|trafficjunky/i;
              function visible(el) {
                if (!el) return false;
                var r = el.getBoundingClientRect();
                var s = getComputedStyle(el);
                return r.width > 120 && r.height > 80 && s.display !== 'none' &&
                  s.visibility !== 'hidden' && Number(s.opacity || 1) > 0.02;
              }
              function hide(el) {
                try {
                  el.style.setProperty('display', 'none', 'important');
                  el.style.setProperty('visibility', 'hidden', 'important');
                  el.style.setProperty('opacity', '0', 'important');
                  el.style.setProperty('pointer-events', 'none', 'important');
                } catch (_) {}
              }
              function hideVisualAdOverlays() {
                var vw = Math.max(document.documentElement.clientWidth || 0, window.innerWidth || 0);
                var vh = Math.max(document.documentElement.clientHeight || 0, window.innerHeight || 0);
                if (vw < 200 || vh < 120) return;
                var nodes = document.querySelectorAll(
                  'iframe,object,embed,[role="dialog"],body > div,' +
                  '[class*="modal" i],[class*="popup" i],[class*="overlay" i]'
                );
                Array.from(nodes).forEach(function(el) {
                  if (!visible(el)) return;
                  var r = el.getBoundingClientRect();
                  var s = getComputedStyle(el);
                  var marker = ((el.id || '') + ' ' + (typeof el.className === 'string' ? el.className : '') + ' ' +
                    (el.getAttribute('src') || '') + ' ' + (el.getAttribute('href') || '')).toLowerCase();
                  var positioned = s.position === 'fixed' || s.position === 'absolute' ||
                    el.getAttribute('role') === 'dialog' || /modal|popup|overlay/.test(marker);
                  if (!positioned) return;
                  var centered = Math.abs((r.left + r.width / 2) - vw / 2) < vw * 0.28 &&
                    Math.abs((r.top + r.height / 2) - vh / 2) < vh * 0.28;
                  var medium = r.width < vw * 0.94 && r.height < vh * 0.94;
                  var highLayer = Number(s.zIndex || 0) >= 100000;
                  var insetOnEitherAxis = r.width < vw * 0.94 || r.height < vh * 0.94;
                  var mediaChild = el.tagName === 'IFRAME' || el.tagName === 'OBJECT' ||
                    el.tagName === 'EMBED' || !!el.querySelector('iframe,img,video,object,embed');
                  var playerMarker = /jwplayer|video-js|plyr|player-container|player-wrapper|stream-player/.test(marker);
                  if (adMarker.test(marker) ||
                      (!playerMarker && mediaChild && centered && (medium || (highLayer && insetOnEitherAxis)))) {
                    hide(el);
                  }
                });
              }
              function hideInterstitials() {
                try {
                  var roots = document.querySelectorAll(
                    '[role="dialog"], [class*="modal" i], [class*="popup" i], ' +
                    '[class*="overlay" i], [id*="modal" i], [id*="popup" i], ' +
                    '[id*="overlay" i], body > div'
                  );
                  Array.from(roots).forEach(function(el) {
                    if (!visible(el)) return;
                    var style = getComputedStyle(el);
                    var marker = ((el.id || '') + ' ' + (typeof el.className === 'string' ? el.className : '')).toLowerCase();
                    var positionedOverlay = style.position === 'fixed' || style.position === 'absolute' ||
                      el.getAttribute('role') === 'dialog' || /modal|popup|overlay/.test(marker);
                    if (!positionedOverlay) return;
                    var label = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
                    if (!label || label.length > 240 || !interstitialText.test(label)) return;
                    hide(el);
                  });
                } catch (_) {}
              }
              function hideKnownAds() {
                try {
                  document.querySelectorAll(selectors.join(',')).forEach(function(el) {
                    hide(el);
                  });
                  hideInterstitials();
                  hideVisualAdOverlays();
                } catch (_) {}
              }
              function sameOriginDocuments() {
                var result = [], seen = [];
                function visit(win, depth) {
                  if (!win || depth > 3) return;
                  var doc;
                  try { doc = win.document; void doc.body; } catch (_) { return; }
                  if (!doc || seen.indexOf(doc) >= 0) return;
                  seen.push(doc); result.push(doc);
                  Array.from(doc.querySelectorAll('iframe')).forEach(function(frame) {
                    try { visit(frame.contentWindow, depth + 1); } catch (_) {}
                  });
                }
                visit(window, 0);
                return result;
              }
              try {
                var style = document.createElement('style');
                style.setAttribute('data-aminema-parsa-ad-guard', 'true');
                style.textContent = css;
                (document.head || document.documentElement).appendChild(style);
              } catch (_) {}
              hideKnownAds();
              sameOriginDocuments().forEach(function(doc) {
                try {
                  var frameStyle = doc.createElement('style');
                  frameStyle.setAttribute('data-aminema-live-ad-guard', 'true');
                  frameStyle.textContent = css;
                  (doc.head || doc.documentElement).appendChild(frameStyle);
                  doc.querySelectorAll(selectors.join(',')).forEach(function(el) { hide(el); });
                } catch (_) {}
              });
              var timer = 0;
              new MutationObserver(function() {
                clearTimeout(timer);
                timer = setTimeout(function() {
                  hideKnownAds();
                  sameOriginDocuments().forEach(function(doc) {
                    try { doc.querySelectorAll(selectors.join(',')).forEach(function(el) { hide(el); }); }
                    catch (_) {}
                  });
                }, 80);
              }).observe(document.documentElement, {childList:true, subtree:true, attributes:true});
            })();
        """.trimIndent()
        view.evaluateJavascript(script, null)
    }

    /** Clicks only the provider's visible player choice, never a media URL. */
    private fun scheduleLivePlayerSelection(view: WebView = webView) {
        if (
            !liveTheaterModeRequested ||
            livePlaybackConfirmed ||
            livePlayerSelectionApplied
        ) return
        val playerId = requestedLivePlayerId?.trim().orEmpty()
        if (playerId.isNotBlank()) {
            tryApplyLivePlayer(view, livePlayerAttemptToken, retry = 0)
            return
        }
        if (serviceId != "babaktv" || livePlayerCandidates.isNotEmpty()) return

        // BabakTV labels its visible choices simply 1 / 2 / 3. Pick the first
        // human-facing server before the page's advertising iframe can win the
        // playback probe; the existing fallback still advances if it fails.
        discoverLivePlayerControls(view) {
            if (
                livePlayerCandidates.isEmpty() ||
                livePlaybackConfirmed ||
                livePlayerSelectionApplied
            ) return@discoverLivePlayerControls
            livePlayerAttemptIndex = 0
            livePlayerAttemptToken += 1
            liveFallbackScheduledToken = Long.MIN_VALUE
            tryApplyLivePlayer(view, livePlayerAttemptToken, retry = 0)
        }
    }

    /**
     * Some channel pages call their controls Server 1/Server 2 rather than using the
     * provider names in services.json. Discover only visible, human-facing player controls
     * and add their normalized labels to the fallback queue. No href, src or media value is
     * read or retained.
     */
    private fun discoverLivePlayerControls(view: WebView, afterDiscovery: () -> Unit) {
        if (!liveTheaterModeRequested) return
        val script = """
            (function() {
              function visible(el) {
                if (!el) return false;
                var r = el.getBoundingClientRect();
                var s = getComputedStyle(el);
                return r.width > 0 && r.height > 0 && s.display !== 'none' && s.visibility !== 'hidden';
              }
              function digits(value) {
                return String(value || '').replace(/[۰-۹]/g, function(ch) {
                  return '۰۱۲۳۴۵۶۷۸۹'.indexOf(ch);
                });
              }
              function normalize(value) {
                return digits(value).toLowerCase().replace(/[^a-z0-9]+/g, '');
              }
              function documents() {
                var result = [];
                var seen = [];
                function visit(win, depth) {
                  if (!win || depth > 3) return;
                  var doc;
                  try { doc = win.document; void doc.body; } catch (_) { return; }
                  if (!doc || seen.indexOf(doc) >= 0) return;
                  seen.push(doc);
                  result.push(doc);
                  Array.from(doc.querySelectorAll('iframe')).forEach(function(frame) {
                    try { visit(frame.contentWindow, depth + 1); } catch (_) {}
                  });
                }
                visit(window, 0);
                return result;
              }
              var result = [];
              var seen = {};
              // JW/HLS/HTML5 options in ParsaTV's custom-URL form are engines, not
              // mirrors for this channel. Only accept controls explicitly labelled
              // as a server/source/backup.
              var re = /(server|سرور|source|منبع|mirror|backup|جایگزین)/i;
              var babakMode = ${if (serviceId == "babaktv") "true" else "false"};
              documents().forEach(function(doc) {
                Array.from(doc.querySelectorAll(
                  'a,button,[role="button"],input[type="button"],input[type="submit"],' +
                  '[class*="server" i],[class*="source" i],[class*="mirror" i]'
                )).forEach(function(el) {
                  if (!visible(el)) return;
                  var label = (el.innerText || el.textContent || el.value || '').trim();
                  var context = '';
                  try {
                    var parent = el.parentElement;
                    for (var depth = 0; parent && depth < 3; depth++, parent = parent.parentElement) {
                      context += ' ' + (parent.innerText || parent.textContent || '');
                    }
                  } catch (_) {}
                  var numericBabakServer = babakMode && /^[1-3]$/.test(label) &&
                    /(gem|series|stream|online|server|پخش|جم)/i.test(context);
                  if (!label || label.length > 28 || (!re.test(label) && !numericBabakServer)) return;
                  var id = normalize(label);
                  if (!id || seen[id]) return;
                  seen[id] = true;
                  result.push({id:id,label:label});
                });
              });
              return JSON.stringify(result);
            })();
        """.trimIndent()
        view.evaluateJavascript(script) { raw ->
            runCatching {
                val decoded = JSONTokener(raw.orEmpty()).nextValue() as? String
                val parsed = decoded?.let(::JSONArray)
                val discovered = buildList {
                    for (index in 0 until (parsed?.length() ?: 0)) {
                        val item = parsed?.optJSONObject(index) ?: continue
                        item.optString("id").trim().takeIf { it.isNotBlank() }?.let(::add)
                    }
                }
                if (discovered.isNotEmpty()) {
                    livePlayerCandidates = (livePlayerCandidates + discovered).distinct()
                }
            }
            afterDiscovery()
        }
    }

    private fun applyLivePlayerSelection(
        view: WebView,
        playerId: String,
        onApplied: (Boolean) -> Unit
    ) {
        if (livePlaybackConfirmed || playerId.isBlank()) {
            onApplied(false)
            return
        }
        val wanted = JSONObject.quote(playerId.lowercase())
        val script = """
            (function() {
              var wanted = $wanted;
              function digits(value) {
                return String(value || '').replace(/[۰-۹]/g, function(ch) {
                  return '۰۱۲۳۴۵۶۷۸۹'.indexOf(ch);
                });
              }
              function normalize(value) {
                return digits(value).toLowerCase().replace(/[^a-z0-9]+/g, '');
              }
              function visible(el) {
                if (!el) return false;
                var r = el.getBoundingClientRect();
                var s = getComputedStyle(el);
                return r.width > 0 && r.height > 0 && s.display !== 'none' && s.visibility !== 'hidden';
              }
              function text(el) {
                return (el.innerText || el.textContent || '').trim().toLowerCase();
              }
              function findIn(win, depth) {
                if (!win || depth > 3) return null;
                var doc;
                try { doc = win.document; void doc.body; } catch (_) { return null; }
                var candidates = Array.from(doc.querySelectorAll(
                  'a,button,[role="button"],input[type="button"],input[type="submit"],' +
                  '[class*="server" i],[class*="source" i],[class*="mirror" i],span,div'
                ));
                var target = candidates.find(function(el) {
                  if (!visible(el)) return false;
                  var value = text(el);
                  var data = String(
                    el.getAttribute('data-player') ||
                    el.getAttribute('data-server') ||
                    el.getAttribute('data-source') || ''
                  ).toLowerCase();
                  return normalize(value) === normalize(wanted) ||
                         normalize(data) === normalize(wanted);
                });
                if (target) return target.closest(
                  'a,button,[role="button"],input[type="button"],input[type="submit"]'
                ) || target;
                var frames = Array.from(doc.querySelectorAll('iframe'));
                for (var i = 0; i < frames.length; i++) {
                  var nested = null;
                  try { nested = findIn(frames[i].contentWindow, depth + 1); } catch (_) {}
                  if (nested) return nested;
                }
                return null;
              }
              var clickable = findIn(window, 0);
              if (!clickable) return 'not-found';
              clickable.click();
              return 'clicked';
            })();
        """.trimIndent()
        view.evaluateJavascript(script) { result ->
            onApplied(result?.contains("clicked") == true)
        }
    }

    private fun scheduleLivePlayerFallback(view: WebView, token: Long) {
        if (
            !liveTheaterModeRequested ||
            livePlaybackConfirmed ||
            liveFallbackScheduledToken == token
        ) return
        liveFallbackScheduledToken = token
        view.postDelayed({
            if (token != livePlayerAttemptToken || isFinishing || isDestroyed) return@postDelayed
            probeLivePlayer(view) { ready ->
                if (!ready) {
                    discoverLivePlayerControls(view) {
                        advanceToNextLivePlayer(view, token)
                    }
                }
            }
        }, 4_200L)
    }

    /** Success means a real playing state, never merely a mounted video or iframe. */
    private fun probeLivePlayer(view: WebView, onResult: (Boolean) -> Unit) {
        val script = """
            (function() {
              return !!(
                window.__aminLiveCoordinator &&
                window.__aminLiveCoordinator.probe &&
                window.__aminLiveCoordinator.probe()
              );
            })();
        """.trimIndent()
        view.evaluateJavascript(script) { result ->
            onResult(result?.trim() == "true")
        }
    }

    private fun advanceToNextLivePlayer(view: WebView, token: Long) {
        if (
            token != livePlayerAttemptToken ||
            livePlaybackConfirmed ||
            isFinishing ||
            isDestroyed
        ) return
        val nextIndex = livePlayerAttemptIndex + 1
        if (nextIndex >= livePlayerCandidates.size) {
            // Older TV boxes often need 6-12 s before an HLS stream renders its first
            // frame. Keep watching the same player for a while before declaring it stuck.
            if (liveSlowStartPasses < LIVE_SLOW_START_PASSES) {
                liveSlowStartPasses += 1
                view.postDelayed({
                    if (token != livePlayerAttemptToken || livePlaybackConfirmed || isFinishing || isDestroyed) {
                        return@postDelayed
                    }
                    probeLivePlayer(view) { ready -> if (!ready) advanceToNextLivePlayer(view, token) }
                }, LIVE_SLOW_START_STEP_MS)
                return
            }
            // Keep the optimized player in place and offer one explicit retry. This is
            // preferable to looping over unrelated JW/HLS engine names. A station that
            // has a second, independent route tries that route once first.
            if (livePreviewFrame == null || !errorView.isShown) {
                recordLiveFailure(definitive = false)
                if (livePreviewFrame != null && openBackupLiveRoute()) return
                livePrePlayOverlay?.showManualStart()
            }
            return
        }
        livePlayerAttemptIndex = nextIndex
        requestedLivePlayerId = livePlayerCandidates[nextIndex]
        livePlayerSelectionApplied = false
        livePlayerAttemptToken += 1
        liveFallbackScheduledToken = Long.MIN_VALUE
        val nextToken = livePlayerAttemptToken
        Toast.makeText(
            this,
            "سرور بعدی در حال امتحان است: ${requestedLivePlayerId}",
            Toast.LENGTH_SHORT
        ).show()
        tryApplyLivePlayer(view, nextToken, retry = 0)
    }

    private fun tryApplyLivePlayer(view: WebView, token: Long, retry: Int) {
        if (
            token != livePlayerAttemptToken ||
            livePlaybackConfirmed ||
            isFinishing ||
            isDestroyed
        ) return
        applyLivePlayerSelection(view, requestedLivePlayerId.orEmpty()) { applied ->
            if (token != livePlayerAttemptToken || livePlaybackConfirmed) return@applyLivePlayerSelection
            if (applied) {
                livePlayerSelectionApplied = true
                liveTheaterModeApplied = false
                scheduleLiveTheaterMode(view)
                startLiveAutomatically(view)
                scheduleLivePlayerFallback(view, token)
            } else if (retry < 2) {
                view.postDelayed(
                    { tryApplyLivePlayer(view, token, retry + 1) },
                    if (retry == 0) 350L else 800L
                )
            } else {
                advanceToNextLivePlayer(view, token)
            }
        }
    }

    /**
     * Installs one provider-scoped coordinator for native-feeling live playback.
     *
     * It handles HTML5, JWPlayer and same-origin iframe wrappers, expands the actual player
     * surface to the TV viewport and reports success only after a real playing state. It does
     * not read, extract, store or log a media URL, token or DRM value.
     */
    private fun applyLiveTheaterMode(view: WebView = webView) {
        if (!liveTheaterModeRequested || liveGuideAwaitingPage) return
        val script = """
            (function() {
              if (!window.__aminLiveCoordinator) {
                var armedVideos = new WeakSet();
                var lastTimes = new WeakMap();
                var confirmed = false;
                var mutationPasses = 0;
                var babakMode = ${if (serviceId == "babaktv") "true" else "false"};

                function visible(el) {
                  if (!el) return false;
                  var r = el.getBoundingClientRect();
                  var s = getComputedStyle(el);
                  return r.width > 80 && r.height > 45 &&
                         s.display !== 'none' && s.visibility !== 'hidden' &&
                         Number(s.opacity || 1) > 0.02;
                }

                function looksLikeAd(el) {
                  var value = (
                    (el.id || '') + ' ' +
                    (typeof el.className === 'string' ? el.className : '') + ' ' +
                    (el.getAttribute('data-ad-provider') || '') + ' ' +
                    (el.getAttribute('src') || '') + ' ' +
                    (el.getAttribute('href') || '') + ' ' +
                    (el.getAttribute('title') || '') + ' ' +
                    (el.getAttribute('alt') || '')
                  ).toLowerCase();
                  var text = String(el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
                  var markerAd = /mgid|mgbox|advert|ad-container|ad_wrapper|redirect\/ads|doubleclick|googlesyndication|adnxs|criteo|outbrain|taboola|adsterra|monetag|juicyads|trafficjunky|popunder|clickunder|pop-overlay|vidoverlay|container-[a-f0-9]{8,}/.test(value);
                  var style = getComputedStyle(el);
                  var rect = el.getBoundingClientRect();
                  var ownerWindow = (el.ownerDocument && el.ownerDocument.defaultView) || window;
                  var vw = Math.max(el.ownerDocument.documentElement.clientWidth || 0, ownerWindow.innerWidth || 0);
                  var vh = Math.max(el.ownerDocument.documentElement.clientHeight || 0, ownerWindow.innerHeight || 0);
                  var positioned = style.position === 'fixed' || style.position === 'absolute';
                  var centered = vw > 0 && vh > 0 &&
                    Math.abs((rect.left + rect.width / 2) - vw / 2) < vw * 0.28 &&
                    Math.abs((rect.top + rect.height / 2) - vh / 2) < vh * 0.28;
                  var medium = vw > 0 && vh > 0 && rect.width < vw * 0.94 && rect.height < vh * 0.94;
                  var mediaChild = el.tagName === 'IFRAME' || el.tagName === 'OBJECT' ||
                    el.tagName === 'EMBED' || !!el.querySelector('iframe,img,video,object,embed');
                  var playerMarker = /jwplayer|video-js|plyr|player-container|player-wrapper|stream-player/.test(value);
                  var visualOverlayAd = !playerMarker && mediaChild && positioned && centered && medium;
                  return markerAd || visualOverlayAd ||
                    (text.length < 240 &&
                      /click\s+to\s+continue|video\s+resumes?\s+after\s+(?:a\s+)?short\s+ad|continue\s+after\s+(?:a\s+)?(?:short\s+)?ad/i.test(text));
                }

                function reachableWindows() {
                  var result = [];
                  var seen = [];
                  function visit(win, depth) {
                    if (!win || depth > 3) return;
                    var doc;
                    try { doc = win.document; void doc.body; } catch (_) { return; }
                    if (!doc || seen.indexOf(doc) >= 0) return;
                    seen.push(doc);
                    result.push(win);
                    Array.from(doc.querySelectorAll('iframe')).forEach(function(frame) {
                      if (looksLikeAd(frame)) return;
                      try { visit(frame.contentWindow, depth + 1); } catch (_) {}
                    });
                  }
                  visit(window, 0);
                  return result;
                }

                var offlineReported = false;
                function notifyOffline() {
                  if (offlineReported) return;
                  offlineReported = true;
                  try {
                    var host = window.top || window;
                    if (host.AminLiveOverlay && host.AminLiveOverlay.offline) {
                      host.AminLiveOverlay.offline('$liveTuneGeneration');
                    }
                  } catch (_) {}
                }

                function notifyPlaying() {
                  if (confirmed) return;
                  confirmed = true;
                  try {
                    var host = window.top || window;
                    if (host.AminLiveOverlay && host.AminLiveOverlay.playing) {
                      host.AminLiveOverlay.playing('$liveTuneGeneration');
                    }
                  } catch (_) {}
                }

                // Some embeds end their source list with a looping "server offline"
                // clip. Playing that clip is not a working channel. The source is only
                // read here to recognise the file name; it is never stored or sent.
                function isOfflineSlate(video) {
                  try {
                    var src = String(video.currentSrc || video.src || '');
                    var name = src.split(/[?#]/)[0].split('/').pop() || '';
                    return /offline/i.test(name);
                  } catch (_) { return false; }
                }

                function armVideo(video) {
                  if (!video || armedVideos.has(video)) return;
                  armedVideos.add(video);
                  // Android's native HLS player stops for good when one segment fails to
                  // load. Reload the same source a few times, also during playback.
                  var recoveries = 0;
                  var recoveryTimer = 0;
                  function recover() {
                    if (recoveries >= 4 || recoveryTimer) return;
                    recoveries += 1;
                    recoveryTimer = setTimeout(function() {
                      recoveryTimer = 0;
                      try {
                        video.load();
                        var again = video.play();
                        if (again && again.catch) again.catch(function() {});
                      } catch (_) {}
                    }, 1200 * recoveries);
                  }
                  video.addEventListener('error', recover, true);
                  video.addEventListener('ended', recover);
                  video.addEventListener('playing', function() {
                    setTimeout(function() {
                      if (!video.paused && !video.error) recoveries = 0;
                    }, 20000);
                  });
                  // A 'playing' event alone is not proof: broken streams often fire it,
                  // show one frame and freeze. Confirm only after a second of real progress.
                  var progressFrom = null;
                  video.addEventListener('emptied', function() { progressFrom = null; });
                  video.addEventListener('loadstart', function() {
                    if (isOfflineSlate(video)) notifyOffline();
                  });
                  video.addEventListener('timeupdate', function() {
                    if (video.paused || video.readyState < 2 || isOfflineSlate(video)) return;
                    var t = Number(video.currentTime || 0);
                    if (progressFrom == null || t < progressFrom) { progressFrom = t; return; }
                    if (t >= progressFrom + 1) notifyPlaying();
                  });
                }

                function jwPlayers(win) {
                  var result = [];
                  function add(player) {
                    if (player && result.indexOf(player) < 0) result.push(player);
                  }
                  try { add(win.player_instance); } catch (_) {}
                  try {
                    if (typeof win.jwplayer === 'function') add(win.jwplayer());
                  } catch (_) {}
                  return result;
                }

                function probe() {
                  if (confirmed) return true;
                  var playing = reachableWindows().some(function(win) {
                    var doc = win.document;
                    var videoPlaying = Array.from(doc.querySelectorAll('video')).some(function(video) {
                      if (!visible(video)) return false;
                      if (isOfflineSlate(video)) { notifyOffline(); return false; }
                      armVideo(video);
                      var now = Number(video.currentTime || 0);
                      var before = lastTimes.get(video);
                      lastTimes.set(video, now);
                      return !video.paused && video.readyState >= 2 &&
                        before != null && now > before + 0.04;
                    });
                    if (videoPlaying) return true;
                    return jwPlayers(win).some(function(player) {
                      try { return String(player.getState()).toLowerCase() === 'playing'; }
                      catch (_) { return false; }
                    });
                  });
                  if (playing) notifyPlaying();
                  return playing;
                }

                function surfaceFor(doc) {
                  var selectors = [
                    '#jwliveplayer', '.jwplayer', '.video-js', '.plyr',
                    'video', 'iframe[allowfullscreen]',
                    'iframe[src*="/streams/" i]', '[class*="player-container" i]',
                    '[class*="player-wrapper" i]'
                  ].join(',');
                  var candidates = Array.from(doc.querySelectorAll(selectors)).filter(function(el) {
                    return visible(el) && !looksLikeAd(el);
                  });
                  candidates.sort(function(a, b) {
                    var ar = a.getBoundingClientRect();
                    var br = b.getBoundingClientRect();
                    return (br.width * br.height) - (ar.width * ar.height);
                  });
                  return candidates[0] || null;
                }

                function fillViewport(doc, target) {
                  if (!target) return false;
                  try {
                    doc.documentElement.style.setProperty('overflow', 'hidden', 'important');
                    doc.documentElement.style.setProperty('background', '#000', 'important');
                    if (doc.body) {
                      doc.body.style.setProperty('overflow', 'hidden', 'important');
                      doc.body.style.setProperty('background', '#000', 'important');
                      doc.body.style.setProperty('margin', '0', 'important');
                    }
                    [
                      ['position', 'fixed'], ['top', '0'], ['right', '0'],
                      ['bottom', '0'], ['left', '0'], ['width', '100vw'],
                      ['height', '100vh'], ['max-width', 'none'], ['max-height', 'none'],
                      ['margin', '0'], ['padding', '0'], ['z-index', '2147483647'],
                      ['object-fit', 'contain'], ['background', '#000'],
                      ['border', '0'], ['border-radius', '0']
                    ].forEach(function(pair) {
                      target.style.setProperty(pair[0], pair[1], 'important');
                    });
                    if (target.tagName === 'VIDEO') target.controls = true;
                    if (target.tagName === 'IFRAME') {
                      target.setAttribute('allowfullscreen', 'true');
                      target.setAttribute('allow', 'autoplay; encrypted-media; fullscreen');
                    }
                    return true;
                  } catch (_) { return false; }
                }

                function activateBabakGenerator(doc) {
                  if (!babakMode || doc.__aminemaBabakGeneratorActivated) return;
                  var fake = doc.querySelector('#fake-player-overlay');
                  var link = doc.querySelector('#vidaccess');
                  if (!fake && !link) return;
                  try { if (fake && visible(fake)) fake.click(); } catch (_) {}
                  if (!link) return;
                  doc.__aminemaBabakGeneratorActivated = true;
                  try {
                    link.removeAttribute('target');
                    link.click();
                  } catch (_) {}
                }

                function theater() {
                  var applied = false;
                  reachableWindows().forEach(function(win) {
                    try {
                      activateBabakGenerator(win.document);
                      Array.from(win.document.querySelectorAll(
                        '[role="dialog"], [class*="modal" i], [class*="popup" i], ' +
                        '[class*="overlay" i], [id*="modal" i], [id*="popup" i], ' +
                        '[id*="overlay" i], iframe, object, embed, body > div'
                      )).forEach(function(el) {
                        if (!visible(el) || !looksLikeAd(el)) return;
                        var style = getComputedStyle(el);
                        var marker = ((el.id || '') + ' ' + (typeof el.className === 'string' ? el.className : '')).toLowerCase();
                        if (style.position !== 'fixed' && style.position !== 'absolute' &&
                            el.getAttribute('role') !== 'dialog' && !/modal|popup|overlay/.test(marker)) return;
                        el.style.setProperty('display', 'none', 'important');
                        el.style.setProperty('visibility', 'hidden', 'important');
                        el.style.setProperty('pointer-events', 'none', 'important');
                      });
                      applied = fillViewport(win.document, surfaceFor(win.document)) || applied;
                    }
                    catch (_) {}
                  });
                  return applied;
                }

                function start() {
                  theater();
                  reachableWindows().forEach(function(win) {
                    var doc = win.document;
                    Array.from(doc.querySelectorAll('video')).forEach(function(video) {
                      if (!visible(video)) return;
                      armVideo(video);
                      video.controls = true;
                      try {
                        var promise = video.play();
                        if (promise && promise.catch) promise.catch(function() {});
                      } catch (_) {}
                    });
                    jwPlayers(win).forEach(function(player) {
                      try { player.on('play', notifyPlaying); } catch (_) {}
                      try { player.play(true); } catch (_) {}
                    });
                    var surface = surfaceFor(doc);
                    if (surface) {
                      var play = surface.querySelector(
                        '.jw-icon-display,.jw-display-icon-container,.jw-icon-playback,' +
                        '.vjs-big-play-button,.plyr__control--overlaid,' +
                        'button[aria-label*="play" i],button[title*="play" i]'
                      );
                      if (play && visible(play)) {
                        try { play.click(); } catch (_) {}
                      }
                    }
                  });
                  setTimeout(probe, 180);
                  setTimeout(probe, 650);
                  return true;
                }

                window.__aminLiveCoordinator = {
                  theater: theater,
                  start: start,
                  probe: probe
                };

                var timer = 0;
                new MutationObserver(function() {
                  if (confirmed || mutationPasses >= 18) return;
                  clearTimeout(timer);
                  timer = setTimeout(function() {
                    mutationPasses += 1;
                    theater();
                    start();
                  }, 90);
                }).observe(document.documentElement, {
                  childList: true, subtree: true, attributes: true,
                  attributeFilter: ['class', 'style']
                });
              }
              var applied = window.__aminLiveCoordinator.theater();
              window.__aminLiveCoordinator.start();
              return applied ? 'applied' : 'waiting';
            })();
        """.trimIndent()
        view.evaluateJavascript(script) { result ->
            if (result?.contains("applied") == true) {
                liveTheaterModeApplied = true
                if (livePreviewFrame == null || livePreviewFrame?.expanded == true) view.requestFocus()
                hideSystemUi()
            }
        }
    }

    private fun startLiveAutomatically(view: WebView = webView) {
        if (!liveTheaterModeRequested || livePlaybackConfirmed || liveGuideAwaitingPage) return
        val generation = liveTuneGeneration
        livePrePlayOverlay?.showConnecting()
        listOf(0L, 220L, 650L, 1_250L, 2_100L, 3_300L).forEach { delay ->
            view.postDelayed({
                if (generation == liveTuneGeneration && !livePlaybackConfirmed && !isFinishing && !isDestroyed) {
                    applyLiveTheaterMode(view)
                    view.evaluateJavascript(
                        "window.__aminLiveCoordinator&&window.__aminLiveCoordinator.start();",
                        null
                    )
                }
            }, delay)
        }
    }

    private fun startLiveFromOverlay() {
        if (publicLivePlayer != null && retryTunedLiveRoute()) return
        recordLiveFailure(definitive = false)
        val generation = liveTuneGeneration
        livePrePlayOverlay?.showStarting()
        applyLiveTheaterMode(webView)
        startLiveAutomatically(webView)
        // If a cross-origin provider frame cannot expose its playing event, reveal its
        // already-expanded controls after the explicit retry instead of blocking the user.
        livePrePlayOverlay?.postDelayed({
            if (generation == liveTuneGeneration && !livePlaybackConfirmed && livePrePlayOverlay?.visibility == View.VISIBLE) {
                livePrePlayOverlay?.revealProviderPlayer()
            }
        }, 3_200L)
    }

    private fun scheduleDirectPlay(view: WebView = webView) {
        // Native episode selection owns the detail-page click. Running the generic
        // movie resolver at the same time can start the provider's Continue episode.
        if (smEpisode != null) return
        if (!directPlayRequested || directPlayTriggered || playbackAutomationTimedOut) return
        if (serviceAdapter?.directPlay == null) return
        listOf(
            250L, 750L, 1_400L, 2_300L, 3_500L, 5_000L, 7_000L, 9_500L, 12_000L
        ).forEach { delay ->
            view.postDelayed({ tryOpenBestStream(view) }, delay)
        }
    }

    /**
     * A click attempt is deliberately not considered success. Only a configured
     * top-level player route (or a real HTML5 playback event) completes automation.
     */
    private fun observePlaybackNavigation(url: String) {
        val adapter = serviceAdapter ?: return
        if (!adapter.isPlaybackUrl(url)) return
        observePlaybackStart()
        if (adapter.directPlay?.autoPlayOnPlaybackPage == true) {
            schedulePlaybackAutoStart(webView, url)
        }
    }

    /** Observe progress only: opening a route, showing a frame, or calling play is not success. */
    private fun observePlaybackStart() {
        if (observingPlaybackStart || !playbackLoadingView.isShowing) return
        observingPlaybackStart = true
        playbackStartupGate.reset()
        val poll = object : Runnable {
            override fun run() {
                if (isDestroyed || isFinishing || !playbackLoadingView.isShowing) {
                    observingPlaybackStart = false
                    return
                }
                webView.evaluateJavascript("""(function(){
                    ${PlaybackFrameSignal.script}
                    var v=document.querySelector('video');
                    return JSON.stringify({phase:v&&!v.paused&&v.readyState>=2?'playing':'waiting',
                        framePresented:aminemaFramePresented(v),
                        time:v&&isFinite(v.currentTime)?v.currentTime:0});})()""") { encoded ->
                    val data = runCatching {
                        JSONObject(org.json.JSONTokener(encoded).nextValue() as String)
                    }.getOrNull()
                    if (data != null && (data.optBoolean("framePresented") || playbackStartupGate.observe(
                            data.optString("phase"), data.optDouble("time", 0.0),
                            android.os.SystemClock.elapsedRealtime()
                        ))) confirmPlaybackReady()
                    if (playbackLoadingView.isShowing && !isFinishing && !isDestroyed)
                        playbackAutomationHandler.postDelayed(this, 300L)
                    else observingPlaybackStart = false
                }
            }
        }
        playbackAutomationHandler.post(poll)
    }

    private fun confirmPlaybackReady() {
        playbackAutoStartConfirmed = true
        if (directPlayRequested) directPlayTriggered = true
        if (autoResumeRequested) autoResumeActionTriggered = true
        playbackAutomationTimedOut = false
        playbackAutomationHandler.removeCallbacks(playbackAutomationTimeout)
        if (::playbackLoadingView.isInitialized) playbackLoadingView.hide()
    }

    /**
     * FilmRooz reaches a normal `/stream/...` page correctly, but its embedded player waits
     * on a second Play gesture. Since the original card click is already a user-requested
     * playback action and WebView allows media playback without another gesture, ask only
     * the provider's own HTML5/player controls to start.
     *
     * The script never reads `video.src`, requests, cookies, tokens or DRM data. ParsiFlix
     * opts out in services.json because its existing playback path already starts correctly.
     */
    // The classic watch URL identifies an episode, not its audio track.
    private fun preferMyMovizDub(view: WebView, url: String) {
        if (serviceId != "mymoviz" || !url.startsWith("https://mymoviz.co/watch/")) return
        view.evaluateJavascript("""
            (function(){
              var path = location.pathname;
              if(location.origin !== "https://mymoviz.co" || !path.startsWith("/watch/") ||
                 window.__aminDubPath === path) return;
              window.__aminDubPath = path;
              var tries = 0, timer;
              function stop(){
                clearTimeout(timer);
                document.removeEventListener("click", manual, true);
              }
              function manual(e){
                if(e.isTrusted && e.target.closest(".mv-watch__menu-btn")) stop();
              }
              function choose(){
                if(location.pathname !== path || ++tries > 32) return stop();
                var current = document.querySelector(".mv-watch__ver");
                var options = Array.from(document.querySelectorAll(
                  ".mv-watch__menu-sec--dubbed button.mv-watch__menu-btn--dubbed:enabled"));
                if(!current || !options.length) { timer=setTimeout(choose,250); return; }
                stop();
                for(var h of [1080,720,480]){
                  var re = new RegExp("(^|[^0-9])"+h+"p","i");
                  var button = options.find(function(b){return re.test(b.textContent)});
                  if(!button) continue;
                  if(!current.classList.contains("mv-watch__ver--dubbed") || !re.test(current.textContent))
                    button.click();
                  break;
                }
              }
              document.addEventListener("click", manual, true);
              choose();
            })();
        """.trimIndent(), null)
    }

    private fun schedulePlaybackAutoStart(
        view: WebView = webView,
        pageUrl: String = view.url.orEmpty()
    ) {
        val adapter = serviceAdapter ?: return
        if (
            (!directPlayRequested && !autoResumeRequested) ||
            adapter.directPlay?.autoPlayOnPlaybackPage != true ||
            !adapter.isPlaybackUrl(pageUrl) ||
            playbackAutoStartConfirmed
        ) return

        val canonical = pageUrl.substringBefore('#')
        if (playbackAutoStartScheduledUrl == canonical) return
        playbackAutoStartScheduledUrl = canonical
        listOf(300L, 750L, 1_300L, 2_100L, 3_200L, 4_700L, 6_500L, 9_000L, 12_000L)
            .forEach { delay ->
                view.postDelayed({ tryStartPlaybackPage(view, canonical) }, delay)
            }
    }

    private fun tryStartPlaybackPage(view: WebView, expectedUrl: String) {
        val adapter = serviceAdapter ?: return
        if (
            playbackAutoStartConfirmed ||
            playbackAutomationTimedOut ||
            adapter.directPlay?.autoPlayOnPlaybackPage != true ||
            !adapter.isPlaybackUrl(view.url.orEmpty()) ||
            !view.url.orEmpty().substringBefore('#').startsWith(expectedUrl)
        ) return

        val script = """
            (function() {
              try {
                var video = document.querySelector('video');
                if (video) {
                  video.autoplay = true;
                  video.controls = true;
                  if (!video.paused && !video.ended) return 'already-playing';
                  try {
                    var request = video.play();
                    if (request && request.catch) request.catch(function() {});
                    return 'video-play-requested';
                  } catch (_) {}
                }

                function visible(el) {
                  if (!el) return false;
                  var box = el.getBoundingClientRect();
                  var style = window.getComputedStyle(el);
                  return box.width > 18 && box.height > 18 &&
                    style.display !== 'none' && style.visibility !== 'hidden' &&
                    style.pointerEvents !== 'none' && !el.disabled;
                }
                var selectors = [
                  '.jw-display-icon-container .jw-icon-playback',
                  '.jw-icon-playback',
                  '.vjs-big-play-button',
                  '.plyr__control--overlaid',
                  '[data-plyr="play"]',
                  'button[aria-label*="play" i]',
                  'button[title*="play" i]'
                ];
                for (var i = 0; i < selectors.length; i++) {
                  var control = document.querySelector(selectors[i]);
                  if (visible(control)) {
                    control.click();
                    return 'player-control-clicked';
                  }
                }
                return 'waiting-for-player';
              } catch (_) {
                return 'waiting-for-player';
              }
            })();
        """.trimIndent()
        view.evaluateJavascript(script) { result ->
            if (result?.contains("already-playing") == true) observePlaybackStart()
        }
    }

    private fun cancelPlaybackAutomation() {
        playbackAutomationTimedOut = true
        playbackAutomationHandler.removeCallbacks(playbackAutomationTimeout)
        if (::playbackLoadingView.isInitialized) playbackLoadingView.hide()
    }

    private fun isLoginRoute(url: String): Boolean =
        Regex(
            """(?:^|/|#)(?:login|signin|sign-in|auth|device|pair|qr)(?:/|$|[?#])""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(url)

    /**
     * FilmRooz cards carry only a portrait poster. The title page lookup the preview and the
     * title screen already made (normally a cache hit) gives the site's own landscape picture.
     */
    private fun showFilmRoozLandscape() {
        val service = serviceProfile ?: return
        if (service.id != "filmrooz" || lastContentBackdrop.isNotBlank() || lastContentUrl.isBlank()) return
        if (!playbackLoadingView.isShowing) return
        val page = lastContentUrl
        lifecycleScope.launch {
            val still = com.amin.tvos.data.FilmRoozTrailerLookup.find(page, service.url).backdrop
            if (still.isNotBlank() && page == lastContentUrl) {
                playbackLoadingView.showLandscape(still, page)
            }
        }
    }

    private fun requestedEpisodeLabel(): String? {
        intent.getStringExtra(EXTRA_EPISODE_LABEL)?.takeIf { it.isNotBlank() }?.let { return it }
        val season = smSeason?.takeIf { it.isNotBlank() } ?: return null
        val episode = smEpisode?.let { action ->
            Regex("epnum-(\\d+)").find(action)?.groupValues?.getOrNull(1)
        } ?: return null
        return "فصل $season، قسمت $episode"
    }

    /**
     * Takes the detail page one step further, to the site's own player page.
     *
     * It reads only what the page already shows the user — the website's own Play-online
     * controls with their language and quality labels — and then goes to the same normal
     * `/stream/...` page a click would open. Heights outside the configured ladder (2160p)
     * are never chosen, and if nothing matches, the detail page simply stays open.
     *
     * No media file URL, DRM value or token is read, stored or logged.
     */
    private fun tryOpenBestStream(view: WebView = webView) {
        if (
            directPlayTriggered ||
            playbackAutomationTimedOut ||
            directPlayProbeInFlight ||
            SystemClock.uptimeMillis() - lastDirectPlayAttemptAt <
                ACTION_RETRY_COOLDOWN_MS
        ) return
        val adapter = serviceAdapter ?: return
        val config = adapter.directPlay ?: return
        val currentUrl = view.url.orEmpty()
        if (!adapter.isContentUrl(currentUrl)) return
        directPlayProbeInFlight = true

        val languages = JSONArray(config.preferredLanguages).toString()
        val heights = JSONArray(config.preferredHeights).toString()
        val script = """
            (function() {
              try {
                var languages = $languages;
                var heights = $heights;
                var options = [];
                Array.from(document.querySelectorAll('[onclick]')).forEach(function(el) {
                  var handler = el.getAttribute('onclick') || '';
                  var match = /\/stream\/\d+\/\d+\/\?[^'"]+/.exec(handler);
                  if (!match) return;
                  var path = match[0].replace(/&amp;/g, '&');
                  var lang = (/[?&]lang=([A-Za-z0-9_-]+)/.exec(path) || [])[1] || '';
                  var height = parseInt(
                    (/[?&]h=(\d+)/.exec(path) || [])[1] || '0', 10
                  );
                  // A missing h= is kept as a last-resort candidate: some titles are
                  // published as a single version with no quality label at all.
                  options.push({path: path, lang: lang, height: height || 0});
                });
                if (!options.length) return 'none';

                function pick(langKey) {
                  for (var h = 0; h < heights.length; h++) {
                    var hit = options.find(function(option) {
                      return (langKey === null || option.lang === langKey) &&
                        option.height === heights[h];
                    });
                    if (hit) return hit.path;
                  }
                  return null;
                }

                // 1) Preferred language (a dub outranks the original), height ladder.
                for (var l = 0; l < languages.length; l++) {
                  var best = pick(languages[l]);
                  if (best) return best;
                }
                // 2) Same ladder, any language key — tolerates labels we do not know yet.
                var anyLang = pick(null);
                if (anyLang) return anyLang;
                // 3) Single-version titles with no quality label, dub first.
                for (var u = 0; u < languages.length; u++) {
                  var plain = options.find(function(option) {
                    return option.lang === languages[u] && !option.height;
                  });
                  if (plain) return plain.path;
                }
                var anyPlain = options.find(function(option) { return !option.height; });
                if (anyPlain) return anyPlain.path;
                // Nothing acceptable — e.g. only an excluded height such as 2160p.
                return 'none';
              } catch (error) {
                return 'none';
              }
            })();
        """.trimIndent()

        view.evaluateJavascript(script) { result ->
            directPlayProbeInFlight = false
            if (directPlayTriggered || playbackAutomationTimedOut) {
                return@evaluateJavascript
            }
            val path = result?.trim('"')?.replace("\\/", "/").orEmpty()
            if (path.startsWith("/")) {
                lastDirectPlayAttemptAt = SystemClock.uptimeMillis()
                val target = runCatching {
                    val base = Uri.parse(currentUrl)
                    "${base.scheme}://${base.host}$path"
                }.getOrNull() ?: return@evaluateJavascript
                view.loadUrl(target)
            } else {
                // Services that show one visible watch button instead of a quality list.
                tryClickWatchButton(
                    view,
                    config.buttonTextPatterns,
                    config.excludeButtonTextPatterns
                )
            }
        }
    }

    /** Clicks the website's own visible watch control — the same click the user would make. */
    private fun tryClickWatchButton(
        view: WebView,
        textPatterns: List<String>,
        excludePatterns: List<String>
    ) {
        if (
            directPlayTriggered ||
            playbackAutomationTimedOut ||
            directPlayProbeInFlight ||
            textPatterns.isEmpty()
        ) return
        val pattern = JSONObject.quote(textPatterns.joinToString("|") { "(?:$it)" })
        val patternList = JSONArray(textPatterns).toString()
        val exclude = JSONObject.quote(
            excludePatterns.ifEmpty { listOf("\\u0000") }.joinToString("|") { "(?:$it)" }
        )
        directPlayProbeInFlight = true
        val script = """
            (function() {
              try {
                var matcher = new RegExp($pattern, 'i');
                var blocked = new RegExp($exclude, 'i');
                var patterns = $patternList;
                function visible(el) {
                  var box = el.getBoundingClientRect();
                  var style = window.getComputedStyle(el);
                  return box.width > 30 && box.height > 20 &&
                    style.display !== 'none' && style.visibility !== 'hidden' &&
                    style.pointerEvents !== 'none' && !el.disabled;
                }
                function score(el) {
                  var text = (el.innerText || el.textContent || '').trim();
                  var exact = patterns.some(function(value) {
                    try { return new RegExp('^(?:' + value + ')$', 'i').test(text); }
                    catch (_) { return false; }
                  });
                  var tag = (el.tagName || '').toLowerCase();
                  return (exact ? 10000 : 0) +
                    (tag === 'button' || tag === 'a' ? 500 : 0) -
                    text.length * 3;
                }
                // MyMoviz has used both semantic buttons and small SPA controls with
                // an onclick handler. Include the latter, but do not broaden this to
                // every div: a card/container click could open the wrong title.
                var candidates = Array.from(document.querySelectorAll(
                  'button,[role="button"],a,[onclick]'
                )).filter(function(el) {
                  var text = (el.innerText || el.textContent || '').trim();
                  return text && text.length < 40 && matcher.test(text) &&
                    !blocked.test(text) && visible(el);
                });
                if (!candidates.length) return 'none';
                candidates.sort(function(a, b) { return score(b) - score(a); });
                candidates[0].click();
                return 'clicked';
              } catch (error) {
                return 'none';
              }
            })();
        """.trimIndent()
        view.evaluateJavascript(script) { result ->
            directPlayProbeInFlight = false
            if (result?.contains("clicked") == true) {
                // A DOM click is only an attempt. SPA handlers can ignore a click
                // while hydrating, so retries stop only after a real player route.
                lastDirectPlayAttemptAt = SystemClock.uptimeMillis()
            }
        }
    }

    private fun scheduleSiteContinue(view: WebView = webView) {
        if (smEpisode != null) return
        val adapter = serviceAdapter ?: return
        if (
            !autoResumeRequested ||
            autoResumeActionTriggered ||
            playbackAutomationTimedOut ||
            (requestedResumeStrategy ?: adapter.resumeStrategy) !=
                ResumeStrategy.CLICK_SITE_CONTINUE
        ) return
        // A movie direct-play resolver is more precise (language + quality).
        // Do not race it with a second generic site action.
        if (directPlayRequested && adapter.directPlay != null) return
        listOf(
            250L, 700L, 1_300L, 2_100L, 3_200L, 4_600L, 6_300L, 8_300L, 10_800L
        ).forEach { delay ->
            view.postDelayed({ tryClickSiteContinue(view) }, delay)
        }
    }

    /**
     * Activates a normal visible website action on a stable detail page.
     * ParsiFlix uses Continue Watching; account-synced FilmRooz items use
     * Play Online. No media URL is read or touched.
     */
    private fun tryClickSiteContinue(view: WebView = webView) {
        // Direct play already moved the page on; a second click would navigate twice.
        if (
            autoResumeActionTriggered ||
            directPlayTriggered ||
            playbackAutomationTimedOut ||
            continueProbeInFlight ||
            SystemClock.uptimeMillis() - lastContinueAttemptAt <
                ACTION_RETRY_COOLDOWN_MS
        ) return
        val adapter = serviceAdapter ?: return
        if (!adapter.isContentUrl(view.url.orEmpty())) return
        val textPatterns = requestedActionButtonPatterns.ifEmpty {
            adapter.resumeButtonTextPatterns
        }
        if (textPatterns.isEmpty()) return
        val pattern = JSONObject.quote(
            textPatterns.joinToString("|") { "(?:$it)" }
        )
        val patternList = JSONArray(textPatterns).toString()
        continueProbeInFlight = true
        val script = """
            (function() {
              try {
                var matcher = new RegExp($pattern, 'i');
                var patterns = $patternList;
                function visible(el) {
                  var r = el.getBoundingClientRect();
                  var style = window.getComputedStyle(el);
                  return r.width > 30 && r.height > 20 &&
                    style.display !== 'none' && style.visibility !== 'hidden' &&
                    style.pointerEvents !== 'none' && !el.disabled;
                }
                var candidates = Array.from(document.querySelectorAll(
                  'button,[role="button"],a'
                )).filter(function(el) {
                  var text = (el.innerText || el.textContent || '').trim();
                  return text && text.length < 80 && matcher.test(text) && visible(el);
                });
                if (!candidates.length) return 'none';
                candidates.sort(function(a, b) {
                  function score(el) {
                    var text = (el.innerText || el.textContent || '').trim();
                    var exact = patterns.some(function(value) {
                      try {
                        return new RegExp('^(?:' + value + ')$', 'i').test(text);
                      } catch (_) { return false; }
                    });
                    var tag = (el.tagName || '').toLowerCase();
                    return (exact ? 10000 : 0) +
                      (tag === 'button' || tag === 'a' ? 500 : 0) -
                      (/فصل|قسمت|episode|season/i.test(text) ? 1000 : 0) -
                      text.length * 3;
                  }
                  return score(b) - score(a);
                });
                candidates[0].click();
                return (candidates[0].innerText || 'clicked').trim().slice(0, 120);
              } catch (e) {
                return 'none';
              }
            })();
        """.trimIndent()
        view.evaluateJavascript(script) { result ->
            continueProbeInFlight = false
            if (!result.isNullOrBlank() && result != "\"none\"" && result != "null") {
                // Keep retrying until navigation reaches a configured player URL.
                // "click()" alone is not proof that a hydrating SPA accepted it.
                lastContinueAttemptAt = SystemClock.uptimeMillis()
                view.postDelayed({ tryRestoreResumePosition(view) }, 1_000L)
            }
        }
    }

    private fun captureResumeMetadata(url: String) {
        val playerSelector = JSONObject.quote(
            serviceAdapter?.playerSelectors.orEmpty().joinToString(",").ifBlank {
                "video,iframe[allowfullscreen],.video-js,.plyr," +
                    "[class*='video-player' i],[class*='player-wrapper' i]"
            }
        )
        val script = """
            (function() {
                function content(selector) {
                  var el = document.querySelector(selector);
                  return el ? (el.content || el.src || '') : '';
                }
                var video = document.querySelector('video');
                var player = null;
                try { player = document.querySelector($playerSelector); } catch (e) {}
                var position = video && isFinite(video.currentTime)
                  ? Math.round(video.currentTime * 1000) : 0;
                var duration = video && isFinite(video.duration)
                  ? Math.round(video.duration * 1000) : 0;
                var largeImage = Array.from(document.images || []).find(function(img) {
                  var r = img.getBoundingClientRect();
                  var text = ((img.alt || '') + ' ' + (img.className || '')).toLowerCase();
                  return r.width >= 160 && r.height >= 160 &&
                         !/logo|avatar|icon|profile|qr/.test(text);
                });
                var poster = content('meta[property="og:image"]') ||
                             content('meta[name="twitter:image"]') ||
                             (video ? (video.poster || '') : '') ||
                             (largeImage ? (largeImage.currentSrc || largeImage.src || '') : '');
                var heading = Array.from(document.querySelectorAll('h1,h2'))
                  .find(function(el) {
                    var r = el.getBoundingClientRect();
                    var text = (el.innerText || '').trim();
                    return r.width > 0 && r.height > 0 &&
                           text.length > 1 && text.length < 140;
                  });
                var imageTitle = largeImage ? (largeImage.alt || '') : '';
                imageTitle = imageTitle.replace(/\s*کاور\s*$/i, '').trim();
                return JSON.stringify({
                    pageUrl: location.href,
                    // Several TV sites keep a generic app name in og:title.
                    // Prefer the visible content heading for a useful card.
                    title: (heading ? heading.innerText.trim() : '') ||
                           imageTitle ||
                           content('meta[property="og:title"]') ||
                           document.title || '',
                    poster: poster,
                    position: position,
                    duration: duration,
                    playable: !!(video || player)
                });
            })();
        """.trimIndent()
        webView.evaluateJavascript(script) { raw ->
            val payload = decodeJavascriptJson(raw) ?: return@evaluateJavascript
            // SPA routes can change while evaluateJavascript is in flight. Reject a
            // response unless the requested route, DOM route and current WebView route
            // still describe the same top-level page.
            val pageUrl = payload.optString("pageUrl").trim()
            val currentUrl = webView.url.orEmpty()
            if (
                !ContentMetadataPolicy.isSameTopLevelPage(url, pageUrl) ||
                !ContentMetadataPolicy.isSameTopLevelPage(url, currentUrl)
            ) return@evaluateJavascript

            val title = payload.optString("title").trim()
            val poster = payload.optString("poster").trim()
            val position = payload.optLong("position").coerceAtLeast(0L)
            val duration = payload.optLong("duration").coerceAtLeast(0L)
            val detectedPlayer = payload.optBoolean("playable")
            val adapter = serviceAdapter
            val isContent = adapter?.isContentUrl(url) == true
            val playable = detectedPlayer || adapter?.isPlaybackUrl(url) == true
            // ParsiFlix updates location.href before its detail view has hydrated.
            // During that short window document.title is still the service homepage.
            // Never let that generic shell overwrite a real title in Recently Opened.
            if (
                isContent &&
                ContentMetadataPolicy.isGenericShellTitle(
                    title = title,
                    serviceId = serviceId,
                    serviceName = serviceName
                )
            ) {
                currentTitle = title
                return@evaluateJavascript
            }
            val savedLocalPoster = if (isContent) {
                app.libraryRepository.localPoster(url)
            } else {
                null
            }
            val resolvedPoster = savedLocalPoster ?: poster

            currentTitle = title
            currentPoster = resolvedPoster
            currentResumePosition = position
            currentDuration = duration
            currentIsPlayable = playable
            if (isContent) {
                lastContentUrl = url
                lastContentTitle = title
                lastContentPoster = resolvedPoster
            }

            if (adapter?.shouldRecord(
                    url = url,
                    title = title,
                    hasPoster = resolvedPoster.isNotBlank(),
                    playerDetected = detectedPlayer
                ) != true
            ) {
                return@evaluateJavascript
            }

            lifecycleScope.launch {
                app.libraryRepository.recordVisit(
                    serviceId = serviceId,
                    serviceName = serviceName,
                    url = url,
                    title = title,
                    posterUrl = resolvedPoster,
                    resumePosition = 0L,
                    duration = 0L,
                    isPlayable = false
                )
            }
            if (
                isContent &&
                savedLocalPoster == null &&
                poster.startsWith("http")
            ) {
                webView.postDelayed(
                    { cacheAuthenticatedPoster(url, poster) },
                    500L
                )
            }
        }
    }

    private fun decodeJavascriptJson(raw: String?): JSONObject? = runCatching {
        val decoded = JSONTokener(raw.orEmpty()).nextValue() as? String
            ?: return@runCatching null
        JSONObject(decoded)
    }.getOrNull()

    private fun cacheAuthenticatedPoster(pageUrl: String, posterUrl: String) {
        val sameHost = runCatching {
            android.net.Uri.parse(pageUrl).host.equals(
                android.net.Uri.parse(posterUrl).host,
                ignoreCase = true
            )
        }.getOrDefault(false)
        if (!sameHost || app.libraryRepository.hasLocalPoster(pageUrl)) return
        val safePage = JSONObject.quote(pageUrl)
        val safePoster = JSONObject.quote(posterUrl)
        val script = """
            (function() {
              if (!window.AminPoster) return;
              window.__aminPosterCache = window.__aminPosterCache || {};
              if (window.__aminPosterCache[$safePoster]) return;
              window.__aminPosterCache[$safePoster] = true;
              fetch($safePoster, {credentials:'include'})
                .then(function(response) {
                  var type = (response.headers.get('content-type') || '')
                    .toLowerCase().split(';')[0];
                  if (!response.ok || type.indexOf('image/') !== 0) {
                    throw new Error('not-image');
                  }
                  return response.blob().then(function(blob) {
                    return {blob:blob, type:type};
                  });
                })
                .then(function(result) {
                  if (result.blob.size > 1500000) throw new Error('too-large');
                  var reader = new FileReader();
                  reader.onload = function() {
                    var value = String(reader.result || '');
                    var comma = value.indexOf(',');
                    if (comma < 0) return;
                    window.AminPoster.save(
                      $safePage,
                      $safePoster,
                      result.type,
                      value.slice(comma + 1)
                    );
                  };
                  reader.readAsDataURL(result.blob);
                })
                .catch(function() {
                  window.__aminPosterCache[$safePoster] = false;
                });
            })();
        """.trimIndent()
        webView.evaluateJavascript(script, null)
    }

    /**
     * Best-effort resume for ordinary HTML5 video. Some DRM or iframe players
     * intentionally prevent seeking from the host page; in that case the exact
     * content URL still resumes and the website remains in control.
     */
    private fun tryRestoreResumePosition(view: WebView = webView) {
        if (requestedResumePosition < 5_000L || resumeApplied) return
        val seconds = requestedResumePosition / 1000.0
        val script = """
            (function() {
              window.__aminResumeTarget = $seconds;
              function applyResume() {
                var video = document.querySelector('video');
                if (!video || !isFinite(video.duration) || video.duration <= 0) return false;
                var target = Math.min(
                  window.__aminResumeTarget,
                  Math.max(0, video.duration - 10)
                );
                try {
                  if (Math.abs((video.currentTime || 0) - target) > 3) {
                    video.currentTime = target;
                  }
                  return true;
                } catch (e) {
                  return false;
                }
              }
              if (applyResume()) return true;
              if (!window.__aminResumeTimer) {
                var tries = 0;
                window.__aminResumeTimer = setInterval(function() {
                  tries++;
                  if (applyResume() || tries >= 30) {
                    clearInterval(window.__aminResumeTimer);
                    window.__aminResumeTimer = 0;
                  }
                }, 500);
              }
              return false;
            })();
        """.trimIndent()
        view.evaluateJavascript(script) { result ->
            if (result == "true") resumeApplied = true
        }
    }

    private var leavingPlayback = false

    /** Saves the resume point the same way pausing the app does, then closes the player. */
    private fun leavePlaybackToApp() {
        if (leavingPlayback) return
        leavingPlayback = true
        playbackAutomationHandler.removeCallbacks(playbackAutomationTimeout)
        if (customView != null) webView.webChromeClient?.onHideCustomView()
        val close = Runnable { if (!isFinishing) finish() }
        // Finish once the checkpoint has run, or shortly after if the page cannot answer.
        webView.postDelayed(close, 700L)
        webView.evaluateJavascript(
            "try{if(window.__aminReportActivePlayback)" +
                "window.__aminReportActivePlayback('checkpoint');}catch(e){}"
        ) {
            webView.removeCallbacks(close)
            close.run()
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    quickMenu.isShowing -> {
                        quickMenu.dismiss()
                        webView.requestFocus()
                    }
                    mouseKeyboard.isShowing -> mouseKeyboard.dismiss()
                    livePreviewFrame?.expanded == true -> livePreviewFrame?.shrink()
                    livePreviewFrame != null -> finish()
                    playbackSessionController.handleBackPress(isFullscreen = customView != null) -> {
                        // Handled by controller, activity is finishing.
                    }
                    // Playback the app started (Play, Continue) is a one-level destination:
                    // Back, paused or not, returns to the app instead of walking back
                    // through the provider's own title page.
                    (directPlayRequested || autoResumeRequested) && !liveTheaterModeRequested ->
                        leavePlaybackToApp()
                    customView != null -> webView.webChromeClient?.onHideCustomView()
                    playbackLoadingView.isShowing -> {
                        playbackAutomationHandler.removeCallbacks(playbackAutomationTimeout)
                        finish()
                    }
                    // A channel card is a one-level destination. Back must always
                    // restore Home and its previous focused card, never reveal the
                    // service's intermediate channel grid.
                    liveTheaterModeRequested -> finish()
                    errorView.visibility == View.VISIBLE && webView.canGoBack() -> {
                        errorView.visibility = View.GONE
                        webView.goBack()
                    }
                    webView.canGoBack() -> webView.goBack()
                    else -> finish()
                }
            }
        })
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (isKeyboardDismissKey(keyCode) && mouseKeyboard.isShowing) {
            mouseKeyboard.dismiss()
            return true
        }
        when (keyCode) {
            KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_INFO -> {
                openQuickMenu()
                return true
            }
            KeyEvent.KEYCODE_PROG_RED,
            KeyEvent.KEYCODE_F11 -> {
                requestPlayerFullscreen()
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER -> {
                if (event.repeatCount >= 1) {
                    requestPlayerFullscreen()
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) pendingNextStart = null
        return super.dispatchTouchEvent(ev)
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) pendingNextStart = null
        if (
            isKeyboardDismissKey(event.keyCode) &&
            mouseKeyboard.isShowing
        ) {
            if (event.action == KeyEvent.ACTION_DOWN) mouseKeyboard.dismiss()
            return true
        }
        if (handleAssistKey(event)) return true
        return super.dispatchKeyEvent(event)
    }

    /**
     * While the chip is showing, OK presses the site's own button instead of play/pause.
     * The whole press (down, repeats, up) is kept from the page and from long-press fullscreen.
     */
    private fun handleAssistKey(event: KeyEvent): Boolean {
        val isOk = event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
            event.keyCode == KeyEvent.KEYCODE_ENTER
        if (!isOk) return false
        if (assistKeyConsumed) {
            if (event.action == KeyEvent.ACTION_UP) assistKeyConsumed = false
            return true
        }
        val chip = assistChip ?: return false
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0 ||
            chip.visibility != View.VISIBLE || quickMenu.isShowing) return false
        if (!pressAssistByUser()) return false
        assistKeyConsumed = true
        return true
    }

    /** OK on the remote or a mouse click on the chip. Returns false when nothing was pressed. */
    private fun pressAssistByUser(): Boolean {
        val chip = assistChip ?: return false
        val action = chip.action ?: return false
        val config = PlayerAssist.config(serviceId) ?: return false
        if (chip.visibility != View.VISIBLE) return false
        if (action == PlayerAssist.Action.NEXT_EPISODE) {
            // Pressed sooner: the countdown must not fire again for this episode.
            assistAutoFiredFor = assistEpisodeKey
        }
        pressAssist(config, action, automatic = false)
        return true
    }

    private fun isKeyboardDismissKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_BACK ||
            keyCode == KeyEvent.KEYCODE_ESCAPE ||
            keyCode == KeyEvent.KEYCODE_BUTTON_B

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        // USB mouse back/forward buttons behave like browser navigation.
        if (event.actionMasked == MotionEvent.ACTION_BUTTON_PRESS) {
            when (event.actionButton) {
                MotionEvent.BUTTON_SECONDARY -> {
                    if (mouseKeyboard.isShowing) {
                        mouseKeyboard.dismiss()
                        return true
                    }
                    openQuickMenu()
                    return true
                }
                MotionEvent.BUTTON_BACK -> {
                    onBackPressedDispatcher.onBackPressed()
                    return true
                }
                MotionEvent.BUTTON_FORWARD -> {
                    if (webView.canGoForward()) webView.goForward()
                    return true
                }
            }
        }
        // Left click and wheel scrolling are deliberately left to WebView.
        return super.dispatchGenericMotionEvent(event)
    }

    private fun retry() {
        errorView.visibility = View.GONE
        if (retryTunedLiveRoute()) return
        val target = lastFailedUrl ?: webView.url
        if (target != null) webView.loadUrl(target) else webView.reload()
    }

    private fun hideSystemUi() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    override fun onPause() {
        pendingNextStart = null
        publicLivePlayer?.setForeground(false)
        metadataHandler.removeCallbacks(metadataRunnable)
        assistHandler.removeCallbacks(assistRunnable)
        hideAssistChip()
        if (::webView.isInitialized) {
            webView.evaluateJavascript(
                "if(window.__aminReportActivePlayback)" +
                    "window.__aminReportActivePlayback('checkpoint');",
                null
            )
            webView.url?.let { captureResumeMetadata(it) }
        }
        CookieManager.getInstance().flush()
        webView.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        publicLivePlayer?.setForeground(true)
        webView.onResume()
        metadataHandler.removeCallbacks(metadataRunnable)
        metadataHandler.postDelayed(metadataRunnable, 8_000L)
        assistHandler.removeCallbacks(assistRunnable)
        if (assistChip != null) assistHandler.postDelayed(assistRunnable, 3_000L)
        hideSystemUi()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onDestroy() {
        disposePublicLivePlayer()
        metadataHandler.removeCallbacks(metadataRunnable)
        playbackAutomationHandler.removeCallbacksAndMessages(null)
        assistHandler.removeCallbacksAndMessages(null)
        customView?.let { root.removeView(it) }
        customView = null
        webView.apply {
            stopLoading()
            (parent as? ViewGroup)?.removeView(this)
            destroy()
        }
        super.onDestroy()
    }
}

// Checked for every request of a live page, so they are built once instead of per request.
private val LIVE_AD_DOMAINS = listOf(
    "yektanet.com", "mediaad.org", "sabavision.com", "clickyab.com",
    "tapsell.ir", "tavoos.net", "poshtiban.com", "doubleclick.net",
    "googlesyndication.com", "google-analytics.com", "ad.ir", "adro.ir",
    "anjammidam.com/banner", "kaprila.com", "magnetadservices.com",
    "mgid.com", "popads.net", "exoclick.com", "propellerads.com",
    "adnxs.com", "criteo.com", "outbrain.com", "taboola.com",
    "adsterra.com", "monetag.com", "juicyads.com", "trafficjunky.com",
    "onclickads.com", "clickadu.com", "push.house", "hilltopads.net"
)
private val BABAK_AD_PATH =
    Regex("/(?:ads?|advert|banner|popunder|popup|clickunder)(?:[/?#]|$)")
