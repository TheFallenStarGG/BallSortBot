package com.example.ballsortbot

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class StarSwitch(ctx: Context) : View(ctx) {
    var checked = false
        private set
    var onChange: ((Boolean) -> Unit)? = null
    private var pos = 0f
    private var anim: ValueAnimator? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val star = Path()

    init {
        bounceClick {
            setChecked(!checked, true)
            onChange?.invoke(checked)
        }
    }

    fun setChecked(v: Boolean, animate: Boolean) {
        if (v == checked && anim == null) {
            pos = if (v) 1f else 0f
            invalidate()
            return
        }
        checked = v
        anim?.cancel()
        val target = if (v) 1f else 0f
        if (!animate) {
            pos = target
            invalidate()
            return
        }
        val a = ValueAnimator.ofFloat(pos, target)
        a.duration = 320
        a.interpolator = OvershootInterpolator(1.8f)
        a.addUpdateListener {
            pos = it.animatedValue as Float
            invalidate()
        }
        anim = a
        a.start()
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(dp(56), dp(32))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val p = pos.coerceIn(0f, 1f)
        val track = ArgbEvaluator().evaluate(p, 0xFF2A3068.toInt(), Sky.VIOLET) as Int
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = track
        canvas.drawRoundRect(RectF(0f, 0f, w, h), h / 2, h / 2, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dpf(1f)
        paint.color = 0x44FFFFFF
        canvas.drawRoundRect(RectF(0.5f, 0.5f, w - 0.5f, h - 0.5f), h / 2, h / 2, paint)
        val kr = h * 0.36f
        val kx = h / 2 + (w - h) * pos
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(kx, h / 2, kr * 2.2f, 0x66FFD35A, 0x00FFD35A, Shader.TileMode.CLAMP)
        paint.alpha = (255 * p).toInt().coerceIn(0, 255)
        canvas.drawCircle(kx, h / 2, kr * 2.2f, paint)
        paint.shader = null
        paint.color = ArgbEvaluator().evaluate(p, 0xFFB8C0F0.toInt(), Sky.GOLD) as Int
        star.reset()
        for (i in 0 until 10) {
            val rad = if (i % 2 == 0) kr * 1.25f else kr * 0.6f
            val a = -PI / 2 + i * PI / 5 + pos * 1.2
            val x = kx + (cos(a) * rad).toFloat()
            val y = h / 2 + (sin(a) * rad).toFloat()
            if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
        }
        star.close()
        canvas.drawPath(star, paint)
    }
}

class StepSlider(ctx: Context, private val names: List<String>) : View(ctx) {
    var onSelect: ((Int) -> Unit)? = null
    var index = 0
        private set
    private var knob = 0f
    private var anim: ValueAnimator? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        text.textAlign = Paint.Align.CENTER
        text.textSize = dpf(12f)
        text.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    fun select(i: Int, animate: Boolean) {
        val n = i.coerceIn(0, names.size - 1)
        index = n
        anim?.cancel()
        if (!animate) {
            knob = n.toFloat()
            invalidate()
            return
        }
        val a = ValueAnimator.ofFloat(knob, n.toFloat())
        a.duration = 300
        a.interpolator = OvershootInterpolator(1.6f)
        a.addUpdateListener {
            knob = it.animatedValue as Float
            invalidate()
        }
        anim = a
        a.start()
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), dp(72))
    }

    private fun stopX(i: Int): Float {
        val pad = dpf(26f)
        val span = width - pad * 2
        return pad + span * i / (names.size - 1).coerceAtLeast(1)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
        if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_MOVE) {
            var best = 0
            var bd = Float.MAX_VALUE
            for (i in names.indices) {
                val d = abs(stopX(i) - e.x)
                if (d < bd) {
                    bd = d
                    best = i
                }
            }
            if (best != index) {
                select(best, true)
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onSelect?.invoke(best)
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val cy = dpf(24f)
        val x0 = stopX(0)
        val kx = x0 + (stopX(names.size - 1) - x0) * knob / (names.size - 1).coerceAtLeast(1)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = dpf(5f)
        paint.shader = null
        paint.color = 0xFF2A3068.toInt()
        canvas.drawLine(x0, cy, stopX(names.size - 1), cy, paint)
        paint.color = Sky.GOLD
        canvas.drawLine(x0, cy, kx, cy, paint)
        paint.style = Paint.Style.FILL
        for (i in names.indices) {
            val x = stopX(i)
            val on = x <= kx + 1f
            paint.color = if (on) Sky.GOLD_DEEP else 0xFF4A5290.toInt()
            canvas.drawCircle(x, cy, dpf(5.5f), paint)
            text.color = if (i == index) Sky.GOLD else Sky.DIM
            canvas.drawText(names[i], x, cy + dpf(34f), text)
        }
        paint.shader = RadialGradient(kx, cy, dpf(26f), 0x88FFD35A.toInt(), 0x00FFD35A, Shader.TileMode.CLAMP)
        canvas.drawCircle(kx, cy, dpf(26f), paint)
        paint.shader = null
        paint.color = 0xFFFFF0A0.toInt()
        canvas.drawCircle(kx, cy, dpf(11f), paint)
        paint.color = Sky.GOLD
        canvas.drawCircle(kx, cy, dpf(7f), paint)
    }
}

