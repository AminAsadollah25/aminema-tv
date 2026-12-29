package com.amin.tvos.ui.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.amin.tvos.data.FilmRoozPromoPolicy
import com.amin.tvos.data.model.UserAgentMode

/**
 * One non-interactive video surface behind Home's native controls. Loads only the
 * provider's verified trailer page, or a title page that carries the same trailer player; no exported bridge, media URL, cookie copying,
 * feature-film history, or persistent player cache belongs to this component.
 */
@Composable
internal fun InlineFilmRoozTrailer(
    url: String,
    serviceUrl: String,
    muted: Boolean,
    onReady: () -> Unit,
    onFailed: () -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Iranian titles: a public teaser page (Aparat, Namava, Televika YouTube).
    com.amin.tvos.data.trailer.ExternalTrailerPolicy.parse(url)?.let { page ->
        ExternalTrailer(page, muted, onReady, onFailed, onFinished, modifier)
        return
    }
    val safeUrl = FilmRoozPromoPolicy.playableTrailerUrl(url, serviceUrl) ?: return
    val ready = rememberUpdatedState(onReady)
    val failed = rememberUpdatedState(onFailed)
    val finished = rememberUpdatedState(onFinished)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            TrailerWebView(context).apply {
                configure(safeUrl, { ready.value() }, { failed.value() }, { finished.value() })
            }
        },
        update = { it.updateMute(muted) },
        onRelease = { it.release() }
    )
}

/**
 * Until a video's first frame the system draws a grey play sign over it; on the full-screen
 * slideshow that filled the screen for a moment. One empty pixel takes its place.
 */
internal object NoVideoPoster : android.webkit.WebChromeClient() {
    private val empty by lazy { android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888) }
    override fun getDefaultVideoPoster(): android.graphics.Bitmap = empty
}

private class TrailerWebView(context: Context) : WebView(context) {
    // A 1 GB box keeps the lighter 720p stream.
    private val maxTrailerHeight =
        if ((context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice) 720 else 1080

    // Chromium turns a WebView focusable again once a page loads. This preview only ever
    // plays behind the app's own buttons, so it never accepts the remote's focus.
    override fun requestFocus(direction: Int, previouslyFocusedRect: android.graphics.Rect?): Boolean = false
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isFocusable = false
        isFocusableInTouchMode = false
        descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
        // Compose treats the AndroidView host as a focus target while it has a focusable
        // child; blocking at the host keeps D-pad search on the Compose buttons.
        (parent as? android.view.ViewGroup)?.apply {
            isFocusable = false
            isFocusableInTouchMode = false
            descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
    }
    private var released = false
    private var muted = true
    private var playerInitialized = false
    private var allowPlayback = false
    private val nativeMute = WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO)

    @SuppressLint("SetJavaScriptEnabled")
    fun configure(url: String, onReady: () -> Unit, onFailed: () -> Unit, onFinished: () -> Unit) {
        // QA builds only (BuildConfig.DEBUG is false in the published APK).
        if (com.amin.tvos.BuildConfig.DEBUG) setWebContentsDebuggingEnabled(true)
        setBackgroundColor(Color.BLACK)
        webChromeClient = NoVideoPoster
        isFocusable = false
        isFocusableInTouchMode = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        overScrollMode = View.OVER_SCROLL_NEVER
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            // The trailer page never autostarts (JW autostart=false); playback begins only
            // from the poll below. Without native muting (older TV-box WebViews) that first
            // play() waits until the trailer video itself is muted. A gesture requirement
            // set at load time cannot be lifted for the open page, so it must be off here.
            mediaPlaybackRequiresUserGesture = false
            userAgentString = UserAgentMode.DESKTOP.value
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
        muteNativeAudio(true)
        allowPlayback = nativeMute
        var finished = false
        var loading = false
        var retried = false
        fun fail() {
            if (finished || released) return
            finished = true
            muteNativeAudio(true)
            onFailed()
        }
        var attempts = 0
        val poll = object : Runnable {
            override fun run() {
                if (released || finished) return
                // Slow TV boxes need longer to load and buffer; the overall deadline still bounds it.
                if (attempts++ >= 60) { fail(); return }
                evaluateJavascript(trailerScript(muted, allowPlayback, maxTrailerHeight)) { raw ->
                    if (released || finished) return@evaluateJavascript
                    if (raw == "\"error\"") {
                        if (retried) fail() else {
                            // JW sometimes fails during startup; retry this exact verified page once.
                            retried = true
                            loading = false
                            attempts = 0
                            postDelayed({ if (!released && !finished) reload() }, 400L)
                        }
                        return@evaluateJavascript
                    }
                    if (raw != "\"waiting\"") {
                        playerInitialized = true
                        allowPlayback = true
                    }
                    if (raw == "\"playing\"") {
                        finished = true
                        onReady()
                        watchForEnd(onFinished)
                    } else postDelayed(this, 360L)
                }
            }
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.isForMainFrame && request.url.toString() != url

            override fun onPageFinished(view: WebView, page: String) {
                if (!loading && page == url && !released) {
                    loading = true
                    post(poll)
                }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) fail()
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (!released) {
                    finished = true
                    onFailed()
                }
                return true
            }
        }
        postDelayed({ fail() }, 30_000L)
        loadUrl(url)
    }

    private fun watchForEnd(onFinished: () -> Unit) {
        val watch = object : Runnable {
            override fun run() {
                if (released) return
                evaluateJavascript(
                    """(function(){
                        var player=document.querySelector('.aminema-inline-trailer');
                        var video=player&&player.querySelector('video');
                        if(!video||video.ended||video.error) return true;
                        var jw=typeof jwplayer==='function'?jwplayer(player.id):null;
                        var state=jw&&jw.getState?jw.getState():null;
                        return state==='complete'||state==='idle'||state==='error';
                    })()""".trimIndent()
                ) { ended ->
                    if (released) return@evaluateJavascript
                    if (ended == "true") onFinished() else postDelayed(this, 750L)
                }
            }
        }
        postDelayed(watch, 750L)
    }

    fun updateMute(value: Boolean) {
        if (value == muted || released) return
        muted = value
        muteNativeAudio(value)
        if (playerInitialized) evaluateJavascript(
            "(function(){var root=document.querySelector('.aminema-inline-trailer');" +
                "var v=root&&root.querySelector('video');" +
                "if(root&&typeof jwplayer==='function'){" +
                "var p=jwplayer(root.id);if(p&&p.setMute)p.setMute($value);}" +
                "if(v){v.defaultMuted=$value;v.muted=$value;}" +
                "try{localStorage.removeItem('jwplayer.mute');}catch(e){}})()", null
        )
    }

    private fun muteNativeAudio(value: Boolean) {
        if (nativeMute) WebViewCompat.setAudioMuted(this, value)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean = false
    override fun onGenericMotionEvent(event: MotionEvent): Boolean = false

    fun release() {
        if (released) return
        released = true
        muteNativeAudio(true)
        onPause()
        stopLoading()
        destroy()
    }
}

