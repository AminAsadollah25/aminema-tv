package com.amin.tvos.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.net.http.SslError
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.webkit.*
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Isolated two-site browser. Uses the site's controls; no media URL/manifest/credential access. */
class FarsiLandActivity:ComponentActivity() {
    private lateinit var root:FrameLayout
    private lateinit var web:WebView
    private lateinit var loading:PlaybackLoadingView
    private lateinit var error:TvErrorView
    private val handler=Handler(Looper.getMainLooper())
    private val asyncGuard=FarsiLandAsyncGuard()
    private val startup=FarsiLandStartupGate()
    private val progress=FarsiLandProgressGuard()
    private var stallRetryUsed=false
    private var seekRetryUsed=false
    private val children=mutableSetOf<WebView>()
    private var startedAt=0L
    private var flowStartedAt=0L
    private var document=0
    private var inFlight=false
    private var inFlightAt=0L
    private var preparing=false
    private var stopped=false
    private var playing=false
    private var chosenDocument=-1
    private val triedQualities=mutableSetOf<String>()
    private var recovering=false
    private val triedPlayers=mutableSetOf<String>()
    private var noPictureSince=0L
    private companion object { val undecodable=mutableSetOf<String>() }
    private var ticks=0
    private var custom:View?=null
    private var customCallback:WebChromeClient.CustomViewCallback?=null
    private var seed=""
    private var matchedShortcut=false
    private var live=false
    private var resume=FarsiLandResume(0L)
    /** The title or episode page being played; blank once the viewer moves to another one on the site. */
    private var recordPage=""
    private var playerPath=""
    private var resolutionJob:Job?=null
    private var resolutionEpoch=0L
    private var resolving=false
    private var wrapperExpectedUntil=0L
    private var activeWrapperPath:String?=null
    private fun allowedNavigation(url:String):Boolean {
        if(FarsiLandPolicy.allowedPage(url))return true
        val path=runCatching { java.net.URI(url).path }.getOrNull()
        val expected=SystemClock.elapsedRealtime()<wrapperExpectedUntil || (path!=null && path==activeWrapperPath)
        return FarsiLandPolicy.allowedPlayerWrapper(url,expected)
    }
    private val tick=object:Runnable { override fun run(){
        if(stopped || isFinishing || isDestroyed)return
        if(preparing && !startup.confirmed && (SystemClock.elapsedRealtime()-startedAt>45_000 || SystemClock.elapsedRealtime()-flowStartedAt>120_000)){
            recoverOrFail("پخش در مهلت مقرر آماده نشد؛ برای تلاش دوباره یا برگشت از کنترل استفاده کن.");return
        }
        if(inFlight && SystemClock.elapsedRealtime()-inFlightAt>3000L){inFlight=false;asyncGuard.expireInspection()}
        if(!inFlight && !recovering && allowedNavigation(web.url.orEmpty()))inspect()
        handler.postDelayed(this,if(playing && !loading.isShowing)1500L else 400L)
    } }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        WindowCompat.setDecorFitsSystemWindows(window,false)
        hideBars()
        val ep=intent.getStringExtra("sm_episode").orEmpty()
        seed=if(FarsiLandPolicy.isEpisode(ep))ep else intent.getStringExtra("url").orEmpty()
        if(seed.trimEnd('/')=="https://farsiland.com")seed="https://farsiland.com/home"
        live=intent.getBooleanExtra("live_theater_mode",false)
        if(!FarsiLandPolicy.allowedPage(seed)){finish();return}
        val library=(application as com.amin.tvos.AminTvApp).libraryRepository
        if(!live && FarsiPlexPublicPages.isSource(seed)){
            recordPage=seed
            val saved=library.playbackSessions.value.firstOrNull {it.serviceId==FarsiLandPolicy.ID && it.playbackUrl.trimEnd('/')==seed.trimEnd('/')}
                ?.takeIf {it.duration<=0L || it.resumePosition<it.duration*FarsiLandResume.FINISHED}
            resume=FarsiLandResume(saved?.resumePosition ?: intent.getLongExtra("resume_position",0L))
        }
        root=FrameLayout(this).apply {setBackgroundColor(Color.BLACK)}
        web=KeyboardSafeWebView(this).apply {
            setBackgroundColor(Color.BLACK);isFocusable=true;isFocusableInTouchMode=true
            settings.apply {
                javaScriptEnabled=true;domStorageEnabled=true
                allowFileAccess=false;allowContentAccess=false
                mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
                mediaPlaybackRequiresUserGesture=false
                javaScriptCanOpenWindowsAutomatically=true;setSupportMultipleWindows(true)
                userAgentString=com.amin.tvos.data.model.UserAgentMode.DESKTOP.value
            }
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,true)
        root.addView(web,FrameLayout.LayoutParams(-1,-1))
        loading=PlaybackLoadingView(this);root.addView(loading,FrameLayout.LayoutParams(-1,-1))
        error=TvErrorView(this){begin(seed)}.apply {visibility=View.GONE}
        root.addView(error,FrameLayout.LayoutParams(-1,-1));setContentView(root)
        web.setDownloadListener { _,_,_,_,_ -> fail("دانلود باز نشد؛ فقط پخش داخل سایت پشتیبانی می‌شود.") }
        web.webViewClient=object:WebViewClient(){
            override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest):Boolean =
                request.isForMainFrame && !allowedNavigation(request.url.toString())
            @Deprecated("Legacy WebView callback")
            override fun shouldOverrideUrlLoading(view:WebView,url:String)=!allowedNavigation(url)
            override fun shouldInterceptRequest(view:WebView,request:WebResourceRequest):WebResourceResponse? =
                if(FarsiLandPolicy.blockedResourceHost(request.url.host))
                    WebResourceResponse("text/plain","UTF-8",java.io.ByteArrayInputStream(ByteArray(0))) else null
            override fun onPageStarted(view:WebView,url:String,favicon:Bitmap?){
                if(!allowedNavigation(url)){
                    if(com.amin.tvos.BuildConfig.DEBUG){
                        val u=android.net.Uri.parse(url)
                        val route=u.pathSegments.firstOrNull()?.takeIf {it.matches(Regex("[A-Za-z-]{1,30}(\\.php)?"))}?:"other"
                        android.util.Log.d("AminFarsiLand","blocked-navigation scheme=${u.scheme} host=${u.host} route=$route")
                    }
                    view.stopLoading();return
                }
                if(FarsiLandPolicy.allowedPlayerWrapper(url, true)){
                    activeWrapperPath=runCatching { java.net.URI(url).path }.getOrNull()
                    wrapperExpectedUntil=0L
                } else { activeWrapperPath=null }
                watchSourcePage(url)
                asyncGuard.invalidate();recovering=false;noPictureSince=0L
                document++;chosenDocument=-1;inFlight=false;playing=false;startup.reset();progress.reset()
                if(FarsiLandPolicy.isEpisode(url) || (FarsiLandPolicy.isTitle(url) && url.contains("/movies/")))flowStartedAt=SystemClock.elapsedRealtime()
                if(isPlayablePage(url))startedAt=SystemClock.elapsedRealtime()
                if(isPlayablePage(url)){preparing=true;showPlaybackLoading()}
                // The provider's intermediate quality page is part of the same playback
                // attempt. Do not expose it while the user waits for the player.
                else if(!preparing) loading.hide()
            }
            override fun onPageCommitVisible(view:WebView,url:String){
                if(!stopped && !live && allowedNavigation(url))view.evaluateJavascript(FarsiLandScripts.adRequestFilter,null)
            }
            override fun onPageFinished(view:WebView,url:String){
                CookieManager.getInstance().flush()
                if(!stopped && !live && allowedNavigation(url))view.evaluateJavascript(FarsiLandScripts.adRequestFilter,null)
            }
            override fun onReceivedError(view:WebView,request:WebResourceRequest,e:WebResourceError){
                if(!request.isForMainFrame || stopped)return
                if(e.errorCode==ERROR_FAILED_SSL_HANDSHAKE){
                    fail("اتصال امن برقرار نشد؛ تاریخ و ساعت دستگاه را بررسی کن.")
                }else if(!retryOriginal())fail("اتصال به سایت برقرار نشد؛ اینترنت و DNS دستگاه را بررسی کن.")
            }
            override fun onReceivedSslError(view:WebView,h:SslErrorHandler,e:SslError){
                // Always reject invalid TLS. A failed third-party resource must not
                // tear down an otherwise working player. Main-frame errors also
                // reach onReceivedError if the navigation has not committed yet.
                h.cancel()
                if(stopped)return
                val transition=preparing && !startup.confirmed && !live && FarsiLandPolicy.isPlaybackTransition(e.url.orEmpty())
                if(e.url!=view.url && !transition)return
                val badDate=e.hasError(SslError.SSL_NOTYETVALID) || e.hasError(SslError.SSL_EXPIRED) || e.hasError(SslError.SSL_DATE_INVALID)
                fail(if(badDate)"تاریخ گواهی سایت معتبر نیست؛ تاریخ و ساعت دستگاه را بررسی کن."
                     else "گواهی اتصال امن سایت معتبر نیست.")
            }
        }
        web.webChromeClient=object:WebChromeClient(){
            override fun onPermissionRequest(request:PermissionRequest){request.deny()}
            override fun onGeolocationPermissionsShowPrompt(origin:String,callback:GeolocationPermissions.Callback){callback.invoke(origin,false,false)}
            override fun onCreateWindow(view:WebView,isDialog:Boolean,isUserGesture:Boolean,resultMsg:Message):Boolean {
                // Observe only the attempted ordinary navigation. Ad windows never become visible.
                if(children.size>=2)return false
                val child=WebView(this@FarsiLandActivity);children.add(child)
                fun release(){if(children.remove(child))child.destroy()}
                child.webViewClient=object:WebViewClient(){
                    override fun shouldOverrideUrlLoading(v:WebView,r:WebResourceRequest):Boolean {
                        val target=r.url.toString()
                        if(allowedNavigation(target))web.loadUrl(target)
                        handler.post {release()};return true
                    }
                    override fun onPageStarted(v:WebView,url:String,icon:Bitmap?){
                        if(url!="about:blank"){
                            if(allowedNavigation(url))web.loadUrl(url)
                            v.stopLoading();handler.post {release()}
                        }
                    }
                }
                (resultMsg.obj as WebView.WebViewTransport).webView=child;resultMsg.sendToTarget()
                handler.postDelayed({release()},2500L);return true
            }
            override fun onShowCustomView(view:View,callback:CustomViewCallback){
                if(custom!=null){callback.onCustomViewHidden();return}
                custom=view;customCallback=callback;root.addView(view,FrameLayout.LayoutParams(-1,-1))
                if(loading.isShowing)loading.bringToFront()
                hideBars()
            }
            override fun onHideCustomView(){closeCustom()}
        }
        onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){override fun handleOnBackPressed(){finish()}})
        begin(seed)
    }
    private fun isPlayablePage(url:String)=FarsiLandPolicy.isPlayablePage(url) ||
        (allowedNavigation(url) && FarsiLandPolicy.allowedPlayerWrapper(url,true))
    /** The place belongs to one episode; following the site's own links to another ends the recording. */
    private fun watchSourcePage(url:String){
        if(recordPage.isBlank())return
        val u=runCatching {java.net.URI(url)}.getOrNull()?:return
        val path=u.path.orEmpty().trimEnd('/')
        if(FarsiPlexPublicPages.isSource(url)){
            if(path!=java.net.URI(recordPage).path.trimEnd('/')){savePlace(leaving=true);recordPage=""}
        }else if(u.host.orEmpty().endsWith("farsiplex.com") && Regex("^/(episode|movie)/[^/]+$").matches(path)){
            if(playerPath.isBlank())playerPath=path
            else if(path!=playerPath){savePlace(leaving=true);recordPage=""}
        }
    }
    private fun savePlace(leaving:Boolean=false){
        if(live || recordPage.isBlank() || !resume.shouldSave(SystemClock.elapsedRealtime(),leaving))return
        val app=application as com.amin.tvos.AminTvApp
        val page=recordPage;val position=resume.positionMs;val duration=resume.durationMs
        val content=intent.getStringExtra("content_url").orEmpty().takeIf(FarsiLandPolicy::isTitle)
            ?: page.takeIf(FarsiLandPolicy::isTitle) ?: return
        val title=intent.getStringExtra("content_title").orEmpty()
        val poster=intent.getStringExtra("content_poster").orEmpty()
        app.backgroundScope.launch {
            app.libraryRepository.recordPlayback(FarsiLandPolicy.ID,
                app.servicesRepository.findById(FarsiLandPolicy.ID)?.name?:"FarsiLand",
                content,page,title,poster,position,duration,
                com.amin.tvos.data.model.ResumeStrategy.OPEN_PLAYBACK_PAGE)
        }
    }
    private fun retryOriginal():Boolean {
        if(!matchedShortcut || stopped || live || startup.confirmed || playing || seed!=recordPage ||
            SystemClock.elapsedRealtime()-flowStartedAt>=90_000L)return false
        begin(seed,originalOnly=true)
        return true
    }
    private fun begin(url:String,originalOnly:Boolean=false){
        matchedShortcut=false
        playerPath="";resume.restart()
        wrapperExpectedUntil=0L;activeWrapperPath=null
        resolutionJob?.cancel();val epoch=++resolutionEpoch;resolving=false
        asyncGuard.invalidate()
        startup.reset()
        progress.reset();stallRetryUsed=false;seekRetryUsed=false
        stopped=false;playing=false;preparing=isPlayablePage(url);inFlight=false;chosenDocument=-1;startedAt=SystemClock.elapsedRealtime();ticks=0
        if(!originalOnly)flowStartedAt=startedAt
        triedQualities.clear();recovering=false;triedPlayers.clear();noPictureSince=0L
        error.visibility=View.GONE;handler.removeCallbacks(tick)
        if(preparing && !live) showPlaybackLoading()
        if(!originalOnly && !live && FarsiPlexPublicPages.isSource(url)){
            resolving=true;showPlaybackLoading()
            resolutionJob=lifecycleScope.launch {
                val canonical=withContext(Dispatchers.IO){FarsiPlexPublicPages.resolve(url)}
                if(epoch!=resolutionEpoch || stopped || isFinishing || isDestroyed)return@launch
                resolving=false
                if(com.amin.tvos.BuildConfig.DEBUG)android.util.Log.d("AminFarsiLand","public-page-match=${canonical!=null}")
                startedAt=SystemClock.elapsedRealtime();flowStartedAt=startedAt
                matchedShortcut=canonical!=null
                web.loadUrl(canonical?:url);handler.post(tick)
            }
        }else{web.loadUrl(url);handler.post(tick)}
    }
    private fun showPlaybackLoading() {
        loading.showPreparing(
            false,
            episodeLabel = intent.getStringExtra("episode_label"),
            titleText = intent.getStringExtra("content_title").orEmpty(),
            backdropUrl = intent.getStringExtra("content_backdrop").orEmpty(),
            posterUrl = intent.getStringExtra("content_poster").orEmpty()
        )
    }
    private fun inspect(){
        val request=asyncGuard.beginInspection();inFlight=true;inFlightAt=SystemClock.elapsedRealtime()
        web.evaluateJavascript(FarsiLandScripts.playback){encoded ->
            if(!asyncGuard.currentInspection(request) || stopped || isFinishing || isDestroyed)return@evaluateJavascript
            asyncGuard.finishInspection(request)
            inFlight=false
            val data=runCatching {JSONObject(org.json.JSONTokener(encoded).nextValue() as String)}.getOrNull()
            val phase=data?.optString("state").orEmpty()
            if(com.amin.tvos.BuildConfig.DEBUG && ticks++%8==0)android.util.Log.d("AminFarsiLand","phase=$phase ready=${data?.optInt("ready",-1)} paused=${data?.optBoolean("paused")} time=${data?.optInt("time",-1)} playError=${data?.optString("playError")}")
            when(phase){
                "playing", "paused" -> {
                    playing=true;noPictureSince=0L;error.visibility=View.GONE
                    val stable = startup.observe(phase,data?.optDouble("time",0.0)?:0.0,SystemClock.elapsedRealtime(),data?.optBoolean("userPaused")==true)
                    if(!live && recordPage.isNotBlank()){
                        resume.observe(data?.optDouble("time",-1.0)?:-1.0,data?.optDouble("duration",0.0)?:0.0,SystemClock.elapsedRealtime())
                            ?.let {web.evaluateJavascript(FarsiLandScripts.resumeAt(it),null)}
                        savePlace()
                    }
                    if((data?.optBoolean("framePresented")==true || stable) && !(resume.waiting && recordPage.isNotBlank()))loading.hide()
                }
                "gate" -> {loading.hide();playing=false;stopped=true;handler.removeCallbacks(tick)
                    android.widget.Toast.makeText(this,"سایت برای دسترسی اقدام تبلیغاتی می‌خواهد؛ پخش بدون تبلیغ تأیید نشد.",android.widget.Toast.LENGTH_LONG).show()}
                "quality", "player-quality" -> if(phase=="player-quality" || chosenDocument!=document){
                    val array=data?.optJSONArray("labels")
                    val labels=(0 until (array?.length()?:0)).map {array!!.optString(it)}
                    val index=FarsiLandPolicy.qualityIndex(labels,live)
                    if(index!=null){chosenDocument=document;triedQualities.add(labels[index].trim())
                        if(phase=="quality" && FarsiLandPolicy.isWrapperQualityPage(web.url.orEmpty()) &&
                            labels[index].trim().matches(Regex("^(1080|720|480)p?$",RegexOption.IGNORE_CASE)))
                            wrapperExpectedUntil=SystemClock.elapsedRealtime()+45_000L
                        val nodes=if(phase=="player-quality")"Array.from(document.querySelectorAll('.plyr button[data-plyr=\"quality\"]')).filter(function(b){return /^(480|720|1080)$/.test(b.value);})" else FarsiLandScripts.entryQualityNodes
                        web.evaluateJavascript("(function(){var a=$nodes;if(a[$index])a[$index].click();})()",null)}
                    else if(labels.isNotEmpty())fail("کیفیت مجاز پیدا نشد؛ گزینهٔ ۲۱۶۰ خودکار انتخاب نمی‌شود.")
                }
                "other-player" -> if(triedPlayers.add(FarsiLandPolicy.SUPPORTED_PLAYER)){
                    startedAt=SystemClock.elapsedRealtime()
                    if(com.amin.tvos.BuildConfig.DEBUG)android.util.Log.d("AminFarsiLand","switch-to=${FarsiLandPolicy.SUPPORTED_PLAYER}")
                    clickPlayer(FarsiLandPolicy.SUPPORTED_PLAYER)
                }
                "buffering" -> if(!startup.confirmed && !live && lowerStartupQuality(data))return@evaluateJavascript
                "player-error" -> recoverOrFail("پلیر سایت خطا داد؛ دوباره تلاش کن یا سرور دیگری را در سایت انتخاب کن.")
            }
            if(startup.confirmed && !stopped && !recovering && progress.stalled(
                    phase,data?.optDouble("time",-1.0)?:-1.0,data?.optBoolean("paused",true)?:true,SystemClock.elapsedRealtime())){
                recoverStalledQuality();return@evaluateJavascript
            }
            if(!startup.confirmed && !stopped && isPlayablePage(web.url.orEmpty()) &&
                SystemClock.elapsedRealtime()-startedAt>45_000)recoverOrFail("پخش در مهلت مقرر آماده نشد.")
        }
    }
    private fun clickPlayer(name:String){
        val label=JSONObject.quote(name)
        web.evaluateJavascript("(function(){var a=${FarsiLandScripts.alternatePlayerNodes}.find(function(e){return e.querySelector('p').textContent.trim()===$label && !e.classList.contains('nonex');});if(a)a.click();})()",null)
    }
    /**
     * Video data is there but no picture comes out: this device cannot decode that quality (or
     * the line is too slow for it). Take the next lower official quality after ten seconds, and
     * remember it while the app runs so the next title does not wait again.
     */
    private fun lowerStartupQuality(data:JSONObject?):Boolean {
        val now=SystemClock.elapsedRealtime()
        val current=data?.optString("quality").orEmpty()
        val noPicture=data!=null && !data.optBoolean("paused",true) && !data.optBoolean("seeking") &&
            data.optDouble("time",-1.0)==0.0 && (data.optInt("ready",-1)>=2 ||
                (data.optInt("ready",-1)==1 && data.optDouble("buffered",0.0)>=1.0))
        if(!noPicture || current.isBlank()){noPictureSince=0L;return false}
        if(noPictureSince==0L)noPictureSince=now
        if(now-noPictureSince < if(current in undecodable)1_500L else 10_000L)return false
        val array=data?.optJSONArray("qualities")
        val labels=(0 until (array?.length()?:0)).map{array!!.optString(it)}
        val lower=FarsiLandPolicy.lowerQuality(current,labels,triedQualities)?:return false
        if(data.optInt("ready")==1)undecodable.add(current)
        triedQualities.add(current);triedQualities.add(lower)
        noPictureSince=0L;startedAt=now;startup.reset();progress.reset()
        if(com.amin.tvos.BuildConfig.DEBUG)android.util.Log.d("AminFarsiLand","startup-lower-quality=$lower")
        web.evaluateJavascript(FarsiLandScripts.selectStartupQuality(lower),null)
        return true
    }
    /** One short backwards seek, then at most one official quality switch per attempt. */
    private fun recoverStalledQuality(){
        val message="تصویر جلو نمی‌رود؛ کیفیت یا اتصالِ پلیر سایت آماده نشد. دوباره تلاش کن."
        if(live || (stallRetryUsed && seekRetryUsed)){fail(message);return}
        recovering=true;inFlight=false
        val ticket=asyncGuard.beginRecovery()
        web.evaluateJavascript(FarsiLandScripts.stalledQualitySnapshot){encoded->
            if(!asyncGuard.currentRecovery(ticket) || stopped || isFinishing || isDestroyed)return@evaluateJavascript
            asyncGuard.finishRecovery(ticket);recovering=false
            val data=runCatching{JSONObject(org.json.JSONTokener(encoded).nextValue() as String)}.getOrNull()
            if(data?.optBoolean("accessGate")==true){
                stopped=true;handler.removeCallbacks(tick);loading.hide()
                android.widget.Toast.makeText(this,"سایت شرط دسترسی تبلیغاتی دارد؛ پخش بدون تبلیغ تأیید نشد.",android.widget.Toast.LENGTH_LONG).show()
                return@evaluateJavascript
            }
            if(data?.optBoolean("gate")!=false){fail(message);return@evaluateJavascript}
            if(data.optBoolean("userPaused")){progress.reset();return@evaluateJavascript}
            if(!seekRetryUsed && data.optBoolean("seeking") && data.optInt("ready",-1) in 0..1 && data.optDouble("time",-1.0)>=3.0){
                seekRetryUsed=true;progress.reset()
                if(com.amin.tvos.BuildConfig.DEBUG)android.util.Log.d("AminFarsiLand","stall-retry-backwards-seek")
                web.evaluateJavascript(FarsiLandScripts.retryStalledSeek,null)
                return@evaluateJavascript
            }
            if(stallRetryUsed){fail(message);return@evaluateJavascript}
            stallRetryUsed=true
            val array=data.optJSONArray("choices")
            val choices=(0 until (array?.length()?:0)).mapNotNull{array!!.optJSONObject(it)}
            val selected=choices.filter{it.optBoolean("selected")}
            if(selected.size!=1){fail(message);return@evaluateJavascript}
            val current=selected.single().optString("label")
            val available=choices.filterNot{it.optBoolean("selected")}
            val best=FarsiLandPolicy.qualityIndex(available.map{it.optString("label")})
            if(best==null){fail(message);return@evaluateJavascript}
            val label=available[best].optString("label")
            if(label !in setOf("480","720","1080")){fail(message);return@evaluateJavascript}
            triedQualities.add(current);triedQualities.add(label)
            startup.reset();progress.reset();playing=false;preparing=true
            startedAt=SystemClock.elapsedRealtime();flowStartedAt=startedAt
            loading.showPreparing(false,titleText=intent.getStringExtra("content_title").orEmpty())
            if(com.amin.tvos.BuildConfig.DEBUG)android.util.Log.d("AminFarsiLand","stall-fallback-quality=$label")
            web.evaluateJavascript(FarsiLandScripts.selectStalledQuality(label),null)
            handler.removeCallbacks(tick);handler.post(tick)
        }
        handler.postDelayed({if(asyncGuard.currentRecovery(ticket)&&recovering&&!stopped){
            asyncGuard.finishRecovery(ticket);recovering=false;fail(message)
        }},3500L)
    }
    private fun recoverOrFail(message:String){
        if(recovering)return
        if(live || startup.confirmed || SystemClock.elapsedRealtime()-flowStartedAt>=120_000){fail(message);return}
        recovering=true
        inFlight=false
        val request=asyncGuard.beginRecovery()
        val nodes=FarsiLandScripts.playerQualityNodes
        val players=FarsiLandScripts.alternatePlayerNodes
        web.evaluateJavascript("JSON.stringify({gate:/Unlock more content|Take action to continue accessing/i.test(document.body?document.body.innerText:''),players:$players.map(function(a){return {label:a.querySelector('p').textContent.trim(),active:a.classList.contains('nonex')};}),labels:$nodes.map(${FarsiLandScripts.qualityLabel})})"){encoded ->
            if(!asyncGuard.currentRecovery(request) || stopped || isFinishing || isDestroyed)return@evaluateJavascript
            asyncGuard.finishRecovery(request)
            recovering=false
            val data=runCatching {JSONObject(org.json.JSONTokener(encoded).nextValue() as String)}.getOrNull()
            if(data?.optBoolean("gate")==true){
                stopped=true;handler.removeCallbacks(tick);loading.hide()
                android.widget.Toast.makeText(this,"سایت شرط دسترسی تبلیغاتی دارد؛ پخش بدون تبلیغ تأیید نشد.",android.widget.Toast.LENGTH_LONG).show()
                return@evaluateJavascript
            }
            val playerArray=data?.optJSONArray("players")
            val choices=(0 until (playerArray?.length()?:0)).mapNotNull { playerArray!!.optJSONObject(it) }
            choices.filter {it.optBoolean("active")}.forEach {triedPlayers.add(it.optString("label"))}
            val alternative=FarsiLandPolicy.alternatePlayer(
                choices.filterNot {it.optBoolean("active")}.map {it.optString("label")},triedPlayers)
            if(alternative!=null){
                triedPlayers.add(alternative);startedAt=SystemClock.elapsedRealtime()
                if(com.amin.tvos.BuildConfig.DEBUG)android.util.Log.d("AminFarsiLand","fallback-player=$alternative")
                clickPlayer(alternative)
                handler.removeCallbacks(tick);handler.post(tick)
                return@evaluateJavascript
            }
            val array=data?.optJSONArray("labels")
            val labels=(0 until (array?.length()?:0)).map {array!!.optString(it)}
            val available=labels.indices.filter {labels[it] !in triedQualities}
            val choice=FarsiLandPolicy.qualityIndex(available.map {labels[it]})
            if(choice==null){if(!retryOriginal())fail(message);return@evaluateJavascript}
            val index=available[choice];triedQualities.add(labels[index]);startedAt=SystemClock.elapsedRealtime()
            if(com.amin.tvos.BuildConfig.DEBUG)android.util.Log.d("AminFarsiLand","fallback-quality=${labels[index]}")
            web.evaluateJavascript("(function(){var a=$nodes;if(a[$index])a[$index].click();})()",null)
            handler.removeCallbacks(tick);handler.post(tick)
        }
        handler.postDelayed({if(asyncGuard.currentRecovery(request) && recovering && !stopped){
            asyncGuard.finishRecovery(request);recovering=false;fail(message)
        }},3500L)
    }
    private fun fail(message:String){
        asyncGuard.invalidate();recovering=false;inFlight=false
        stopped=true;playing=false;handler.removeCallbacks(tick);loading.hide()
        web.evaluateJavascript(FarsiLandScripts.suspendPlayback,null)
        error.show("پخش آماده نشد",message);error.bringToFront()
    }
    private fun hideBars(){WindowInsetsControllerCompat(window,window.decorView).apply {
        hide(WindowInsetsCompat.Type.systemBars());systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }}
    private fun closeCustom(){custom?.let {root.removeView(it)};custom=null;customCallback?.onCustomViewHidden();customCallback=null}
    @SuppressLint("RestrictedApi") // Same ComponentActivity key-dispatch contract as Main/Browser.
    override fun dispatchKeyEvent(event:KeyEvent):Boolean {
        // WebView/HTML focus may move while the provider swaps its player. The TV
        // transport key belongs to the visible player, not a particular DOM focus target.
        if(!stopped && ::error.isInitialized && error.visibility!=View.VISIBLE && handlePlaybackKey(event))return true
        return super.dispatchKeyEvent(event)
    }
    private fun handlePlaybackKey(event:KeyEvent):Boolean {
        if(event.keyCode in setOf(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_NUMPAD_ENTER) && playing){
            if(event.action==KeyEvent.ACTION_UP)web.evaluateJavascript(FarsiLandScripts.togglePlayback,null)
            return true
        }
        return false
    }
    override fun onPause(){
        savePlace(leaving=true)
        resolutionJob?.cancel();resolutionEpoch++
        progress.reset()
        asyncGuard.invalidate()
        stopped=true;recovering=false;inFlight=false;handler.removeCallbacksAndMessages(null)
        children.toList().forEach {it.destroy()};children.clear()
        if(::web.isInitialized){web.evaluateJavascript(FarsiLandScripts.suspendPlayback,null);web.onPause()}
        super.onPause()
    }
    override fun onResume(){super.onResume();progress.reset();if(::web.isInitialized){web.onResume();web.evaluateJavascript(FarsiLandScripts.resumeObservation,null);stopped=false;startedAt=SystemClock.elapsedRealtime();if(!playing)flowStartedAt=startedAt;handler.removeCallbacks(tick);if(resolving){if(resolutionJob?.isActive!=true)begin(seed)}else handler.post(tick)}}
    override fun onDestroy(){resolutionJob?.cancel();resolutionEpoch++;asyncGuard.invalidate();stopped=true;handler.removeCallbacksAndMessages(null);closeCustom()
        children.toList().forEach {it.destroy()};children.clear()
        if(::web.isInitialized){web.stopLoading();root.removeView(web);web.destroy()};super.onDestroy()}
}
