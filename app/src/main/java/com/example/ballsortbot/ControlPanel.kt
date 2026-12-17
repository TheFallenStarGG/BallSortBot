package com.example.ballsortbot

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.math.abs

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
    private var collapsibles: List<View> = emptyList()
    private var collapsed = false
    private var panelParams: WindowManager.LayoutParams? = null
    private var lastBuildMs = 0L
    private var lastRefreshMs = 0L
    private var lastStatus = "Ready"

    @Volatile private var hiding = false
    @Volatile private var alive = false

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
            main.removeCallbacks(watchdog)
            main.postDelayed(watchdog, 3000)
        }
    }

    fun stop() {
        alive = false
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

    private fun dp(v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    private fun log(msg: String) {
        Log.d("BallSort", msg)
    }

    private fun chip(label: String, color: Int): TextView {
        val t = TextView(ctx)
        t.text = label
        t.setTextColor(Color.WHITE)
        t.textSize = 14f
        t.gravity = Gravity.CENTER
        t.setPadding(dp(12), dp(8), dp(12), dp(8))
        val bg = GradientDrawable()
        bg.setColor(color)
        bg.cornerRadius = dp(10).toFloat()
        t.background = bg
        val p = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        p.marginEnd = dp(6)
        p.bottomMargin = dp(4)
        t.layoutParams = p
        return t
    }

    private fun setChipColor(t: TextView, color: Int) {
        val bg = GradientDrawable()
        bg.setColor(color)
        bg.cornerRadius = dp(10).toFloat()
        t.background = bg
    }

    private fun hrow(vararg views: View): LinearLayout {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        for (v in views) r.addView(v)
        return r
    }

    private fun build() {
        val p = LinearLayout(ctx)
        p.orientation = LinearLayout.VERTICAL
        p.setPadding(dp(6), dp(6), dp(6), dp(2))
        val pbg = GradientDrawable()
        pbg.setColor(0xCC202030.toInt())
        pbg.cornerRadius = dp(14).toFloat()
        p.background = pbg

        val status = TextView(ctx)
        status.text = lastStatus
        status.setTextColor(Color.WHITE)
        status.textSize = 11f
        status.setPadding(dp(4), 0, dp(4), dp(4))
        p.addView(status)

        val killOn = actions.killAds()
        val handle = chip("\u2261", 0xFF555577.toInt())
        val solve = chip("SOLVE", 0xFF2E9E4F.toInt())
        val auto = chip("AUTO", 0xFF8E44AD.toInt())
        val dry = chip("DRY", 0xFF3A6FD8.toInt())
        val stop = chip("STOP", 0xFFC0392B.toInt())
        val logChip = chip("LOG", 0xFF777777.toInt())
        val kill = chip(
            if (killOn) "KILL AD: ON" else "KILL AD: OFF",
            if (killOn) 0xFFD68910.toInt() else 0xFF555555.toInt()
        )
        val speed = chip("SPEED: " + Speeds.get(ctx).label.uppercase(Locale.US), 0xFF16A085.toInt())

        val buttons1 = hrow(solve, auto)
        val row1 = hrow(handle, buttons1)
        val row2 = hrow(dry, stop, logChip)
        val row3 = hrow(kill, speed)
        p.addView(row1)
        p.addView(row2)
        p.addView(row3)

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

        solve.setOnClickListener { actions.solve() }
        auto.setOnClickListener { actions.auto() }
        dry.setOnClickListener { actions.dry() }
        stop.setOnClickListener { actions.stop() }
        logChip.setOnClickListener { copyLog() }
        kill.setOnClickListener {
            val on = !actions.killAds()
            actions.setKillAds(on)
            kill.text = if (on) "KILL AD: ON" else "KILL AD: OFF"
            setChipColor(kill, if (on) 0xFFD68910.toInt() else 0xFF555555.toInt())
        }
        speed.setOnClickListener {
            val sp = Speeds.cycle(ctx)
            speed.text = "SPEED: " + sp.label.uppercase(Locale.US)
            setStatus("Speed: ${sp.label}")
        }

        handle.setOnTouchListener(object : View.OnTouchListener {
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
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = e.rawX - sx
                        val dy = e.rawY - sy
                        if (abs(dx) > 10 || abs(dy) > 10) moved = true
                        if (moved) {
                            params.x = ox + dx.toInt()
                            params.y = oy + dy.toInt()
                            wm.updateViewLayout(p, params)
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) toggleCollapsed()
                    }
                }
                return true
            }
        })

        panel = p
        panelParams = params
        statusView = status
        collapsibles = listOf(status, buttons1, row2, row3)
        if (collapsed) for (v in collapsibles) v.visibility = View.GONE
        lastBuildMs = SystemClock.uptimeMillis()
        try {
            wm.addView(p, params)
        } catch (e: Exception) {
            log("overlay add failed: " + e)
        }
    }

    private fun copyLog() {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ballsort log", actions.logText()))
        statusView?.text = "Log copied - paste it in chat"
    }

    private fun toggleCollapsed() {
        collapsed = !collapsed
        val vis = if (collapsed) View.GONE else View.VISIBLE
        for (v in collapsibles) v.visibility = vis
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
