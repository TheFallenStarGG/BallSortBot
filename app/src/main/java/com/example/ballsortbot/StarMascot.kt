package com.example.ballsortbot

import android.content.Context
import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

class StarMascot(ctx: Context) : View(ctx) {
    enum class Mood { IDLE, WORK, CHEER, WORRY, SLEEP }

    var mood: Mood = Mood.IDLE
        set(v) {
            if (field != v) {
                field = v
                moodSince = t
                if (v == Mood.CHEER) {
                    hop()
                    spinStart = t
                }
                if (v == Mood.WORRY) shakeStart = t
            }
        }

    var talking = false

    private val rnd = Random(5)
    private var t = 0f
    private var last = 0L
    private var moodSince = 0f
    private var hopStart = -10f
    private var spinStart = -10f
    private var shakeStart = -10f
    private var blinkStart = -1f
    private var nextBlink = 2f
    private var lookX = 0f
    private var lookY = 0f
    private var running = false
    private var built = 0f

    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG)
    private val white = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private val inkLine = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cheek = Paint(Paint.ANTI_ALIAS_FLAG)
    private val spark = Paint(Paint.ANTI_ALIAS_FLAG)
    private val zPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val star = Path()
    private val mouth = Path()
    private val rect = RectF()

    init {
        white.color = 0xFFFFFFFF.toInt()
        ink.color = Sky.INK
        inkLine.color = Sky.INK
        inkLine.style = Paint.Style.STROKE
        inkLine.strokeCap = Paint.Cap.ROUND
        edge.style = Paint.Style.STROKE
        edge.color = 0x99FF9A1F.toInt()
        cheek.color = 0xFFFF7FA0.toInt()
        spark.strokeCap = Paint.Cap.ROUND
        zPaint.typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
        zPaint.color = Sky.CYAN
        setOnClickListener {
            hop()
            if (mood == Mood.SLEEP) mood = Mood.IDLE
        }
    }

    fun hop() {
        hopStart = t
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

    private fun rebuild(r: Float) {
        star.reset()
        val ri = r * 0.52f
        for (i in 0 until 10) {
            val rad = if (i % 2 == 0) r else ri
            val a = -PI / 2 + i * PI / 5
            val x = (cos(a) * rad).toFloat()
            val y = (sin(a) * rad).toFloat()
            if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
        }
        star.close()
        body.shader = LinearGradient(0f, -r, 0f, r, 0xFFFFF0A0.toInt(), 0xFFFFB02E.toInt(), Shader.TileMode.CLAMP)
        body.pathEffect = CornerPathEffect(r * 0.2f)
        edge.pathEffect = CornerPathEffect(r * 0.2f)
        edge.strokeWidth = r * 0.05f
        glow.shader = RadialGradient(0f, 0f, r * 1.75f, 0x88FFD35A.toInt(), 0x00FFD35A, Shader.TileMode.CLAMP)
        inkLine.strokeWidth = r * 0.05f
        zPaint.textSize = r * 0.3f
        built = r
    }

    private fun sparkle(canvas: Canvas, x: Float, y: Float, s: Float, color: Int, alpha: Float) {
        if (alpha <= 0f || s <= 0f) return
        spark.color = color
        spark.alpha = (255f * alpha).toInt().coerceIn(0, 255)
        spark.strokeWidth = s * 0.32f
        canvas.drawLine(x - s, y, x + s, y, spark)
        canvas.drawLine(x, y - s, x, y + s, spark)
        spark.strokeWidth = s * 0.2f
        canvas.drawLine(x - s * 0.55f, y - s * 0.55f, x + s * 0.55f, y + s * 0.55f, spark)
        canvas.drawLine(x - s * 0.55f, y + s * 0.55f, x + s * 0.55f, y - s * 0.55f, spark)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = min(w, h) * 0.27f
        if (abs(r - built) > 0.5f) rebuild(r)

        val now = System.nanoTime()
        val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceAtMost(0.05f)
        last = now
        t += dt

        val sleeping = mood == Mood.SLEEP
        val bob = sin(t * (if (sleeping) 1.1f else 2.3f)) * r * (if (sleeping) 0.03f else 0.07f)
        val hp = (t - hopStart) / 0.75f
        val hopLift = if (hp in 0f..1f) sin(PI.toFloat() * hp) * r * 0.55f else 0f
        val squash = if (hp in 0f..1f) sin(PI.toFloat() * hp) else 0f
        val sp = ((t - spinStart) / 0.95f).coerceIn(0f, 1f)
        val spinDeg = 360f * (1f - (1f - sp).pow(3))
        val sk = (t - shakeStart) / 0.6f
        val shake = if (sk in 0f..1f) sin(sk * 28f) * (1f - sk) * r * 0.08f else 0f
        val tilt = sin(t * 1.3f) * 4f + (if (sleeping) 9f else 0f)

        val cx = w / 2f
        val cy = h / 2f + r * 0.04f

        val pulse = 0.75f + 0.25f * sin(t * 2f)
        glow.alpha = (255f * pulse * (if (sleeping) 0.45f else 1f)).toInt()
        canvas.save()
        canvas.translate(cx, cy + bob - hopLift)
        canvas.drawCircle(0f, 0f, r * 1.75f, glow)
        canvas.restore()

        canvas.save()
        canvas.translate(cx + shake, cy + bob - hopLift)
        canvas.rotate(tilt + spinDeg)
        canvas.scale(1f - 0.07f * squash, 1f + 0.1f * squash)
        canvas.drawPath(star, body)
        canvas.drawPath(star, edge)
        canvas.rotate(-(tilt + spinDeg))

        val fy = r * 0.07f
        val ex = r * 0.21f
        val ey = fy - r * 0.05f
        val rx = r * 0.115f
        var ry = r * 0.155f

        if (blinkStart < 0f && t >= nextBlink && !sleeping) blinkStart = t
        var blink = 1f
        if (blinkStart >= 0f) {
            val p = (t - blinkStart) / 0.17f
            if (p >= 1f) {
                blinkStart = -1f
                nextBlink = t + 2f + rnd.nextFloat() * 3.2f
            } else {
                blink = 1f - sin(PI.toFloat() * p) * 0.92f
            }
        }

        var tx = sin(t * 0.7f) * 0.6f
        var ty = sin(t * 0.5f) * 0.3f
        when (mood) {
            Mood.WORK -> {
                tx = sin(t * 3.2f)
                ty = -0.25f
            }
            Mood.WORRY -> {
                tx = sin(t * 1.4f) * 0.4f
                ty = 0.7f
                ry *= 1.15f
            }
            else -> {}
        }
        lookX += (tx - lookX) * min(1f, dt * 8f)
        lookY += (ty - lookY) * min(1f, dt * 8f)

        when (mood) {
            Mood.CHEER -> {
                for (sgn in intArrayOf(-1, 1)) {
                    rect.set(sgn * ex - rx * 1.1f, ey - ry * 0.7f, sgn * ex + rx * 1.1f, ey + ry * 0.9f)
                    canvas.drawArc(rect, 200f, 140f, false, inkLine)
                }
            }
            Mood.SLEEP -> {
                for (sgn in intArrayOf(-1, 1)) {
                    rect.set(sgn * ex - rx, ey - ry * 0.5f, sgn * ex + rx, ey + ry * 0.5f)
                    canvas.drawArc(rect, 20f, 140f, false, inkLine)
                }
            }
            else -> {
                for (sgn in intArrayOf(-1, 1)) {
                    rect.set(sgn * ex - rx, ey - ry * blink, sgn * ex + rx, ey + ry * blink)
                    canvas.drawOval(rect, white)
                    val px = sgn * ex + lookX * rx * 0.45f
                    val py = ey + lookY * ry * 0.4f
                    canvas.drawCircle(px, py, rx * 0.62f * (if (blink < 0.5f) 0.6f else 1f), ink)
                    canvas.drawCircle(px - rx * 0.2f, py - rx * 0.22f, rx * 0.2f, white)
                }
            }
        }

        if (mood == Mood.WORRY) {
            val by = ey - ry * 1.55f
            canvas.drawLine(-ex - rx, by + r * 0.035f, -ex + rx, by - r * 0.035f, inkLine)
            canvas.drawLine(ex - rx, by - r * 0.035f, ex + rx, by + r * 0.035f, inkLine)
        }

        val cheekA = if (mood == Mood.CHEER) 0.7f else 0.4f
        cheek.alpha = (255f * cheekA).toInt()
        canvas.drawOval(-ex * 1.65f - r * 0.07f, fy + r * 0.1f, -ex * 1.65f + r * 0.07f, fy + r * 0.18f, cheek)
        canvas.drawOval(ex * 1.65f - r * 0.07f, fy + r * 0.1f, ex * 1.65f + r * 0.07f, fy + r * 0.18f, cheek)

        val mw = r * 0.15f
        val my = fy + r * 0.2f
        val open = 0.5f + 0.5f * sin(t * 14f)
        if (talking && mood != Mood.SLEEP) {
            rect.set(-mw * 0.9f, my - mw * 0.1f, mw * 0.9f, my + mw * (0.25f + 1.0f * open))
            canvas.drawOval(rect, ink)
        } else {
            when (mood) {
                Mood.CHEER -> {
                    mouth.reset()
                    rect.set(-mw * 1.2f, my - mw * 0.9f, mw * 1.2f, my + mw * 1.2f)
                    mouth.arcTo(rect, 0f, 180f)
                    mouth.close()
                    canvas.drawPath(mouth, ink)
                }
                Mood.WORK -> {
                    val wob = sin(t * 6f) * mw * 0.08f
                    canvas.drawLine(-mw * 0.6f, my + wob, mw * 0.6f, my - wob, inkLine)
                }
                Mood.WORRY -> {
                    rect.set(-mw, my, mw, my + mw * 1.2f)
                    canvas.drawArc(rect, 200f, 140f, false, inkLine)
                }
                Mood.SLEEP -> {
                    val br = mw * (0.28f + 0.1f * sin(t * 1.5f))
                    canvas.drawCircle(0f, my + mw * 0.2f, br, inkLine)
                }
                else -> {
                    rect.set(-mw, my - mw * 0.7f, mw, my + mw * 0.6f)
                    canvas.drawArc(rect, 20f, 140f, false, inkLine)
                }
            }
        }
        canvas.restore()

        val orbit = r * 1.28f
        when (mood) {
            Mood.WORK -> {
                for (i in 0 until 3) {
                    val a = t * 2.6f + i * 2.094f
                    sparkle(canvas, cx + cos(a) * orbit, cy + bob - hopLift + sin(a) * orbit * 0.85f, r * 0.14f, Sky.CYAN, 0.9f)
                }
            }
            Mood.CHEER -> {
                val age = t - moodSince
                for (i in 0 until 8) {
                    val a = i * 0.785f + 0.3f
                    val d = r * (1.0f + (age * 1.6f).coerceAtMost(1.1f) * 0.6f)
                    val fade = (1f - age / 2.2f).coerceIn(0f, 1f)
                    sparkle(
                        canvas, cx + cos(a) * d * 1.15f, cy + sin(a) * d * 1.05f,
                        r * (0.1f + 0.08f * ((i + 1) % 3)), if (i % 2 == 0) Sky.GOLD else 0xFFFFFFFF.toInt(), fade
                    )
                }
            }
            Mood.SLEEP -> {
                for (i in 0 until 2) {
                    val p = ((t * 0.35f + i * 0.5f) % 1f)
                    zPaint.alpha = (255f * sin(PI.toFloat() * p)).toInt().coerceIn(0, 255)
                    canvas.drawText("z", cx + r * (0.85f + p * 0.35f), cy - r * (0.35f + p * 0.9f), zPaint)
                }
            }
            else -> {
                sparkle(canvas, cx - orbit * 0.95f, cy - r * 0.55f, r * 0.12f, Sky.GOLD, 0.5f + 0.5f * sin(t * 2.4f))
                sparkle(canvas, cx + orbit * 0.9f, cy - r * 0.8f, r * 0.09f, 0xFFFFFFFF.toInt(), 0.5f + 0.5f * sin(t * 1.9f + 2f))
                sparkle(canvas, cx + orbit * 0.7f, cy + r * 0.8f, r * 0.1f, Sky.CYAN, 0.5f + 0.5f * sin(t * 2.1f + 4f))
            }
        }

        if (running) postInvalidateOnAnimation()
    }
}
