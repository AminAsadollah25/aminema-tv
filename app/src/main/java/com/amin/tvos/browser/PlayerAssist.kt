package com.amin.tvos.browser

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.TextView
import kotlin.math.ceil

/**
 * A remote-sized shortcut for buttons the provider's own player already shows.
 *
 * Nothing here guesses: the chip appears only while the site's own "skip intro" or "next
 * episode" control is on the page, and pressing OK presses that same control.
 *
 * Next episode counts down on the video's own clock and presses the site's button
 * [AUTO_NEXT_LEFT_SECONDS] before the end. Pausing stops the countdown; seeking back resets
 * it. It fires at most once per episode, so a site that also advances by itself at the very
 * end (FilmRooz) is never asked twice. Skip intro is never pressed automatically.
 */
object PlayerAssist {

    const val AUTO_NEXT_LEFT_SECONDS = 15.0

    /** The chip must have been on screen this long before it may advance by itself. */
    const val MIN_VISIBLE_BEFORE_AUTO_MS = 3_000L

    enum class Action { SKIP_INTRO, NEXT_EPISODE }

    data class Config(
        val skipSelector: String?,
        val nextSelector: String?,
        /** Show "next" only this close to the end; null = whenever the site shows its button. */
        val nextWithinLastSeconds: Int?,
        /**
         * The site's own next-episode card, made invisible so the viewer sees one button (ours,
         * with the countdown). It keeps its size and stays clickable for [clickScript].
         */
        val hideSiteNext: String? = null
    )

    data class Probe(
        val skip: Boolean,
        val next: Boolean,
        /** Seconds left in the video, or -1 when unknown. */
        val left: Double,
        val playing: Boolean,
        val duration: Double
    )

    private val configs = mapOf(
        // ParsiFlix renders both only when relevant: skip while the episode's own
        // `skipToTime` has not passed, next during the closing minute.
        "parsiflix" to Config(
            skipSelector = "[class*=\"skipIntroButton\"]",
            nextSelector = "[class*=\"nextEpisodeButton\"]",
            nextWithinLastSeconds = null,
            hideSiteNext = "[class*=\"nextEpisodeOverlay\"],[class*=\"nextEpisodeButton\"]"
        ),
        // FilmRooz keeps its "قسمت بعدی" button in the JW control bar all the time and opens
        // the next episode itself when one ends. It has no skip-intro control.
        "filmrooz" to Config(
            skipSelector = null,
            nextSelector = ".jw-icon[aria-label=\"قسمت بعدی\"]",
            nextWithinLastSeconds = 45
        ),
        // Only the watch overlay; the library also contains links labelled "قسمت بعدی".
        "mymoviz" to Config(
            skipSelector = null,
            nextSelector = "button.mv-watch__nextep:enabled:not([aria-disabled=true])",
            nextWithinLastSeconds = 45
        )
    )

    fun config(serviceId: String?): Config? = serviceId?.let(configs::get)

    /** One short probe while playing. Reads only presence, time and play state. */
    fun probeScript(config: Config): String = """
        (function(){
          function shown(sel){
            if(!sel) return false;
            var e=document.querySelector(sel);
            if(!e) return false;
            var r=e.getBoundingClientRect();
            return r.width>0 && r.height>0;
          }
          var hide=${config.hideSiteNext.js()};
          if(hide && !document.getElementById('aminema-assist-style')){
            var st=document.createElement('style');
            st.id='aminema-assist-style';
            st.textContent=hide+'{opacity:0 !important;pointer-events:none !important;}';
            (document.head||document.documentElement).appendChild(st);
          }
          var v=document.querySelector('video');
          var ok=v && isFinite(v.duration) && v.duration>0;
          var left=ok ? Math.max(0, v.duration - v.currentTime) : -1;
          return (shown(${config.skipSelector.js()})?'1':'0')+'|'+
            (shown(${config.nextSelector.js()})?'1':'0')+'|'+left+'|'+
            ((v && !v.paused && !v.ended)?'1':'0')+'|'+(ok ? v.duration : -1);
        })();
    """.trimIndent()

    fun clickScript(config: Config, action: Action): String {
        val selector = when (action) {
            Action.SKIP_INTRO -> config.skipSelector
            Action.NEXT_EPISODE -> config.nextSelector
        } ?: return "false"
        return "(function(){var e=document.querySelector(${selector.js()});" +
            "if(!e) return false; e.click(); return true;})();"
    }

    /** Parses the probe answer as evaluateJavascript hands it back (JSON-quoted). */
    fun parse(answer: String?): Probe? {
        val parts = answer?.trim()?.removeSurrounding("\"")?.split('|') ?: return null
        if (parts.size != 5) return null
        return Probe(
            skip = parts[0] == "1",
            next = parts[1] == "1",
            left = parts[2].toDoubleOrNull() ?: return null,
            playing = parts[3] == "1",
            duration = parts[4].toDoubleOrNull() ?: return null
        )
    }

