package com.amin.tvos.browser

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.amin.tvos.R
import com.amin.tvos.ui.livetv.LiveGuideStyle
import kotlin.math.roundToInt

/** One full-size player surface, with a guide at the left and a scaled monitor at the right. */
internal class LivePreviewFrame(
    context: Context,
    private val playerSurface: FrameLayout,
    private val guide: View,
    private val restoreGuideFocus: () -> Unit
) : FrameLayout(context) {
    var expanded: Boolean = false
        private set
    private var hasStation = false
    private var playing = false

    private val uiFont = ResourcesCompat.getFont(context, R.font.vazirmatn_regular)
    private val strongFont = ResourcesCompat.getFont(context, R.font.vazirmatn_semibold)

    private val heading = TextView(context).apply {
        text = "پیش‌نمایش"
        setTextColor(LiveGuideStyle.Primary)
        textSize = 26f
        typeface = strongFont ?: Typeface.DEFAULT_BOLD
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        setPadding(dp(124), 0, 0, 0)
    }

    private val status = TextView(context).apply {
        text = "راهنمای پخش"
        setTextColor(LiveGuideStyle.Secondary)
        textSize = 14f
        typeface = uiFont ?: Typeface.DEFAULT
        gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL
        maxLines = 1
    }

    private val railDivider = View(context).apply { setBackgroundColor(LiveGuideStyle.Divider) }

    private val emptyMonitor = TextView(context).apply {
        text = "یک شبکه انتخاب کنید"
        setTextColor(LiveGuideStyle.Secondary)
        textSize = 18f
        typeface = uiFont ?: Typeface.DEFAULT
        gravity = Gravity.CENTER
        setPadding(dp(20), 0, dp(20), 0)
        background = GradientDrawable().apply {
            setColor(LiveGuideStyle.Rail)
            cornerRadius = dp(3).toFloat()
            setStroke(dp(1), LiveGuideStyle.Divider)
        }
    }
    private val emptyIcon = View(context).apply {
        background = context.getDrawable(R.drawable.ic_live_monitor)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private val monitorClickArea = View(context).apply {
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = GONE
        setOnClickListener { expand() }
    }

    private val expandButton = Button(context).apply {
        text = "تمام‌صفحه"
        setTextColor(LiveGuideStyle.Primary)
        textSize = 16f
        typeface = strongFont ?: Typeface.DEFAULT_BOLD
        isAllCaps = false
        isFocusable = true
        isFocusableInTouchMode = true
        minWidth = dp(148)
        layoutDirection = LAYOUT_DIRECTION_RTL
        setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_live_expand, 0, 0, 0)
        compoundDrawablePadding = dp(8)
        setPadding(dp(14), 0, dp(14), 0)
        val states = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), buttonShape(LiveGuideStyle.Focused, true))
            addState(intArrayOf(android.R.attr.state_hovered), buttonShape(LiveGuideStyle.Selected, false))
            addState(intArrayOf(), buttonShape(LiveGuideStyle.Surface, false))
        }
        background = RippleDrawable(ColorStateList.valueOf(0x30FFFFFF), states, null)
        visibility = GONE
        setOnClickListener { expand() }
        setOnKeyListener { _, key, event ->
            if (key == KeyEvent.KEYCODE_DPAD_LEFT && event.action == KeyEvent.ACTION_DOWN) {
                focusGuide()
                true
            } else false
        }
    }

    init {
        // The guide is RTL internally, but its physical location is always left.
        layoutDirection = LAYOUT_DIRECTION_LTR
        setBackgroundColor(LiveGuideStyle.Background)
        playerSurface.visibility = INVISIBLE
        addView(playerSurface, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(guide, LayoutParams(1, LayoutParams.MATCH_PARENT, Gravity.LEFT))
        addView(railDivider, LayoutParams(dp(1), LayoutParams.MATCH_PARENT, Gravity.LEFT))
        addView(heading, LayoutParams(1, dp(48), Gravity.TOP or Gravity.LEFT))
        addView(status, LayoutParams(dp(120), dp(48), Gravity.TOP or Gravity.LEFT))
        addView(emptyMonitor, LayoutParams(1, 1, Gravity.TOP or Gravity.LEFT))
        addView(emptyIcon, LayoutParams(dp(36), dp(36), Gravity.TOP or Gravity.LEFT))
        addView(monitorClickArea, LayoutParams(1, 1, Gravity.TOP or Gravity.LEFT))
        addView(expandButton, LayoutParams(LayoutParams.WRAP_CONTENT, dp(48), Gravity.TOP or Gravity.LEFT))
    }

    fun tune(name: String) {
        hasStation = true
        heading.text = name
        status.text = "پیش‌نمایش"
        status.setTextColor(LiveGuideStyle.Secondary)
        playing = false
        updateVisibility()
    }

    fun markPlaying() {
        playing = true
        status.text = "در حال پخش"
        status.setTextColor(LiveGuideStyle.Accent)
        updateVisibility()
    }

    fun markInterrupted() {
        playing = false
        status.text = "پخش آماده نیست"
        status.setTextColor(LiveGuideStyle.Secondary)
        updateVisibility()
    }

    fun focusMonitor(): Boolean = hasStation && !expanded && expandButton.requestFocusFromTouch()

    fun expand(): Boolean {
        if (!hasStation || expanded) return false
        expanded = true
        updateVisibility()
        updatePresentation()
        playerSurface.requestFocus()
        return true
    }

    fun shrink() {
        if (!expanded) return
        expanded = false
        updateVisibility()
        updatePresentation()
        focusGuide()
    }

    fun focusGuide() {
        playerSurface.clearFocus()
        guide.requestFocusFromTouch()
        post { restoreGuideFocus() }
    }

    private fun updateVisibility() {
        guide.visibility = if (expanded) INVISIBLE else VISIBLE
        railDivider.visibility = if (expanded) GONE else VISIBLE
        heading.visibility = if (expanded) GONE else VISIBLE
        status.visibility = if (expanded) GONE else VISIBLE
        playerSurface.visibility = if (hasStation) VISIBLE else INVISIBLE
        emptyMonitor.visibility = if (!hasStation) VISIBLE else GONE
        emptyIcon.visibility = emptyMonitor.visibility
        expandButton.visibility = if (hasStation && !expanded) VISIBLE else GONE
        monitorClickArea.visibility = if (playing && !expanded) VISIBLE else GONE
        // Preview keeps DPAD in the guide or the separate fullscreen button;
        // ordinary pointer input can still retry using the provider overlay.
        playerSurface.descendantFocusability = if (expanded) FOCUS_AFTER_DESCENDANTS else FOCUS_BLOCK_DESCENDANTS
        playerSurface.isFocusable = expanded
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        post { updatePresentation() }
    }

    private fun updatePresentation() {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val leftWidth = (w * 0.36f).roundToInt()
        val rightWidth = w - leftWidth
        val centerX = leftWidth + rightWidth / 2f
        val scale = minOf((rightWidth - dp(48)).toFloat() / w, (h - dp(176)).toFloat() / h).coerceIn(0.1f, 0.64f)
        val monitorWidth = (w * scale).roundToInt()
        val monitorHeight = (h * scale).roundToInt()
        val monitorLeft = (centerX - monitorWidth / 2f).roundToInt()
        val monitorTop = (h - monitorHeight) / 2
        // Chromium sees the same viewport and keeps the existing video texture.
        playerSurface.scaleX = if (expanded) 1f else scale
        playerSurface.scaleY = if (expanded) 1f else scale
        playerSurface.translationX = if (expanded) 0f else centerX - w / 2f
        updateBounds(guide, leftWidth, LayoutParams.MATCH_PARENT, 0, 0)
        updateBounds(railDivider, dp(1), LayoutParams.MATCH_PARENT, leftWidth - dp(1), 0)
        val headingTop = (monitorTop - dp(60)).coerceAtLeast(0)
        updateBounds(heading, monitorWidth, dp(48), monitorLeft, headingTop)
        updateBounds(status, dp(120), dp(48), monitorLeft, headingTop)
        updateBounds(emptyMonitor, monitorWidth, monitorHeight, monitorLeft, monitorTop)
        updateBounds(emptyIcon, dp(36), dp(36), (centerX - dp(18)).roundToInt(), h / 2 - dp(56))
        updateBounds(monitorClickArea, monitorWidth, monitorHeight, monitorLeft, monitorTop)
        updateBounds(expandButton, dp(148), dp(48), monitorLeft + monitorWidth - dp(148),
            (monitorTop + monitorHeight + dp(16)).coerceAtMost(h - dp(56)))
    }

    private fun updateBounds(view: View, w: Int, h: Int, left: Int, top: Int) {
        val p = view.layoutParams as LayoutParams
        if (p.width == w && p.height == h && p.leftMargin == left && p.topMargin == top) return
        p.width = w
        p.height = h
        p.leftMargin = left
        p.topMargin = top
        view.layoutParams = p
    }

    private fun buttonShape(fill: Int, focused: Boolean) = GradientDrawable().apply {
        cornerRadius = dp(6).toFloat()
        setColor(fill)
        setStroke(dp(if (focused) 2 else 1), if (focused) LiveGuideStyle.FocusRing else LiveGuideStyle.Divider)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
}
