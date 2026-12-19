package com.example.ballsortbot

import android.animation.ObjectAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private class MiniStar(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val box = RectF()
    private var spin: ObjectAnimator? = null

    fun setSpinning(on: Boolean) {
        if (on && spin == null) {
            val a = ObjectAnimator.ofFloat(this, View.ROTATION, 0f, 360f)
            a.duration = 2600
            a.repeatCount = ObjectAnimator.INFINITE
            a.interpolator = LinearInterpolator()
            spin = a
            a.start()
        } else if (!on && spin != null) {
            spin?.cancel()
            spin = null
            animate().rotation(0f).setDuration(300).start()
        }
    }

    override fun onDetachedFromWindow() {
        spin?.cancel()
        spin = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = width * 0.46f
        path.reset()
        for (i in 0 until 10) {
            val rad = if (i % 2 == 0) r else r * 0.52f
            val a = -PI / 2 + i * PI / 5
            val x = cx + (cos(a) * rad).toFloat()
            val y = cy + (sin(a) * rad).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(cx, cy - r, cx, cy + r, 0xFFFFF0A0.toInt(), 0xFFFFA11F.toInt(), Shader.TileMode.CLAMP)
        paint.pathEffect = CornerPathEffect(r * 0.2f)
        canvas.drawPath(path, paint)
        paint.pathEffect = null
        paint.shader = null
        paint.color = Sky.INK
        canvas.drawCircle(cx - r * 0.2f, cy + r * 0.02f, r * 0.08f, paint)
        canvas.drawCircle(cx + r * 0.2f, cy + r * 0.02f, r * 0.08f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * 0.07f
        paint.strokeCap = Paint.Cap.ROUND
        box.set(cx - r * 0.16f, cy + r * 0.02f, cx + r * 0.16f, cy + r * 0.3f)
        canvas.drawArc(box, 20f, 140f, false, paint)
    }
}

class ControlPanel(
    private val ctx: Context,
    private val windowType: Int,
    private val actions: Actions
) {
    interface Actions {
        fun solve()
        fun auto()
        fun dry()
        fun stop()
        fun logText(): String
        fun killAds(): Boolean
        fun setKillAds(on: Boolean)
    }

    private val main = Handler(Looper.getMainLooper())
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var panel: LinearLayout? = null
    private var statusView: TextView? = null
    private var body: View? = null
    private var arrow: TextView? = null
    private var star: MiniStar? = null
    private var solveBtn: TextView? = null
    private var autoBtn: TextView? = null
    private var dryBtn: TextView? = null
    private var stopBtn: TextView? = null
    private var collapsed = false
    private var panelParams: WindowManager.LayoutParams? = null
    private var lastBuildMs = 0L
    private var lastRefreshMs = 0L
    private var lastStatus = "Ready"

    @Volatile private var hiding = false
    @Volatile private var alive = false

    private val busListener = StarBus.Listener { applyRunning() }

    private val watchdog = object : Runnable {
        override fun run() {
            if (!alive) return
            refresh(true)
            main.postDelayed(this, 3000)
        }
    }

    fun start() {
        main.post {
            if (alive) return@post
            alive = true
            build()
            StarBus.listen(busListener)
            main.removeCallbacks(watchdog)
            main.postDelayed(watchdog, 3000)
        }
    }

    fun stop() {
        alive = false
        StarBus.unlisten(busListener)
        main.post {
            main.removeCallbacks(watchdog)
            panel?.let {
                try {
                    wm.removeView(it)
                } catch (e: Exception) {
                }
            }
            panel = null
            statusView = null
        }
    }

    fun setStatus(text: String) {
        lastStatus = text
        main.post { statusView?.text = text }
    }

    fun setVisibleForCapture(visible: Boolean) {
        hiding = !visible
        main.post { applyVisibility(visible) }
    }

    fun poke() {
        refresh(false)
    }

    private fun dp(v: Int): Int = (v * ctx.resources.displayMetrics.density + 0.5f).toInt()

    private fun dpf(v: Float): Float = v * ctx.resources.displayMetrics.density

    private fun log(msg: String) {
        Log.d("BallSort", msg)
    }

    private fun chip(label: String, c1: Int, c2: Int, textColor: Int, sizeSp: Float, onClick: () -> Unit): TextView {
        val t = TextView(ctx)
        t.text = label
        t.setTextColor(textColor)
        t.textSize = sizeSp
        t.typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
        t.letterSpacing = 0.04f
        t.includeFontPadding = false
        t.gravity = Gravity.CENTER
        t.maxLines = 1
        t.setPadding(dp(6), dp(10), dp(6), dp(10))
        t.background = gradRect(c1, c2, dpf(14f), 0x33FFFFFF, dp(1))
        t.bounceClick(onClick)
        return t
    }

    private fun restyle(t: TextView, c1: Int, c2: Int, textColor: Int) {
        t.background = gradRect(c1, c2, dpf(14f), 0x33FFFFFF, dp(1))
        t.setTextColor(textColor)
    }

    private fun cell(v: View, weight: Float, left: Int, right: Int): View {
        val p = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
        p.setMargins(left, 0, right, 0)
        v.layoutParams = p
        return v
    }

    private fun hrow(vararg views: View): LinearLayout {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        for (v in views) r.addView(v)
        return r
    }

    private fun killStyle(t: TextView, on: Boolean) {
        t.text = if (on) "KILL AD ON" else "KILL AD OFF"
        if (on) restyle(t, Sky.GOLD, Sky.GOLD_DEEP, Sky.INK) else restyle(t, 0xFF3A3F70.toInt(), 0xFF2A2E58.toInt(), Sky.DIM)
    }

    private fun applyRunning() {
        main.post {
            val run = StarBus.running
            star?.setSpinning(run)
            solveBtn?.animate()?.alpha(if (run) 0.4f else 1f)?.setDuration(200)?.start()
            autoBtn?.animate()?.alpha(if (run) 0.4f else 1f)?.setDuration(200)?.start()
            dryBtn?.animate()?.alpha(if (run) 0.4f else 1f)?.setDuration(200)?.start()
            stopBtn?.animate()?.alpha(if (run) 1f else 0.55f)?.setDuration(200)?.start()
        }
    }

    private fun build() {
        val p = LinearLayout(ctx)
        p.orientation = LinearLayout.VERTICAL
        p.minimumWidth = dp(232)
        p.setPadding(dp(10), dp(10), dp(10), dp(10))
        p.background = gradRect(0xF0231A66.toInt(), 0xF00C1030.toInt(), dpf(24f), 0x99FFD35A.toInt(), dp(1))

        val header = LinearLayout(ctx)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        val mini = MiniStar(ctx)
        header.addView(mini, LinearLayout.LayoutParams(dp(34), dp(34)))
        val status = TextView(ctx)
        status.text = lastStatus
        status.setTextColor(Sky.TEXT)
        status.textSize = 11.5f
        status.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        status.maxLines = 2
        status.ellipsize = TextUtils.TruncateAt.END
        val sp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        sp.setMargins(dp(10), 0, dp(6), 0)
        header.addView(status, sp)
        val arr = TextView(ctx)
        arr.text = if (collapsed) "\u25B8" else "\u25BE"
        arr.setTextColor(Sky.GOLD)
        arr.textSize = 16f
        arr.setPadding(dp(6), dp(4), dp(4), dp(4))
        header.addView(arr)
        p.addView(header)

        val killOn = actions.killAds()
        val solve = chip("SOLVE", Sky.GOLD, Sky.GOLD_DEEP, Sky.INK, 13f) { actions.solve() }
        val stopB = chip("STOP", Sky.ROSE, Sky.ROSE_DEEP, 0xFFFFFFFF.toInt(), 13f) { actions.stop() }
        val auto = chip("AUTO", Sky.VIOLET, Sky.VIOLET_DEEP, 0xFFFFFFFF.toInt(), 12f) { actions.auto() }
        val dry = chip("DRY", Sky.BLUE, 0xFF2548A8.toInt(), 0xFFFFFFFF.toInt(), 12f) { actions.dry() }
        val logChip = chip("LOG", 0xFF3A3F70.toInt(), 0xFF2A2E58.toInt(), Sky.TEXT, 12f) { copyLog() }
        val kill = chip("", Sky.GOLD, Sky.GOLD_DEEP, Sky.INK, 10.5f) { }
        killStyle(kill, killOn)
        kill.bounceClick {
            val on = !actions.killAds()
            actions.setKillAds(on)
            killStyle(kill, on)
        }
        val speed = chip("SPEED " + Speeds.get(ctx).label.uppercase(Locale.US), Sky.CYAN, 0xFF1C8FB5.toInt(), Sky.INK, 10.5f) { }
        speed.bounceClick {
            val s = Speeds.cycle(ctx)
            speed.text = "SPEED " + s.label.uppercase(Locale.US)
            setStatus("Speed: " + s.label)
        }

        val bodyBox = LinearLayout(ctx)
        bodyBox.orientation = LinearLayout.VERTICAL
        val r1 = hrow(cell(solve, 2f, 0, dp(3)), cell(stopB, 1f, dp(3), 0))
        val r2 = hrow(cell(auto, 1f, 0, dp(3)), cell(dry, 1f, dp(3), dp(3)), cell(logChip, 1f, dp(3), 0))
        val r3 = hrow(cell(kill, 1f, 0, dp(3)), cell(speed, 1f, dp(3), 0))
        bodyBox.addView(r1, LinearLayout.LayoutParams(-1, -2).also { it.topMargin = dp(10) })
        bodyBox.addView(r2, LinearLayout.LayoutParams(-1, -2).also { it.topMargin = dp(6) })
        bodyBox.addView(r3, LinearLayout.LayoutParams(-1, -2).also { it.topMargin = dp(6) })
        p.addView(bodyBox)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = dp(8)
        params.y = (ctx.resources.displayMetrics.heightPixels * 0.07).toInt()

        header.setOnTouchListener(object : View.OnTouchListener {
            var sx = 0f
            var sy = 0f
            var ox = 0
            var oy = 0
            var moved = false
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        sx = e.rawX
                        sy = e.rawY
                        ox = params.x
                        oy = params.y
                        moved = false
                        mini.animate().scaleX(0.85f).scaleY(0.85f).setDuration(90).start()
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = e.rawX - sx
                        val dy = e.rawY - sy
                        if (abs(dx) > 10 || abs(dy) > 10) moved = true
                        if (moved) {
                            params.x = ox + dx.toInt()
                            params.y = oy + dy.toInt()
                            try {
                                wm.updateViewLayout(p, params)
                            } catch (ex: Exception) {
                            }
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        mini.animate().scaleX(1f).scaleY(1f).setDuration(240)
                            .setInterpolator(OvershootInterpolator(3f)).start()
                        if (e.action == MotionEvent.ACTION_UP && !moved) toggleCollapsed()
                    }
                }
                return true
            }
        })

        panel = p
        panelParams = params
        statusView = status
        body = bodyBox
        arrow = arr
        star = mini
        solveBtn = solve
        autoBtn = auto
        dryBtn = dry
        stopBtn = stopB
        if (collapsed) bodyBox.visibility = View.GONE
        lastBuildMs = SystemClock.uptimeMillis()
        try {
            wm.addView(p, params)
            p.pivotX = 0f
            p.pivotY = 0f
            p.scaleX = 0.6f
            p.scaleY = 0.6f
            p.alpha = 0f
            p.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(420)
                .setInterpolator(OvershootInterpolator(1.6f)).start()
        } catch (e: Exception) {
            log("overlay add failed: " + e)
        }
        applyRunning()
    }

    private fun copyLog() {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ballsort log", actions.logText()))
        statusView?.text = "Log copied. Paste it in chat."
    }

    private fun toggleCollapsed() {
        collapsed = !collapsed
        arrow?.text = if (collapsed) "\u25B8" else "\u25BE"
        val b = body ?: return
        b.animate().cancel()
        if (collapsed) {
            b.animate().alpha(0f).setDuration(140).withEndAction {
                if (collapsed) b.visibility = View.GONE
            }.start()
        } else {
            b.visibility = View.VISIBLE
            b.alpha = 0f
            b.animate().alpha(1f).setDuration(260).setInterpolator(DecelerateInterpolator()).start()
        }
    }

    private fun applyVisibility(visible: Boolean) {
        if (visible) ensure()
        val p = panel ?: return
        p.visibility = if (visible) View.VISIBLE else View.INVISIBLE
        if (visible) forceRedraw(p)
    }

    private fun forceRedraw(p: View) {
        p.invalidate()
        val params = panelParams ?: return
        try {
            wm.updateViewLayout(p, params)
        } catch (e: Exception) {
            log("overlay refresh failed: " + e)
        }
    }

    private fun ensure() {
        if (!alive) return
        val p = panel
        val age = SystemClock.uptimeMillis() - lastBuildMs
        if (p != null && (p.isAttachedToWindow || age < 1500)) return
        if (p != null) {
            try {
                wm.removeView(p)
            } catch (e: Exception) {
            }
        }
        panel = null
        log("overlay was lost - rebuilding")
        build()
    }

    private fun refresh(force: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (!force && now - lastRefreshMs < 400) return
        lastRefreshMs = now
        main.post {
            if (hiding || !alive) return@post
            ensure()
            val p = panel ?: return@post
            if (p.visibility != View.VISIBLE) p.visibility = View.VISIBLE
            forceRedraw(p)
        }
    }
}