    /** Which chip to show, or null for none. */
    fun decide(config: Config, probe: Probe?): Action? {
        probe ?: return null
        if (probe.skip) return Action.SKIP_INTRO
        if (!probe.next) return null
        val window = config.nextWithinLastSeconds ?: return Action.NEXT_EPISODE
        return if (probe.left in 0.0..window.toDouble()) Action.NEXT_EPISODE else null
    }

    /** Whole seconds until the automatic press, or null when the length is unknown. */
    fun secondsUntilAuto(probe: Probe): Int? =
        if (probe.left < 0) null
        else ceil(probe.left - AUTO_NEXT_LEFT_SECONDS).toInt().coerceAtLeast(0)

    fun shouldAutoAdvance(probe: Probe, visibleForMs: Long, alreadyFired: Boolean): Boolean =
        !alreadyFired && probe.next && probe.playing &&
            probe.left in 0.0..AUTO_NEXT_LEFT_SECONDS &&
            visibleForMs >= MIN_VISIBLE_BEFORE_AUTO_MS

    /** Share of the countdown done since the chip appeared, 0..1, for the fill bar. */
    fun progress(startLeft: Double, left: Double): Float {
        val span = startLeft - AUTO_NEXT_LEFT_SECONDS
        if (span <= 0.0 || left < 0) return 1f
        return (1.0 - (left - AUTO_NEXT_LEFT_SECONDS) / span).toFloat().coerceIn(0f, 1f)
    }

    // Only assist after a verified transition, never replay the old closing credits.
    fun needsStart(previous: String, url: String?, probe: Probe): Boolean =
        !probe.playing && probe.duration > 0 && probe.left > 60 &&
            episodeKey(url, probe) != previous

    fun startScript() = """
        (function(){
          var v=document.querySelector('.jwplayer video');
          if(!v || !v.paused || v.ended || v.error || document.hidden ||
             !isFinite(v.duration) || v.duration-v.currentTime<=60) return;
          var root=v.closest('.jwplayer');
          var p=typeof jwplayer==='function' && jwplayer(root.id);
          if(p && p.getState && ['paused','idle'].indexOf(p.getState())>=0) p.play(true);
        })();
    """.trimIndent()

    /** Identifies one episode so the automatic press happens once for it. */
    fun episodeKey(url: String?, probe: Probe): String =
        "${url.orEmpty()}|${probe.duration.toLong()}"

    fun label(action: Action, seconds: Int?): String = when (action) {
        Action.SKIP_INTRO -> "رد کردن تیتراژ"
        Action.NEXT_EPISODE ->
            if (seconds == null) "تماشای قسمت بعدی" else "تماشای قسمت بعدی  ${persianDigits(seconds)}"
    }

    private fun persianDigits(n: Int): String =
        n.toString().map { if (it in '0'..'9') '۰' + (it - '0') else it }.joinToString("")

    private fun String?.js(): String =
        if (this == null) "null"
        else "'" + replace("\\", "\\\\").replace("'", "\\'") + "'"
}

/**
 * The pill bottom-right of the player, with a red fill that grows as the countdown runs.
 * Not focusable: OK is routed by the activity.
 */
internal class PlayerAssistChip(context: Context) : TextView(context) {
    var action: PlayerAssist.Action? = null
        private set

    private val fill: ClipDrawable

    init {
        val dp = context.resources.displayMetrics.density
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        gravity = Gravity.CENTER
        minWidth = (220 * dp).toInt()
        setPadding((28 * dp).toInt(), (14 * dp).toInt(), (28 * dp).toInt(), (14 * dp).toInt())
        val radius = 40 * dp
        val base = GradientDrawable().apply {
            cornerRadius = radius
            setColor(Color.parseColor("#E6141824"))
            setStroke((2 * dp).toInt(), Color.parseColor("#E50914"))
        }
        // Fills from the right, the reading start in Persian.
        fill = ClipDrawable(
            GradientDrawable().apply {
                cornerRadius = radius
                setColor(Color.parseColor("#B3E50914"))
            },
            Gravity.RIGHT,
            ClipDrawable.HORIZONTAL
        )
        background = LayerDrawable(arrayOf(base, fill))
        textDirection = TEXT_DIRECTION_RTL
        isFocusable = false
        // Clickable so a mouse click is consumed here instead of reaching the page.
        isClickable = true
        visibility = GONE
        elevation = 12 * dp
    }

    fun show(next: PlayerAssist.Action, seconds: Int?, progress: Float) {
        action = next
        text = PlayerAssist.label(next, seconds)
        fill.level = if (next == PlayerAssist.Action.NEXT_EPISODE) (progress * 10_000).toInt() else 0
        visibility = VISIBLE
    }

    fun hide() {
        action = null
        visibility = GONE
    }
}