private fun trailerScript(muted: Boolean, play: Boolean, maxHeight: Int) = """
    (function() {
      try {
        var video = document.querySelector('.jwplayer video');
        var player = video && video.closest('.jwplayer');
        if (!player) return 'waiting';
        if (!player.classList.contains('aminema-inline-trailer')) {
          player.classList.add('aminema-inline-trailer');
          var style = document.createElement('style');
          style.textContent =
            'html,body{background:#000!important;overflow:hidden!important;margin:0!important}' +
            'body{visibility:hidden!important}' +
            '.aminema-inline-trailer{visibility:visible!important;position:fixed!important;' +
            'top:0!important;left:0!important;width:100vw!important;height:100vh!important;' +
            'max-width:none!important;max-height:none!important;margin:0!important;z-index:2147483647!important}' +
            '.aminema-inline-trailer video{object-fit:cover!important;pointer-events:none!important}';
          document.head.appendChild(style);
        }
        // JW persists mute and quality in this origin's localStorage, which the real playback
        // page shares. Keep the viewer's own stored values; the trailer's choices stay local.
        var store = null;
        try { store = window.localStorage; } catch (_) {}
        if (store && !window.__aminemaPrefs) {
          window.__aminemaPrefs = { quality: store.getItem('jwplayer.qualityLabel') };
        }
        function restorePrefs() {
          if (!store || !window.__aminemaPrefs) return;
          try {
            store.removeItem('jwplayer.mute');
            var q = window.__aminemaPrefs.quality;
            if (q === null) store.removeItem('jwplayer.qualityLabel');
            else store.setItem('jwplayer.qualityLabel', q);
          } catch (_) {}
        }
        var jw = typeof jwplayer === 'function' ? jwplayer(player.id) : null;
        if (jw && jw.setMute && (!jw.getMute || jw.getMute() !== $muted)) jw.setMute($muted);
        video.defaultMuted = $muted;
        video.muted = $muted;
        video.playsInline = true;
        if (jw && jw.getQualityLevels && jw.setCurrentQuality && !window.__aminemaQuality) {
          // The provider defaults to its lowest (240p) file. Pick the best visible quality
          // for this frame (1080p only when it spans the screen) from the player's own menu,
          // exactly like choosing it by hand. Only
          // the menu labels are read; no media address is inspected or stored.
          var levels = jw.getQualityLevels() || [];
          if (levels.length) {
            window.__aminemaQuality = true;
            var pick = -1, pickHeight = 0;
            var cap = Math.min($maxHeight, innerWidth * devicePixelRatio > 1300 ? 1080 : 720);
            for (var i = 0; i < levels.length; i++) {
              var h = parseInt(levels[i].height || levels[i].label, 10) || 0;
              if (h <= cap && h > pickHeight) { pick = i; pickHeight = h; }
            }
            if (pick >= 0 && (!jw.getCurrentQuality || jw.getCurrentQuality() !== pick)) jw.setCurrentQuality(pick);
          }
        }
        restorePrefs();
        var state = jw && jw.getState ? jw.getState() : '';
        if (state === 'error' || video.error) return 'error';
        if ($play && !video.ended) {
          // JW remains idle when only the underlying HTML5 element is asked to play;
          // initiate the same ordinary playback as the provider's Play control.
          // A quality switch made before play (older WebViews start gated) can leave JW in
          // 'buffering' over a paused, fully loaded video; that state needs the same nudge.
          var stalled = state === 'buffering' && video.paused && video.readyState >= 3;
          if (jw && jw.play && (state === 'idle' || state === 'paused' || stalled)) jw.play(true);
          if ((!jw || stalled) && video.paused) {
            var start = video.play();
            if (start && start.catch) start.catch(function(){});
          }
        }
        return video.videoWidth > 0 && video.currentTime > 0.06 ? 'playing' : 'buffering';
      } catch (_) { return 'waiting'; }
    })()
""".trimIndent()
