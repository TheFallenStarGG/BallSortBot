package com.example.ballsortbot

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class StarfieldView(ctx: Context) : View(ctx) {
    private class Star(
        val x: Float,
        val y: Float,
        val r: Float,
        val phase: Float,
        val speed: Float,
        val depth: Float,
        val tint: Int
    )

    private class Streak(var x: Float, var y: Float, val vx: Float, val vy: Float, var life: Float)

    private val rnd = Random(42)
    private val stars = ArrayList<Star>()
    private val streaks = ArrayList<Streak>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var bg: Shader? = null
    private var nebA: Shader? = null
    private var nebB: Shader? = null
    private var nebC: Shader? = null
    private var t = 0f
    private var last = 0L
    private var nextStreak = 2f
    private var running = false

    var drift = 0f

    init {
        val tints = intArrayOf(0xFFFFFFFF.toInt(), 0xFFCFE0FF.toInt(), 0xFFFFE9B0.toInt(), 0xFFE2D4FF.toInt())
        for (i in 0 until 120) {
            val depth = 0.25f + rnd.nextFloat() * 0.75f
            stars.add(
                Star(
                    rnd.nextFloat(),
                    rnd.nextFloat(),
                    (0.5f + rnd.nextFloat() * 1.6f) * (0.6f + depth * 0.6f),
                    rnd.nextFloat() * 6.28f,
                    0.8f + rnd.nextFloat() * 2.2f,
                    depth,
                    tints[rnd.nextInt(tints.size)]
                )
            )
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (w <= 0 || h <= 0) return
        bg = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(Sky.BG, Sky.BG_MID, Sky.BG_LOW), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        nebA = RadialGradient(w * 0.15f, h * 0.2f, w * 0.85f, 0x4D6A44FF, 0x006A44FF, Shader.TileMode.CLAMP)
        nebB = RadialGradient(w * 0.95f, h * 0.55f, w * 0.8f, 0x3329B6FF, 0x0029B6FF, Shader.TileMode.CLAMP)
        nebC = RadialGradient(w * 0.3f, h * 0.95f, w * 0.9f, 0x40FF4FA3, 0x00FF4FA3, Shader.TileMode.CLAMP)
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

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val now = System.nanoTime()
        val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceAtMost(0.05f)
        last = now
        t += dt

        paint.shader = bg
        canvas.drawRect(0f, 0f, w, h, paint)

        val s1 = nebA
        val s2 = nebB
        val s3 = nebC
        if (s1 != null && s2 != null && s3 != null) {
            canvas.save()
            canvas.translate(sin(t * 0.11f) * dp(36), cos(t * 0.09f) * dp(26))
            paint.shader = s1
            canvas.drawRect(-dp(60).toFloat(), -dp(60).toFloat(), w + dp(60), h + dp(60), paint)
            canvas.restore()
            canvas.save()
            canvas.translate(cos(t * 0.08f) * dp(30), sin(t * 0.12f) * dp(34))
            paint.shader = s2
            canvas.drawRect(-dp(60).toFloat(), -dp(60).toFloat(), w + dp(60), h + dp(60), paint)
            canvas.restore()
            canvas.save()
            canvas.translate(sin(t * 0.07f + 2f) * dp(40), cos(t * 0.1f + 1f) * dp(22))
            paint.shader = s3
            canvas.drawRect(-dp(60).toFloat(), -dp(60).toFloat(), w + dp(60), h + dp(60), paint)
            canvas.restore()
        }
        paint.shader = null

        for (s in stars) {
            val y = (((s.y * h - drift * s.depth * 0.35f) % h) + h) % h
            val x = s.x * w + sin(t * 0.15f + s.phase) * dp(4) * s.depth
            val tw = 0.55f + 0.45f * sin(t * s.speed + s.phase)
            paint.color = s.tint
            paint.alpha = (255f * tw * (0.45f + 0.55f * s.depth)).toInt().coerceIn(0, 255)
            val rad = dpf(s.r) * (0.8f + 0.3f * tw)
            canvas.drawCircle(x, y, rad, paint)
            if (s.r > 1.7f) {
                paint.strokeWidth = dpf(0.8f)
                val len = rad * (2.2f + tw * 1.6f)
                canvas.drawLine(x - len, y, x + len, y, paint)
                canvas.drawLine(x, y - len, x, y + len, paint)
            }
        }

        nextStreak -= dt
        if (nextStreak <= 0f) {
            nextStreak = 3f + rnd.nextFloat() * 5f
            val sx = w * (0.3f + rnd.nextFloat() * 0.8f)
            val sy = h * (rnd.nextFloat() * 0.4f)
            streaks.add(Streak(sx, sy, -w * (0.7f + rnd.nextFloat() * 0.4f), h * (0.22f + rnd.nextFloat() * 0.15f), 1f))
        }
        val it = streaks.iterator()
        while (it.hasNext()) {
            val s = it.next()
            s.x += s.vx * dt
            s.y += s.vy * dt
            s.life -= dt / 1.1f
            if (s.life <= 0f) {
                it.remove()
                continue
            }
            val fade = sin(PI.toFloat() * (1f - s.life))
            val tx = s.vx * 0.16f
            val ty = s.vy * 0.16f
            paint.color = 0xFFFFFFFF.toInt()
            for (i in 0 until 16) {
                val f = i / 15f
                paint.alpha = ((1f - f) * fade * 230f).toInt().coerceIn(0, 255)
                canvas.drawCircle(s.x - tx * f, s.y - ty * f, dpf(1.9f) * (1f - f * 0.75f), paint)
            }
        }

        if (running) postInvalidateOnAnimation()
    }
}
