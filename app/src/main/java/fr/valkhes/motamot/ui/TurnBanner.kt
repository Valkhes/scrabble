package fr.valkhes.motamot.ui

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.TextView

/**
 * Large message that pops up over the board for a moment ("À vous de jouer !"), then fades away.
 * It never takes touches, so the game stays usable underneath.
 */
class TurnBanner(context: Context) : TextView(context) {

    private val hide = Runnable {
        animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(FADE_OUT_MS)
            .withEndAction { visibility = View.GONE }
            .start()
    }

    init {
        visibility = View.GONE
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        // Big enough to be read at a glance from arm's length.
        val isTablet = context.resources.configuration.smallestScreenWidthDp >= 600
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isTablet) 56f else 32f)
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        val padH = Widgets.dp(context, if (isTablet) 56f else 28f)
        val padV = Widgets.dp(context, if (isTablet) 32f else 20f)
        setPadding(padH, padV, padH, padV)
        isClickable = false
        isFocusable = false
        maxLines = 1
    }

    fun show(text: String, color: Int, holdMs: Long = DEFAULT_HOLD_MS) {
        removeCallbacks(hide)
        animate().cancel()
        this.text = text
        Widgets.setBackground(this, Widgets.rounded(context, color, Color.WHITE, radiusDp = 32f))
        alpha = 0f
        scaleX = 0.6f
        scaleY = 0.6f
        visibility = View.VISIBLE
        animate().alpha(1f).scaleX(1f).scaleY(1f)
            .setDuration(POP_IN_MS)
            .setInterpolator(OvershootInterpolator())
            .start()
        postDelayed(hide, POP_IN_MS + holdMs)
    }

    private companion object {
        const val POP_IN_MS = 350L
        const val FADE_OUT_MS = 300L
        const val DEFAULT_HOLD_MS = 1400L
    }
}
