package com.example.ballsortbot

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class FallingStarView(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    private val star = Path()
    private var t = 0f
    private var last = 0L
    private var kick = -10f
    private var running = false
    var onTap: (() -> Unit)? = null

    init {
        bounceClick {
            kick = t
            onTap?.invoke()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        running = true
        last = 0L
        invalidate()
    }

    override fun onDetachedFromWindow() {
        running = false
        super.onDetachedFromWindow()
    }

    private fun comet(canvas: Canvas, p: Float, w: Float, h: Float, x0: Float, y0: Float, x1: Float, y1: Float) {
        if (p < 0f || p > 1f) return
        val fade = sin(PI.toFloat() * p)
        val hx = x0 + (x1 - x0) * p
        val hy = y0 + (y1 - y0) * p
        for (i in 0 until 18) {
            val f = i / 17f
            val tx = hx - (x1 - x0) * 0.22f * f
            val ty = hy - (y1 - y0) * 0.22f * f
            paint.color = 0xFFFFFFFF.toInt()
            paint.alpha = ((1f - f) * fade * 240f).toInt().coerceIn(0, 255)
            canvas.drawCircle(tx * w, ty * h, dpf(2.6f) * (1f - f * 0.8f), paint)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val now = System.nanoTime()
        val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceAtMost(0.05f)
        last = now
        t += dt
        val rad = min(w, h) / 2f
        clip.reset()
        clip.addCircle(w / 2f, h / 2f, rad, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        paint.shader = LinearGradient(0f, 0f, w, h, 0xFF2B1F7A.toInt(), 0xFF0A0D2C.toInt(), Shader.TileMode.CLAMP)
        paint.alpha = 255
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        for (i in 0 until 14) {
            val x = ((i * 0.6180339f) % 1f) * w
            val y = ((i * 0.3819660f + 0.17f) % 1f) * h
            paint.color = 0xFFFFFFFF.toInt()
            paint.alpha = (140f + 115f * sin(t * (1.2f + i * 0.17f) + i)).toInt().coerceIn(0, 255)
            canvas.drawCircle(x, y, dpf(1.1f), paint)
        }
        val period = 3.4f
        val base = (t % period) / 1.3f
        comet(canvas, base, w, h, 0.95f, 0.05f, 0.1f, 0.7f)
        comet(canvas, (t - kick) / 1.1f, w, h, 0.8f, 0.0f, 0.0f, 0.85f)
        val cx = w / 2f
        val cy = h / 2f
        val r = rad * 0.5f
        paint.shader = RadialGradient(cx, cy, r * 2.1f, 0x88FFD35A.toInt(), 0x00FFD35A, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r * 2.1f, paint)
        paint.shader = null
        star.reset()
        val spin = t * 0.5f
        for (i in 0 until 10) {
            val rr = if (i % 2 == 0) r else r * 0.5f
            val a = -PI / 2 + i * PI / 5 + sin(spin) * 0.25
            val x = cx + (cos(a) * rr).toFloat()
            val y = cy + (sin(a) * rr).toFloat()
            if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
        }
        star.close()
        paint.shader = LinearGradient(cx, cy - r, cx, cy + r, 0xFFFFF0A0.toInt(), 0xFFFFA11F.toInt(), Shader.TileMode.CLAMP)
        paint.pathEffect = android.graphics.CornerPathEffect(r * 0.18f)
        canvas.drawPath(star, paint)
        paint.pathEffect = null
        paint.shader = null
        canvas.restore()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dpf(2f)
        paint.color = 0x88FFD35A.toInt()
        canvas.drawCircle(w / 2f, h / 2f, rad - dpf(1f), paint)
        paint.style = Paint.Style.FILL
        if (running) postInvalidateOnAnimation()
    }
}

class AboutScreen(private val act: MainActivity) : ScrollView(act) {
    private val content = LinearLayout(act)
    private val wish = act.body("Tap the star and make a wish.")

    init {
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        content.orientation = LinearLayout.VERTICAL
        addView(content, LayoutParams(MATCH, WRAP))
        content.addView(act.bigTitle("About", 28f))
        content.addView(act.body("The story behind the stars."), lin(WRAP, WRAP).margins(0, dp(4), 0, dp(18)))
        buildDev()
        buildApp()
        buildHow()
        val foot = act.label("Made with \u2605 by Fallen Star", 13f, Sky.GOLD, "sans-serif-medium")
        foot.gravity = Gravity.CENTER
        content.addView(foot, lin(MATCH, WRAP).margins(0, dp(6), 0, 0))
        setOnScrollChangeListener { _, _, y, _, _ -> act.starfield.drift = y.toFloat() }
    }

    fun applyInsets(top: Int, bottom: Int) {
        content.setPadding(dp(20), top + dp(14), dp(20), bottom + dp(116))
    }

    private fun gap(v: View) {
        content.addView(v, lin(MATCH, WRAP).margins(0, 0, 0, dp(14)))
    }

    private fun buildDev() {
        val c = act.card()
        c.background = gradRect(0xF0261C6E.toInt(), 0xF0101443.toInt(), dpf(26f), Sky.STROKE_HI, dp(1))
        c.gravity = Gravity.CENTER_HORIZONTAL
        c.addView(act.sectionTitle("Developer"), lin(WRAP, WRAP).margins(0, 0, 0, dp(14)))
        val fs = FallingStarView(act)
        c.addView(fs, lin(dp(132), dp(132)))
        fs.onTap = {
            wish.text = "Wish made. Fallen Star is listening."
            wish.pulse()
        }
        val name = act.bigTitle("Fallen Star", 26f)
        name.setTextColor(Sky.GOLD)
        c.addView(name, lin(WRAP, WRAP).margins(0, dp(14), 0, 0))
        val role = act.label("Developer and designer", 13.5f, Sky.TEXT, "sans-serif-medium")
        c.addView(role, lin(WRAP, WRAP).margins(0, dp(6), 0, 0))
        wish.gravity = Gravity.CENTER
        c.addView(wish, lin(WRAP, WRAP).margins(0, dp(12), 0, 0))
        gap(c)
    }

    private fun versionName(): String = try {
        act.packageManager.getPackageInfo(act.packageName, 0).versionName ?: "1.0"
    } catch (e: Exception) {
        "1.0"
    }

    private fun buildApp() {
        val c = act.card()
        c.addView(act.sectionTitle("BallSort Bot"))
        val row = LinearLayout(act)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val col = LinearLayout(act)
        col.orientation = LinearLayout.VERTICAL
        col.addView(act.heading("Version " + versionName()))
        col.addView(act.body("Reads the board, plans every move, taps it out for you."), lin(WRAP, WRAP).margins(0, dp(4), 0, 0))
        row.addView(col, lin(0, WRAP, 1f))
        c.addView(row, lin(MATCH, WRAP).margins(0, dp(12), 0, 0))
        gap(c)
    }

    private fun step(n: String, title: String, sub: String): LinearLayout {
        val r = LinearLayout(act)
        r.orientation = LinearLayout.HORIZONTAL
        r.setPadding(0, dp(8), 0, dp(8))
        val badge: TextView = act.label(n, 14f, Sky.INK, "sans-serif-black")
        badge.gravity = Gravity.CENTER
        badge.background = gradRect(Sky.GOLD, Sky.GOLD_DEEP, dpf(20f))
        r.addView(badge, lin(dp(30), dp(30)))
        val col = LinearLayout(act)
        col.orientation = LinearLayout.VERTICAL
        col.addView(act.heading(title))
        col.addView(act.body(sub), lin(WRAP, WRAP).margins(0, dp(3), 0, 0))
        r.addView(col, lin(0, WRAP, 1f).margins(dp(14), 0, 0, 0))
        return r
    }

    private fun buildHow() {
        val c = act.card()
        c.addView(act.sectionTitle("How it works"))
        c.addView(step("1", "Look", "Takes a screenshot and finds the tubes and colours."), lin(MATCH, WRAP).margins(0, dp(8), 0, 0))
        c.addView(step("2", "Think", "Solves the puzzle. Hidden balls are played move by move."), lin(MATCH, WRAP))
        c.addView(step("3", "Tap", "Taps the tubes, re-checks the board and carries on."), lin(MATCH, WRAP))
        gap(c)
    }

    fun onShow() {
        content.staggerIn(0L, 90L)
    }
}
