package fr.valkhes.motamot.ui

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.TextView

/** Visual styles of buttons: large, high contrast, clearly separated. */
enum class ButtonStyle(val background: Int, val pressed: Int, val text: Int) {
    PRIMARY(Color.parseColor("#2E7D32"), Color.parseColor("#1B5E20"), Color.WHITE),
    NORMAL(Color.parseColor("#FFFFFF"), Color.parseColor("#CFD8DC"), Color.parseColor("#263238")),
    ACCENT(Color.parseColor("#FFE082"), Color.parseColor("#FFCA28"), Color.parseColor("#3E2723")),
    SELECTED(Color.parseColor("#F57C00"), Color.parseColor("#E65100"), Color.WHITE),
}

/** Small helpers to build the screen in code with consistent, senior-friendly sizes. */
object Widgets {
    const val TEXT_NORMAL_SP = 19f
    const val TEXT_LARGE_SP = 23f
    const val TEXT_SMALL_SP = 16f
    private val DISABLED_BACKGROUND = Color.parseColor("#E0E0E0")
    private val DISABLED_TEXT = Color.parseColor("#9E9E9E")
    private val BORDER = Color.parseColor("#78909C")

    fun dp(context: Context, value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics).toInt()

    fun button(
        context: Context,
        text: String,
        style: ButtonStyle = ButtonStyle.NORMAL,
        textSizeSp: Float = TEXT_NORMAL_SP,
        onClick: () -> Unit,
    ): Button = Button(context).apply {
        this.text = text
        isAllCaps = false
        setTypeface(typeface, Typeface.BOLD)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
        minHeight = dp(context, 56f)
        minimumHeight = dp(context, 56f)
        val padH = dp(context, 10f)
        val padV = dp(context, 6f)
        setPadding(padH, padV, padH, padV)
        gravity = Gravity.CENTER
        applyStyle(this, style)
        setOnClickListener { onClick() }
    }

    fun applyStyle(button: Button, style: ButtonStyle) {
        val context = button.context
        val states = StateListDrawable()
        states.addState(intArrayOf(-android.R.attr.state_enabled), rounded(context, DISABLED_BACKGROUND))
        states.addState(intArrayOf(android.R.attr.state_pressed), rounded(context, style.pressed))
        states.addState(intArrayOf(), rounded(context, style.background))
        setBackground(button, states)
        button.setTextColor(
            ColorStateList(
                arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                intArrayOf(DISABLED_TEXT, style.text),
            )
        )
    }

    fun text(context: Context, sizeSp: Float = TEXT_NORMAL_SP, bold: Boolean = false, color: Int = Color.parseColor("#212121")): TextView =
        TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    fun rounded(context: Context, color: Int, strokeColor: Int = BORDER, radiusDp: Float = 12f): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(context, radiusDp).toFloat()
            setStroke(dp(context, 1.5f), strokeColor)
        }

    fun setBackground(view: android.view.View, drawable: Drawable) {
        view.background = drawable
    }

    /** Light dialog theme matching the Android version. */
    fun dialog(context: Context): AlertDialog.Builder {
        val theme = if (Build.VERSION.SDK_INT >= 21) {
            android.R.style.Theme_Material_Light_Dialog_Alert
        } else {
            @Suppress("DEPRECATION")
            AlertDialog.THEME_HOLO_LIGHT
        }
        return AlertDialog.Builder(context, theme)
    }
}
