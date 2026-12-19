package com.example.ballsortbot

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView

class SpeechBubble(ctx: Context) : LinearLayout(ctx) {
    private val tv = TextView(ctx)
    private val handler = Handler(Looper.getMainLooper())
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val box = RectF()
    private var full = ""
    private var shown = 0
    private var gen = 0
    private var doneCb: (() -> Unit)? = null

    var onTalking: ((Boolean) -> Unit)? = null
    var tailFraction = 0.5f

    init {
        orientation = VERTICAL
        setWillNotDraw(false)
        val tail = dp(10)
        setPadding(dp(18), dp(14) + tail, dp(18), dp(14))
        tv.textSize = 15.5f
        tv.setTextColor(0xFFFFF7DD.toInt())
        tv.setLineSpacing(0f, 1.2f)
        tv.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        addView(tv, LayoutParams(MATCH, WRAP))
        line.style = Paint.Style.STROKE
        line.strokeWidth = dpf(2f)
        line.color = 0x88FFD35A.toInt()
        bounceClick { skip() }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        fill.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF2A2766.toInt(), 0xFF1B1950.toInt(), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val tail = dpf(10f)
        val r = dpf(20f)
        box.set(0f, tail, width.toFloat(), height.toFloat())
        path.reset()
        path.addRoundRect(box, r, r, Path.Direction.CW)
        val tx = (width * tailFraction).coerceIn(r + dpf(8f), width - r - dpf(8f))
        path.moveTo(tx - dpf(10f), tail + 1f)
        path.lineTo(tx, 1f)
        path.lineTo(tx + dpf(10f), tail + 1f)
        path.close()
        canvas.drawPath(path, line)
        canvas.drawPath(path, fill)
        super.onDraw(canvas)
    }

    override fun onDetachedFromWindow() {
        cancel()
        super.onDetachedFromWindow()
    }

    fun cancel() {
        gen++
        handler.removeCallbacksAndMessages(null)
        onTalking?.invoke(false)
    }

    private fun render() {
        val s = SpannableString(full)
        if (shown < full.length) {
            s.setSpan(ForegroundColorSpan(Color.TRANSPARENT), shown, full.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        tv.text = s
    }

    private fun pop() {
        pivotX = width * tailFraction
        pivotY = 0f
        scaleX = 0.88f
        scaleY = 0.88f
        alpha = 0.3f
        animate().cancel()
        animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(320)
            .setInterpolator(OvershootInterpolator(2.4f)).start()
    }

    fun setInstant(text: String) {
        gen++
        handler.removeCallbacksAndMessages(null)
        onTalking?.invoke(false)
        doneCb = null
        full = text
        shown = text.length
        render()
    }

    fun say(text: String, speedMs: Long = 26L, done: (() -> Unit)? = null) {
        gen++
        val g = gen
        handler.removeCallbacksAndMessages(null)
        full = text
        shown = 0
        doneCb = done
        render()
        pop()
        onTalking?.invoke(true)
        val step = object : Runnable {
            override fun run() {
                if (g != gen) return
                shown = (shown + 1).coerceAtMost(full.length)
                render()
                if (shown >= full.length) {
                    onTalking?.invoke(false)
                    val cb = doneCb
                    doneCb = null
                    cb?.invoke()
                } else {
                    val ch = full[shown - 1]
                    val wait = when (ch) {
                        '.', '!', '?' -> 240L
                        ',' -> 120L
                        else -> speedMs
                    }
                    handler.postDelayed(this, wait)
                }
            }
        }
        handler.postDelayed(step, 220)
    }

    fun skip() {
        if (shown < full.length) {
            gen++
            handler.removeCallbacksAndMessages(null)
            shown = full.length
            render()
            onTalking?.invoke(false)
            val cb = doneCb
            doneCb = null
            cb?.invoke()
        }
    }
}
