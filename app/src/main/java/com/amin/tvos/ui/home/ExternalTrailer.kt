package com.amin.tvos.ui.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.amin.tvos.data.model.UserAgentMode
import com.amin.tvos.data.trailer.ExternalTrailerPolicy
import com.amin.tvos.data.trailer.ExternalTrailerPolicy.Provider
import com.amin.tvos.data.trailer.IranianTrailers
import java.io.ByteArrayInputStream

/**
 * Plays a public teaser from Aparat, Namava or Televika's YouTube channel behind Home's native
 * controls, the same way [InlineFilmRoozTrailer] plays FilmRooz's. Only the page that
 * [ExternalTrailerPolicy] allows is opened; ad and tracking hosts are never loaded; no cookie of
 * another site, media link or bridge is used. The site's own play control starts the video.
 */
@Composable
internal fun ExternalTrailer(
    page: ExternalTrailerPolicy.Page,
    muted: Boolean,
    onReady: () -> Unit,
    onFailed: () -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ready = rememberUpdatedState(onReady)
    val failed = rememberUpdatedState(onFailed)
    val finished = rememberUpdatedState(onFinished)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            ExternalTrailerWebView(context).apply {
                configure(page, { ready.value() }, { failed.value() }, { finished.value() })
            }
        },
        update = { it.updateMute(muted) },
        onRelease = { it.release() }
    )
}

private class ExternalTrailerWebView(context: Context) : WebView(context) {
    override fun requestFocus(direction: Int, previouslyFocusedRect: android.graphics.Rect?): Boolean = false
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isFocusable = false
        isFocusableInTouchMode = false
        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        (parent as? ViewGroup)?.apply {
            isFocusable = false
            isFocusableInTouchMode = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
    }

