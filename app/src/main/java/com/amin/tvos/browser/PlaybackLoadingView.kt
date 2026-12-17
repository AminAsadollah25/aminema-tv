package com.amin.tvos.browser

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.amin.tvos.R
import com.amin.tvos.ui.components.posterRequest
import coil.imageLoader

/**
 * Covers the unavoidable website detail-page bootstrap while Aminema follows
 * the site's own normal Continue/Play action. It never reads media requests.
 *
 * The popcorn mascot with its lines always sits in the lower right corner. The title's
 * landscape picture fades in behind it as soon as it loads and drifts slowly (a held zoom
 * that pans and breathes). If the wide picture fails, the poster is tried; with no picture
 * at all the dark backdrop stays, but the layout is the same, so the old centred card
 * never shows (it used to until the picture arrived, and for good when it did not).
 */
class PlaybackLoadingView(context: Context) : FrameLayout(context) {
    private var shownArtUrl = ""
    private var drift: ValueAnimator? = null

    private val artwork = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        visibility = View.GONE
    }

    // Bottom and right-hand shade so the corner text stays readable on any picture.
    private val scrim = View(context).apply {
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.argb(40, 0, 0, 0), Color.argb(70, 0, 0, 0), Color.argb(235, 0, 0, 0))
        )
        visibility = View.GONE
    }
    private val sideScrim = View(context).apply {
        background = GradientDrawable(
            GradientDrawable.Orientation.RIGHT_LEFT,
            intArrayOf(Color.argb(150, 0, 0, 0), Color.TRANSPARENT)
        )
        visibility = View.GONE
    }

    private val mascot = ImageView(context).apply {
        setImageResource(R.drawable.aminema_loading_popcorn)
        scaleType = ImageView.ScaleType.CENTER_CROP
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, view.width * 0.22f)
            }
        }
    }

    private val title = TextView(context).apply {
        text = "در حال آماده‌سازی پخش…"
        setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
        setShadowLayer(12f, 0f, 2f, Color.argb(170, 0, 0, 0))
    }

    private val subtitle = TextView(context).apply {
        text = "چند لحظه تا شروع فیلم؛ خوش بگذره!"
        setTextColor(Color.parseColor("#C9C9D2"))
        setShadowLayer(10f, 0f, 2f, Color.argb(170, 0, 0, 0))
    }

    private val spinner = ProgressBar(context).apply {
        isIndeterminate = true
        indeterminateTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#E50914"))
    }
    private val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val panel = LinearLayout(context)

    init {
        visibility = View.GONE
        isClickable = true
        isFocusable = false
        background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.parseColor("#17080D"),
                Color.parseColor("#08080C"),
                Color.BLACK
            )
        )
        // Artwork already present in the native catalog or the title page; never a media URL.
        addView(artwork, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(scrim, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(sideScrim, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        texts.addView(title)
        texts.addView(subtitle)
        panel.addView(mascot)
        panel.addView(texts)
        panel.addView(spinner)
        addView(panel)
        layoutPanel(corner = true)
    }

    /** Corner layout over artwork; the original centred card when there is nothing to show. */
    private fun layoutPanel(corner: Boolean) {
        // Persian reads from the right: mascot on the right, lines beside it, spinner last.
        panel.layoutDirection = View.LAYOUT_DIRECTION_RTL
        panel.orientation = if (corner) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        panel.gravity = if (corner) Gravity.CENTER_VERTICAL else Gravity.CENTER
        texts.gravity = if (corner) Gravity.RIGHT else Gravity.CENTER_HORIZONTAL
        title.gravity = if (corner) Gravity.RIGHT else Gravity.CENTER
        subtitle.gravity = title.gravity
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (corner) 24f else 30f)
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (corner) 15f else 18f)
        subtitle.setPadding(0, dp(if (corner) 6 else 10), 0, 0)
        // A long title wraps beside the mascot instead of running across the picture.
        title.maxWidth = if (corner) (resources.displayMetrics.widthPixels * 0.5f).toInt() else Int.MAX_VALUE
        title.maxLines = if (corner) 2 else 3
        val mascotSize = dp(if (corner) 92 else 190)
        mascot.layoutParams = LinearLayout.LayoutParams(mascotSize, mascotSize).apply {
            gravity = Gravity.CENTER
            if (corner) marginEnd = dp(20) else bottomMargin = dp(20)
        }
        texts.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.CENTER }
        val spin = dp(if (corner) 26 else 48)
        spinner.layoutParams = LinearLayout.LayoutParams(spin, spin).apply {
            gravity = Gravity.CENTER
            if (corner) marginStart = dp(26) else topMargin = dp(26)
        }
        panel.layoutParams = if (corner) {
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.RIGHT)
                .apply { setMargins(dp(64), 0, dp(64), dp(56)) }
        } else {
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER)
        }
        val shade = if (corner) View.VISIBLE else View.GONE
        scrim.visibility = shade
        sideScrim.visibility = shade
    }

    fun showPreparing(
        isContinue: Boolean,
        episodeLabel: String? = null,
        titleText: String = "",
        backdropUrl: String = "",
        posterUrl: String = "",
        pageUrl: String = ""
    ) {
        showArtwork(backdropUrl.ifBlank { posterUrl }, pageUrl, fallbackUrl = posterUrl)
        title.text = if (!episodeLabel.isNullOrBlank()) {
            if (titleText.isNotBlank()) "«$titleText» · $episodeLabel"
            else "در حال آماده‌سازی $episodeLabel…"
        } else if (titleText.isNotBlank()) {
            "در حال آماده‌سازی «$titleText»…"
        } else if (isContinue) {
            "در حال آماده‌سازی ادامهٔ تماشا…"
        } else {
            "چراغ‌ها خاموش، پاپ‌کورن آماده…"
        }
        subtitle.text = if (!episodeLabel.isNullOrBlank()) {
            "انتخابت ثبت شد؛ داریم همون قسمت رو آماده می‌کنیم."
        } else if (isContinue) {
            "داریم فیلمت رو از همون‌جایی که جا گذاشتی میاریم؛ خوش بگذره!"
        } else {
            "چند لحظه تا شروع فیلم؛ خوش بگذره!"
        }
        animate().cancel()
        alpha = 1f
        visibility = View.VISIBLE
        bringToFront()
        startDrift()
    }

    /** Swaps in a better landscape picture found after the screen opened (FilmRooz's still). */
    fun showLandscape(url: String, pageUrl: String) {
        if (visibility == View.VISIBLE && url.isNotBlank()) showArtwork(url, pageUrl)
    }

    private fun showArtwork(artUrl: String, pageUrl: String, fallbackUrl: String = "") {
        if (artUrl.isBlank() || artUrl == shownArtUrl) return
        shownArtUrl = artUrl
        context.imageLoader.enqueue(
            posterRequest(context, artUrl, pageUrl.ifBlank { artUrl })
                .size(1600, 900)
                .target(
                    onSuccess = { drawable ->
                        if (artUrl != shownArtUrl) return@target
                        val first = artwork.visibility != View.VISIBLE
                        artwork.setImageDrawable(drawable)
                        artwork.visibility = View.VISIBLE
                        artwork.alpha = 0f
                        artwork.animate().alpha(1f).setDuration(if (first) 700L else 450L).start()
                    },
                    onError = {
                        if (artUrl != shownArtUrl) return@target
                        if (fallbackUrl.isNotBlank() && fallbackUrl != artUrl) {
                            showArtwork(fallbackUrl, pageUrl)
                        }
                    }
                )
                .build()
        )
    }

    /**
     * A slow Ken Burns move: the picture stays zoomed past the frame, pans from one side to
     * the other and eases its zoom, then glides back. The system animation scale applies.
     */
    private fun startDrift() {
        if (drift?.isRunning == true) return
        drift = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 14_000L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                val scale = 1.18f - 0.08f * t
                artwork.scaleX = scale
                artwork.scaleY = scale
                artwork.translationX = width * (0.035f - 0.07f * t)
                artwork.translationY = height * (0.015f - 0.03f * t)
            }
            start()
        }
    }

    fun hide() {
        if (visibility != View.VISIBLE) return
        animate().cancel()
        animate().alpha(0f).setDuration(180L).withEndAction {
            visibility = View.GONE
            alpha = 1f
            drift?.cancel()
            drift = null
        }.start()
    }

    override fun onDetachedFromWindow() {
        drift?.cancel()
        drift = null
        super.onDetachedFromWindow()
    }

    val isShowing: Boolean
        get() = visibility == View.VISIBLE

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
