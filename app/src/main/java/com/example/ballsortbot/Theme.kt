package com.example.ballsortbot

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView

object Sky {
    val BG = 0xFF060818.toInt()
    val BG_MID = 0xFF0C1130.toInt()
    val BG_LOW = 0xFF171046.toInt()
    val CARD = 0xE6131838.toInt()
    val CARD_HI = 0xFF1D2455.toInt()
    val STROKE = 0x33A8B4FF
    val STROKE_HI = 0x88FFD35A.toInt()
    val TEXT = 0xFFF3F5FF.toInt()
    val DIM = 0xFF9AA4DA.toInt()
    val GOLD = 0xFFFFD35A.toInt()
    val GOLD_DEEP = 0xFFFFA11F.toInt()
    val VIOLET = 0xFF8B6CFF.toInt()
    val VIOLET_DEEP = 0xFF5B3FD6.toInt()
    val CYAN = 0xFF4FD8FF.toInt()
    val BLUE = 0xFF3A6FD8.toInt()
    val MINT = 0xFF4BE3A0.toInt()
    val ROSE = 0xFFFF5C7A.toInt()
    val ROSE_DEEP = 0xFFC8325A.toInt()
    val INK = 0xFF2A1740.toInt()
}

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density
fun View.dp(v: Int): Int = context.dp(v)
fun View.dpf(v: Float): Float = context.dpf(v)

fun lin(w: Int, h: Int, weight: Float = 0f): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(w, h, weight)

fun LinearLayout.LayoutParams.margins(l: Int, t: Int, r: Int, b: Int): LinearLayout.LayoutParams {
    setMargins(l, t, r, b)
    return this
}

fun roundRect(color: Int, radius: Float, strokeColor: Int = 0, strokeW: Int = 0): GradientDrawable {
    val g = GradientDrawable()
    g.setColor(color)
    g.cornerRadius = radius
    if (strokeW > 0) g.setStroke(strokeW, strokeColor)
    return g
}

fun gradRect(
    c1: Int,
    c2: Int,
    radius: Float,
    strokeColor: Int = 0,
    strokeW: Int = 0,
    orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.TOP_BOTTOM
): GradientDrawable {
    val g = GradientDrawable(orientation, intArrayOf(c1, c2))
    g.cornerRadius = radius
    if (strokeW > 0) g.setStroke(strokeW, strokeColor)
    return g
}

fun Context.label(
    text: CharSequence,
    sizeSp: Float,
    color: Int = Sky.TEXT,
    style: String = "sans-serif"
): TextView {
    val t = TextView(this)
    t.text = text
    t.textSize = sizeSp
    t.setTextColor(color)
    t.typeface = Typeface.create(style, Typeface.NORMAL)
    t.includeFontPadding = false
    return t
}

fun Context.bigTitle(text: CharSequence, sizeSp: Float = 26f): TextView =
    label(text, sizeSp, Sky.TEXT, "sans-serif-black")

fun Context.heading(text: CharSequence): TextView =
    label(text, 16f, Sky.TEXT, "sans-serif-medium")

fun Context.body(text: CharSequence, color: Int = Sky.DIM): TextView {
    val t = label(text, 13.5f, color)
    t.setLineSpacing(0f, 1.18f)
    return t
}

fun Context.card(): LinearLayout {
    val c = LinearLayout(this)
    c.orientation = LinearLayout.VERTICAL
    c.setPadding(dp(18), dp(16), dp(18), dp(16))
    c.background = roundRect(Sky.CARD, dpf(22f), Sky.STROKE, dp(1))
    return c
}

fun Context.pill(
    text: String,
    c1: Int,
    c2: Int,
    textColor: Int = Color.WHITE,
    sizeSp: Float = 15f,
    onClick: () -> Unit
): TextView {
    val t = label(text, sizeSp, textColor, "sans-serif-black")
    t.gravity = Gravity.CENTER
    t.letterSpacing = 0.06f
    t.setPadding(dp(20), dp(14), dp(20), dp(14))
    t.background = gradRect(c1, c2, dpf(40f), 0x44FFFFFF, dp(1))
    t.bounceClick(onClick)
    return t
}

fun Context.ghostPill(text: String, onClick: () -> Unit): TextView {
    val t = label(text, 13.5f, Sky.GOLD, "sans-serif-medium")
    t.gravity = Gravity.CENTER
    t.setPadding(dp(16), dp(11), dp(16), dp(11))
    t.background = roundRect(0x14FFD35A, dpf(40f), 0x66FFD35A, dp(1))
    t.bounceClick(onClick)
    return t
}

fun View.bounceClick(onClick: () -> Unit) {
    isClickable = true
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                v.animate().cancel()
                v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90).start()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.animate().cancel()
                v.animate().scaleX(1f).scaleY(1f).setDuration(260)
                    .setInterpolator(OvershootInterpolator(3.2f)).start()
                val inside = e.x >= 0f && e.x <= v.width && e.y >= 0f && e.y <= v.height
                if (e.actionMasked == MotionEvent.ACTION_UP && inside) {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                    onClick()
                }
            }
        }
        true
    }
}

fun View.popIn(delay: Long = 0L, rise: Int = 22) {
    alpha = 0f
    translationY = dp(rise).toFloat()
    animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(420)
        .setInterpolator(DecelerateInterpolator(2f)).start()
}

fun ViewGroup.staggerIn(startDelay: Long = 0L, step: Long = 70L) {
    for (i in 0 until childCount) getChildAt(i).popIn(startDelay + i * step)
}

fun View.pulse() {
    animate().cancel()
    scaleX = 0.9f
    scaleY = 0.9f
    animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(OvershootInterpolator(3f)).start()
}