    private var released = false
    private var muted = true
    private lateinit var page: ExternalTrailerPolicy.Page
    private val nativeMute = WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO)

    @SuppressLint("SetJavaScriptEnabled")
    fun configure(page: ExternalTrailerPolicy.Page, onReady: () -> Unit, onFailed: () -> Unit, onFinished: () -> Unit) {
        this.page = page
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
            mediaPlaybackRequiresUserGesture = false
            userAgentString = UserAgentMode.DESKTOP.value
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
        muteNativeAudio(true)
        var finished = false
        var started = false
        fun fail(broken: Boolean) {
            if (finished || released) return
            finished = true
            muteNativeAudio(true)
            // Only a page that answered with an error is forgotten; a slow network is not.
            if (broken) IranianTrailers.reportFailed(page.url)
            onFailed()
        }
        var attempts = 0
        val poll = object : Runnable {
            override fun run() {
                if (released || finished) return
                if (attempts++ >= 70) { fail(false); return }
                evaluateJavascript(script(page, muted, attempts)) { raw ->
                    if (released || finished) return@evaluateJavascript
                    when (raw) {
                        "\"error\"" -> fail(true)
                        "\"playing\"" -> {
                            finished = true
                            onReady()
                            watchForEnd(onFinished)
                        }
                        else -> postDelayed(this, 400L)
                    }
                }
            }
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.isForMainFrame && request.url.toString() != page.url

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                if (ExternalTrailerPolicy.isBlockedHost(request.url.host)) {
                    WebResourceResponse("text/plain", "utf-8", 204, "No Content", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                } else null

            override fun onPageFinished(view: WebView, url: String) {
                if (!started && !released) {
                    started = true
                    post(poll)
                }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) fail(false)
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (!released) { finished = true; onFailed() }
                return true
            }
        }
        postDelayed({ fail(false) }, 35_000L)
        if (page.provider == Provider.YOUTUBE) {
            // YouTube embeds need a referrer that names the app.
            loadDataWithBaseURL(YOUTUBE_BASE, youTubeHtml(page.videoId), "text/html", "utf-8", null)
        } else {
            loadUrl(page.url)
        }
    }

    private fun watchForEnd(onFinished: () -> Unit) {
        val watch = object : Runnable {
            override fun run() {
                if (released) return
                evaluateJavascript(endScript(page)) { ended ->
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
        evaluateJavascript(muteScript(page, value), null)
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

private const val YOUTUBE_BASE = "https://com.amin.tvos/"

private fun youTubeHtml(id: String): String = """
<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}#p{position:fixed;top:0;left:0;right:0;bottom:0;width:100%;height:100%}</style>
</head><body><div id="p"></div><script>
window.__amState='waiting';var player=null;
function onYouTubeIframeAPIReady(){
  player=new YT.Player('p',{host:'https://www.youtube-nocookie.com',videoId:'$id',width:'100%',height:'100%',
    playerVars:{autoplay:1,mute:1,controls:0,disablekb:1,fs:0,rel:0,playsinline:1,iv_load_policy:3,modestbranding:1},
    events:{
      onReady:function(e){e.target.mute();e.target.playVideo();},
      onStateChange:function(e){window.__amState={'0':'ended','1':'playing','2':'paused'}[String(e.data)]||'buffering';},
      onError:function(){window.__amState='error';}
    }});
}
</script><script src="https://www.youtube.com/iframe_api"></script></body></html>
""".trimIndent()

/** Starts the site's own player once and pins its video full screen; answers its state. */
private fun script(page: ExternalTrailerPolicy.Page, muted: Boolean, attempt: Int): String = when (page.provider) {
    Provider.YOUTUBE -> """
        (function(){
          var s=window.__amState;
          try{ if(player){ if($muted) player.mute(); else player.unMute();
            if(s==='paused') player.playVideo(); } }catch(e){}
          return s==='playing'?'playing':(s==='error'?'error':'buffering');
        })()
    """.trimIndent()
    else -> """
        (function(){
          try{
            var v=document.querySelector('video');
            if(!v){
              if($attempt % 6 === 1){ ${startAction(page.provider)} }
              return 'waiting';
            }
            if(!v.classList.contains('aminema-trailer')){
              v.classList.add('aminema-trailer');
              var st=document.createElement('style');
              st.textContent='html,body{background:#000!important;overflow:hidden!important}'+
                'body *{visibility:hidden!important}'+
                'video.aminema-trailer{visibility:visible!important;position:fixed!important;top:0!important;left:0!important;'+
                'max-width:none!important;max-height:none!important;'+
                'object-fit:cover!important;background:#000!important;z-index:2147483647!important;transform:none!important}';
              document.head.appendChild(st);
            }
            // Inline !important beats the site's own utility classes (Aparat sized it to 0px).
            // Pixel sizes: in this embedded web view 'vh' resolved to 0.
            var pin={position:'fixed',top:'0',left:'0',right:'auto',bottom:'auto',
              width:innerWidth+'px',height:innerHeight+'px',
              'max-width':'none','max-height':'none','min-height':'0','object-fit':'cover',
              visibility:'visible','z-index':'2147483647',transform:'none',display:'block',background:'#000'};
            for(var k in pin){ if(v.style.getPropertyValue(k)!==pin[k]||v.style.getPropertyPriority(k)!=='important') v.style.setProperty(k,pin[k],'important'); }
            v.defaultMuted=$muted; v.muted=$muted; v.playsInline=true;
            if(v.error) return 'error';
            if(v.paused && !v.ended){ var p=v.play(); if(p&&p.catch) p.catch(function(){}); }
            return v.videoWidth>0 && v.currentTime>0.06 ? 'playing' : 'buffering';
          }catch(e){ return 'waiting'; }
        })()
    """.trimIndent()
}

private fun startAction(provider: Provider): String {
    val find = when (provider) {
        // Aparat's embed shows a poster with its own play control.
        Provider.APARAT -> "document.querySelector('[class*=\"_play-icon\"]')||document.querySelector('[class*=\"_poster\"]')"
        // Namava's title page plays its preview from its own «پیش نمایش» button.
        Provider.NAMAVA -> "[].slice.call(document.querySelectorAll('button')).filter(function(x){" +
            "return x.textContent.replace(/\\s+/g,' ').trim()==='پیش نمایش';})[0]"
        Provider.YOUTUBE -> "null"
    }
    // The players listen for pointer presses, not for a bare click(): send an ordinary press.
    return "var b=$find; if(b){var r=b.getBoundingClientRect(),x=r.left+r.width/2,y=r.top+r.height/2;" +
        "['pointerdown','mousedown','pointerup','mouseup','click'].forEach(function(n){" +
        "var E=n.indexOf('pointer')===0&&window.PointerEvent?PointerEvent:MouseEvent;" +
        "b.dispatchEvent(new E(n,{bubbles:true,cancelable:true,clientX:x,clientY:y,pointerType:'mouse',button:0}));});}"
}

private fun endScript(page: ExternalTrailerPolicy.Page): String = when (page.provider) {
    Provider.YOUTUBE -> "(function(){var s=window.__amState;return s==='ended'||s==='error';})()"
    else -> "(function(){var v=document.querySelector('video.aminema-trailer');return !v||v.ended||!!v.error;})()"
}

private fun muteScript(page: ExternalTrailerPolicy.Page, value: Boolean): String = when (page.provider) {
    Provider.YOUTUBE -> "(function(){try{if(player){if($value)player.mute();else player.unMute();}}catch(e){}})()"
    else -> "(function(){var v=document.querySelector('video.aminema-trailer');if(v){v.defaultMuted=$value;v.muted=$value;}})()"
}