class NavButton(ctx: Context, private val kind: Int, private val name: String) : View(ctx) {
    var active = false
        set(v) {
            field = v
            animate().cancel()
            animate().translationY(if (v) -dpf(2f) else 0f).setDuration(220).start()
            invalidate()
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    init {
        text.textAlign = Paint.Align.CENTER
        text.textSize = dpf(11f)
        text.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    override fun onDraw(canvas: Canvas) {
        val c = if (active) Sky.GOLD else 0xFF8089C8.toInt()
        val cx = width / 2f
        val cy = height / 2f - dpf(7f)
        val s = dpf(10f)
        paint.color = c
        paint.strokeWidth = dpf(2f)
        paint.strokeCap = Paint.Cap.ROUND
        when (kind) {
            0 -> {
                paint.style = if (active) Paint.Style.FILL else Paint.Style.STROKE
                paint.strokeJoin = Paint.Join.ROUND
                path.reset()
                for (i in 0 until 10) {
                    val rad = if (i % 2 == 0) s * 1.25f else s * 0.55f
                    val a = -PI / 2 + i * PI / 5
                    val x = cx + (cos(a) * rad).toFloat()
                    val y = cy + (sin(a) * rad).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                canvas.drawPath(path, paint)
            }
            1 -> {
                paint.style = Paint.Style.STROKE
                val ys = floatArrayOf(cy - s * 0.8f, cy, cy + s * 0.8f)
                val ks = floatArrayOf(0.35f, -0.4f, 0.2f)
                for (i in 0 until 3) {
                    canvas.drawLine(cx - s, ys[i], cx + s, ys[i], paint)
                    paint.style = Paint.Style.FILL
                    canvas.drawCircle(cx + s * ks[i], ys[i], dpf(3.2f), paint)
                    paint.style = Paint.Style.STROKE
                }
            }
            else -> {
                paint.style = Paint.Style.STROKE
                canvas.drawCircle(cx, cy, s * 1.05f, paint)
                paint.style = Paint.Style.FILL
                canvas.drawCircle(cx, cy - s * 0.5f, dpf(1.6f), paint)
                paint.style = Paint.Style.STROKE
                canvas.drawLine(cx, cy - s * 0.1f, cx, cy + s * 0.55f, paint)
            }
        }
        text.color = c
        canvas.drawText(name, cx, height - dpf(9f), text)
    }
}

class NavBar(ctx: Context, names: List<String>, private val onPick: (Int) -> Unit) : FrameLayout(ctx) {
    private val glow = View(ctx)
    private val row = LinearLayout(ctx)
    private val buttons = ArrayList<NavButton>()
    private var index = 0

    init {
        background = roundRect(0xF0111634.toInt(), dpf(32f), Sky.STROKE, dp(1))
        glow.background = gradRect(0x33FFD35A, 0x11FFD35A, dpf(26f), 0x44FFD35A, dp(1))
        addView(glow, LayoutParams(0, MATCH))
        row.orientation = LinearLayout.HORIZONTAL
        addView(row, LayoutParams(MATCH, MATCH))
        for ((i, n) in names.withIndex()) {
            val b = NavButton(ctx, i, n)
            b.bounceClick {
                select(i, true)
                onPick(i)
            }
            row.addView(b, LinearLayout.LayoutParams(0, MATCH, 1f))
            buttons.add(b)
        }
        buttons[0].active = true
        setPadding(dp(6), dp(6), dp(6), dp(6))
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        val iw = (w - dp(12)) / buttons.size
        val lp = glow.layoutParams as LayoutParams
        lp.width = iw
        lp.height = h - dp(12)
        glow.layoutParams = lp
        glow.translationX = (iw * index).toFloat()
    }

    fun select(i: Int, animate: Boolean) {
        if (i == index && animate) return
        index = i
        for ((k, b) in buttons.withIndex()) b.active = k == i
        val iw = (width - dp(12)) / buttons.size
        glow.animate().cancel()
        if (animate) {
            glow.animate().translationX((iw * i).toFloat()).setDuration(380)
                .setInterpolator(OvershootInterpolator(1.4f)).start()
        } else {
            glow.translationX = (iw * i).toFloat()
        }
    }
}

fun Context.statusDot(ok: Boolean): View {
    val v = View(this)
    v.background = roundRect(if (ok) Sky.MINT else Sky.ROSE, dpf(10f))
    v.layoutParams = LinearLayout.LayoutParams(dp(10), dp(10))
    return v
}

fun Context.sectionTitle(text: String): LinearLayout {
    val r = LinearLayout(this)
    r.orientation = LinearLayout.HORIZONTAL
    r.gravity = Gravity.CENTER_VERTICAL
    val star = label("\u2726", 14f, Sky.GOLD)
    r.addView(star)
    val t = label(text.uppercase(), 12f, Sky.DIM, "sans-serif-black")
    t.letterSpacing = 0.16f
    r.addView(t, lin(WRAP, WRAP).margins(dp(8), 0, 0, 0))
    return r
}
