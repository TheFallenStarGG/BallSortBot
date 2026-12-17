package com.example.ballsortbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.GestureResultCallback
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.accessibilityservice.AccessibilityService.TakeScreenshotCallback
import android.accessibilityservice.GestureDescription
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class BotService : AccessibilityService() {

    private enum class Res { DONE, FAILED, STOPPED, RESTART }
    private class Look(val shotOk: Boolean, val board: Board?, val next: Pair<Int, Int>? = null)

    private val main = Handler(Looper.getMainLooper())
    private var wm: WindowManager? = null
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
            refreshOverlay(true)
            main.postDelayed(this, 3000)
        }
    }

    @Volatile private var running = false
    @Volatile private var cancel = false
    @Volatile private var killAds = true
    @Volatile private var lastPkg: String? = null

    private val logBuf = StringBuilder()
    private val maxRestarts = 12
    private val maxHiddenMoves = 150

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        alive = true
        buildOverlay()
        main.removeCallbacks(watchdog)
        main.postDelayed(watchdog, 3000)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        refreshOverlay(false)
        val p = event?.packageName?.toString() ?: return
        if (p == packageName || p == "com.android.systemui" ||
            p.contains("inputmethod") || p.contains("launcher")
        ) return
        lastPkg = p
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        cancel = true
        alive = false
        main.removeCallbacks(watchdog)
        panel?.let { try { wm?.removeView(it) } catch (e: Exception) { } }
        panel = null
        return super.onUnbind(intent)
    }

    private fun log(msg: String) {
        Log.d("BallSort", msg)
        synchronized(logBuf) {
            logBuf.append(SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()))
                .append(' ').append(msg).append('\n')
            if (logBuf.length > 30000) logBuf.delete(0, logBuf.length - 20000)
        }
    }

    private fun say(text: String) {
        log(text)
        lastStatus = text
        main.post { statusView?.text = text }
    }

    private fun copyLog() {
        val text = synchronized(logBuf) { logBuf.toString() }
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ballsort log", text))
        statusView?.text = "Log copied - paste it in chat"
    }

    private fun logBoard(b: Board) {
        val letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val sb = StringBuilder("tubes:")
        for ((i, t) in b.state.withIndex()) {
            sb.append(' ').append(i + 1).append('=')
            if (t.isEmpty()) {
                sb.append('-')
            } else {
                for (c in t) sb.append(letters.getOrElse(c) { '?' })
            }
        }
        log(sb.toString())
        val pal = StringBuilder("colours:")
        for ((i, p) in b.palette.withIndex()) {
            pal.append(' ').append(letters.getOrElse(i) { '?' }).append('=')
                .append(String.format("#%02x%02x%02x", p[0], p[1], p[2]))
        }
        pal.append(" balanced=").append(b.balanced)
        log(pal.toString())
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun chip(label: String, color: Int): TextView {
        val t = TextView(this)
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
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        for (v in views) r.addView(v)
        return r
    }

    private fun buildOverlay() {
        val windowManager = wm ?: return
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL
        p.setPadding(dp(6), dp(6), dp(6), dp(2))
        val pbg = GradientDrawable()
        pbg.setColor(0xCC202030.toInt())
        pbg.cornerRadius = dp(14).toFloat()
        p.background = pbg

        val status = TextView(this)
        status.text = lastStatus
        status.setTextColor(Color.WHITE)
        status.textSize = 11f
        status.setPadding(dp(4), 0, dp(4), dp(4))
        p.addView(status)

        val handle = chip("\u2261", 0xFF555577.toInt())
        val solve = chip("SOLVE", 0xFF2E9E4F.toInt())
        val auto = chip("AUTO", 0xFF8E44AD.toInt())
        val dry = chip("DRY", 0xFF3A6FD8.toInt())
        val stop = chip("STOP", 0xFFC0392B.toInt())
        val logChip = chip("LOG", 0xFF777777.toInt())
        val kill = chip(
            if (killAds) "KILL AD: ON" else "KILL AD: OFF",
            if (killAds) 0xFFD68910.toInt() else 0xFF555555.toInt()
        )
        val speed = chip("SPEED: " + Speeds.get(this).label.uppercase(Locale.US), 0xFF16A085.toInt())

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
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = dp(8)
        params.y = (resources.displayMetrics.heightPixels * 0.07).toInt()

        solve.setOnClickListener { start(false, false) }
        auto.setOnClickListener { start(false, true) }
        dry.setOnClickListener { start(true, false) }
        stop.setOnClickListener { cancel = true; say("Stopping...") }
        logChip.setOnClickListener { copyLog() }
        kill.setOnClickListener {
            killAds = !killAds
            kill.text = if (killAds) "KILL AD: ON" else "KILL AD: OFF"
            setChipColor(kill, if (killAds) 0xFFD68910.toInt() else 0xFF555555.toInt())
        }

        speed.setOnClickListener {
            val sp = Speeds.cycle(this)
            speed.text = "SPEED: " + sp.label.uppercase(Locale.US)
            say("Speed: ${sp.label}")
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
                        sx = e.rawX; sy = e.rawY; ox = params.x; oy = params.y; moved = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = e.rawX - sx
                        val dy = e.rawY - sy
                        if (abs(dx) > 10 || abs(dy) > 10) moved = true
                        if (moved) {
                            params.x = ox + dx.toInt()
                            params.y = oy + dy.toInt()
                            windowManager.updateViewLayout(p, params)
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
            windowManager.addView(p, params)
        } catch (e: Exception) {
            log("overlay add failed: " + e)
        }
    }

    private fun toggleCollapsed() {
        collapsed = !collapsed
        val vis = if (collapsed) View.GONE else View.VISIBLE
        for (v in collapsibles) v.visibility = vis
    }

    private fun setOverlayVisible(visible: Boolean) {
        hiding = !visible
        main.post { applyVisibility(visible) }
    }

    private fun applyVisibility(visible: Boolean) {
        if (visible) ensureOverlay()
        val p = panel ?: return
        p.visibility = if (visible) View.VISIBLE else View.INVISIBLE
        if (visible) forceRedraw(p)
    }

    private fun forceRedraw(p: View) {
        p.invalidate()
        val params = panelParams ?: return
        try {
            wm?.updateViewLayout(p, params)
        } catch (e: Exception) {
            log("overlay refresh failed: " + e)
        }
    }

    private fun ensureOverlay() {
        if (!alive) return
        val p = panel
        val age = SystemClock.uptimeMillis() - lastBuildMs
        if (p != null && (p.isAttachedToWindow || age < 1500)) return
        if (p != null) {
            try {
                wm?.removeView(p)
            } catch (e: Exception) {
            }
        }
        panel = null
        log("overlay was lost - rebuilding")
        buildOverlay()
    }

    private fun refreshOverlay(force: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (!force && now - lastRefreshMs < 400) return
        lastRefreshMs = now
        main.post {
            if (hiding || !alive) return@post
            ensureOverlay()
            val p = panel ?: return@post
            if (p.visibility != View.VISIBLE) p.visibility = View.VISIBLE
            forceRedraw(p)
        }
    }

    private fun start(dry: Boolean, auto: Boolean) {
        if (running) {
            say("Already running (tap STOP)")
            return
        }
        running = true
        cancel = false
        val pkg = detectGamePackage()
        log("=== start dry=$dry auto=$auto killAds=$killAds game=$pkg ===")
        val r = Runnable {
            try {
                session(dry, auto, pkg)
            } catch (t: Throwable) {
                say("Error: " + (t.message ?: t.javaClass.simpleName))
            } finally {
                running = false
                setOverlayVisible(true)
            }
        }
        Thread(null, r, "ballsort-bot", 64L * 1024 * 1024).start()
    }

    private fun usable(p: String?): Boolean =
        p != null && p != packageName && p != "com.android.systemui" &&
            !p.contains("inputmethod") && !p.contains("launcher")

    private fun detectGamePackage(): String? {
        GameApp.get(this)?.let { return it }
        val p = rootInActiveWindow?.packageName?.toString()
        if (usable(p)) return p
        try {
            for (w in windows) {
                val pk = w.root?.packageName?.toString()
                if (usable(pk)) return pk
            }
        } catch (e: Exception) {
            log("window scan failed: " + e.message)
        }
        return lastPkg
    }

    private fun sleepCancelable(ms: Long) {
        var left = ms
        while (left > 0 && !cancel) {
            Thread.sleep(minOf(100L, left))
            left -= 100L
        }
    }

    private fun session(dry: Boolean, auto: Boolean, pkg: String?) {
        var fails = 0
        var restarts = 0
        while (true) {
            if (cancel) break
            val res = playLevel(dry)
            if (dry || cancel || res == Res.STOPPED) break
            if (res == Res.RESTART) {
                restarts++
                if (restarts > maxRestarts) {
                    say("Giving up after $maxRestarts restarts (see LOG)")
                    return
                }
                say("Unsolvable - restarting the level ($restarts/$maxRestarts)...")
                if (!restartLevel(pkg)) return
                continue
            }
            if (res == Res.FAILED) {

                fails++
                if (!auto || fails > 3) {
                    if (auto) say("Giving up after 3 failed tries (see LOG)")
                    return
                }
                say("Couldn't play that - retrying ($fails/3)...")
                sleepCancelable(2500)
                continue
            }
            fails = 0
            restarts = 0
            if (killAds) {
                val target = pkg ?: detectGamePackage()
                if (target == null) {
                    say("Level done, but I don't know which app to restart - pick it in the BallSort app")
                    return
                }
                say("Level done - closing the game to skip the ad...")
                sleepCancelable(Speeds.get(this).adWaitMs)
                if (cancel) break
                if (!restartGame(target)) return
                if (auto) {
                    say("Waiting for the game to load...")
                    sleepCancelable(Config.RELAUNCH_WAIT_MS)

                    lookStable(0, Speeds.get(this), 6, 1000, true)
                }
            } else if (auto) {
                say("Next level soon...")
                sleepCancelable(1500)
                lookStable(0, Speeds.get(this), 6, 1000, true)
            }
            if (!auto || cancel) break
        }
        if (cancel) say("Stopped")
    }

    private fun restartLevel(pkg: String?): Boolean {
        val sp = Speeds.get(this)
        val bmp = captureHidden(sp.shotDelayMs)
        if (bmp == null) {
            say("Screenshot failed")
            return false
        }
        val pt = findRestartButton(bmp)
            ?: Pair((bmp.width * 0.27).toInt(), (bmp.height * 0.875).toInt())
        log("restart button at ${pt.first},${pt.second}")
        say("Tapping restart level...")
        tap(pt.first, pt.second, sp.tapMs)
        sleepCancelable(maxOf(2000L, sp.adWaitMs))
        if (cancel) return true
        if (killAds) {
            val target = pkg ?: detectGamePackage()
            if (target == null) {
                say("Don't know which app to restart - pick it in the BallSort app")
                return false
            }
            if (!restartGame(target)) return false
            say("Waiting for the game to load...")
            sleepCancelable(Config.RELAUNCH_WAIT_MS)
        } else {
            sleepCancelable(1500)
        }
        return true
    }

    private fun findRestartButton(bmp: Bitmap): Pair<Int, Int>? {
        val bw = bmp.width
        val bh = bmp.height
        val y0 = (bh * 0.80).toInt()
        val y1 = (bh * 0.93).toInt()
        val rows = y1 - y0
        if (rows <= 0) return null
        val pix = IntArray(bw * rows)
        bmp.getPixels(pix, 0, bw, 0, y0, bw, rows)
        val cc = IntArray(bw)
        val ys = LongArray(bw)
        var y = 0
        while (y < rows) {
            var x = 0
            while (x < bw) {
                val p = pix[y * bw + x]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                if (b >= 190 && r <= 110 && g in 60..170 && b - r >= 110) {
                    cc[x]++
                    ys[x] += y.toLong()
                }
                x += 2
            }
            y += 2
        }
        var start = -1
        var last = -1
        var gap = 0
        var x = 0
        while (x <= bw) {
            val on = x < bw && cc[x] >= 8
            if (on) {
                if (start < 0) start = x
                last = x
                gap = 0
            } else if (start >= 0) {
                gap += 2
                if (gap > 8 || x >= bw) {
                    val width = last - start
                    if (width >= bw * 0.12 && width <= bw * 0.30) {
                        var n = 0L
                        var sy = 0L
                        for (i in start..last) {
                            n += cc[i]
                            sy += ys[i]
                        }
                        if (n > 0) return Pair((start + last) / 2, y0 + (sy / n).toInt())
                    }
                    start = -1
                }
            }
            x += 2
        }
        return null
    }

    private fun restartGame(pkg: String): Boolean {
        say("Closing the game...")
        performGlobalAction(GLOBAL_ACTION_HOME)
        sleepCancelable(1500)
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        for (n in 1..2) {
            try {
                am.killBackgroundProcesses(pkg)
            } catch (e: Exception) {
                log("kill failed: " + e.message)
            }
            sleepCancelable(700)
        }
        val i = packageManager.getLaunchIntentForPackage(pkg)
        if (i == null) {
            say("Can't reopen the game ($pkg)")
            return false
        }
        if (!Settings.canDrawOverlays(this)) {
            log("WARNING: 'Display over other apps' is off - Android may refuse to reopen the game")
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return try {
            startActivity(i)
            say("Game reopened")
            true
        } catch (e: Exception) {
            say("Can't reopen the game - allow 'Display over other apps' in the BallSort app")
            log("launch failed: " + e)
            false
        }
    }

    private fun look(capHint: Int, sp: Speed): Look {
        val bmp = captureHidden(sp.shotDelayMs) ?: return Look(false, null)
        val board = try {
            Vision.read(bmp, capHint)
        } catch (e: Exception) {
            log("read error: " + e)
            null
        }
        val next = try {
            Vision.findNext(bmp)
        } catch (e: Exception) {
            null
        }
        return Look(true, board, next)
    }

    private fun lookStable(capHint: Int, sp: Speed, attempts: Int, waitMs: Long, tapNext: Boolean = false): Look {
        var last = Look(false, null)
        for (i in 0 until attempts) {
            if (cancel) break
            last = look(capHint, sp)
            val nx = last.next
            if (tapNext && nx != null) {
                say("Level complete - tapping Next...")
                tap(nx.first, nx.second, sp.tapMs)
                sleepCancelable(1800)
                continue
            }
            val b = last.board
            if (last.shotOk && b != null && b.balanced) return last
            if (i < attempts - 1) {
                say("Waiting for the board (${i + 1}/$attempts)...")
                sleepCancelable(waitMs)
            }
        }
        return last
    }

    private fun doMove(board: Board, mv: IntArray, sp: Speed): Boolean {
        val a = board.taps[mv[0]]
        val b = board.taps[mv[1]]
        if (!tap(a.first, a.second, sp.tapMs)) return false
        Thread.sleep(sp.tapGapMs)
        return tap(b.first, b.second, sp.tapMs)
    }

    private fun playLevel(dry: Boolean): Res {
        say("Reading board...")
        var sp = Speeds.get(this)
        val l0 = lookStable(0, sp, 10, 1000, !dry)
        if (!l0.shotOk) {
            say("Screenshot failed")
            return Res.FAILED
        }
        var board: Board = l0.board ?: run {
            say("Can't read the board")
            return Res.FAILED
        }
        val levelCap = board.cap
        var plan: List<IntArray> = emptyList()
        var idx = 0
        var expected = ""
        var replans = 0
        var focused = false
        val visited = HashSet<String>()
        var deselects = 0
        var hiddenMoves = 0

        while (!cancel) {
            sp = Speeds.get(this)
            logBoard(board)

            if (board.selected < 0) {
                deselects = 0
            } else if (!dry) {
                deselects++
                if (deselects > 5) {
                    say("Can't put the selected ball back")
                    return Res.FAILED
                }
                say("Ball left selected - putting it back...")
                log("lifted ball in tube ${board.selected + 1}; putting it back (try $deselects)")

                val tp = if (deselects % 2 == 1) board.taps[board.selected] else board.safe
                tap(tp.first, tp.second, sp.tapMs)
                sleepCancelable(sp.moveWaitMs + 200)
                val again = look(levelCap, sp)
                val rb = again.board
                if (!again.shotOk || rb == null) {
                    say("Board unreadable after putting the ball back")
                    return Res.FAILED
                }
                board = rb
                continue
            }
            if (Solver.isSolved(board.state, board.cap)) {
                say("Level solved")
                return Res.DONE
            }
            if (!board.balanced && !dry) {

                val again = lookStable(levelCap, sp, 4, 600)
                val rb = again.board
                if (rb != null && rb.balanced) {
                    board = rb
                    continue
                }
                say("Colours unclear - use DRY to check")
                return Res.FAILED
            }

            var projected: List<List<Int>>

            if (board.hasHidden) {

                val hid = board.state.sumOf { t -> t.count { it < 0 } }
                if (dry) {
                    say("OK (hidden level): ${board.state.size} tubes, $hid hidden balls - plays move by move")
                    return Res.DONE
                }
                plan = emptyList()
                idx = 0
                if (!focused) {
                    tap(board.safe.first, board.safe.second, sp.tapMs)
                    sleepCancelable(600)
                    focused = true
                }
                hiddenMoves++
                if (hiddenMoves > maxHiddenMoves) {
                    say("Too many moves without finishing")
                    return Res.RESTART
                }
                say("Hidden level ($hid left) - thinking...")
                log(HiddenPlanner.describe(board.state, board.cap))
                visited.add(Solver.canonical(board.state))
                val ranked = HiddenPlanner.rank(board.state, board.cap)
                var mv: IntArray? = null
                for (c in ranked) {
                    if (visited.add(Solver.canonical(Solver.applyMove(board.state, c)))) {
                        mv = c
                        break
                    }
                }
                if (mv == null) {
                    say("Stuck - no new move to try")
                    return Res.RESTART
                }
                log("hidden-level move: ${mv[0] + 1}>${mv[1] + 1}")
                say("Move ${mv[0] + 1} > ${mv[1] + 1} ($hid hidden)")
                if (cancel) break
                if (!doMove(board, mv, sp)) {
                    say("Tap failed")
                    return Res.FAILED
                }
                projected = Solver.applyMove(board.state, mv)
            } else {

                if (plan.isEmpty() || idx >= plan.size || Solver.canonical(board.state) != expected) {
                    if (plan.isNotEmpty()) {
                        replans++
                        log("board differs from the plan - replanning ($replans)")
                        if (replans > Config.MAX_REPLANS) {
                            say("Lost track of the board")
                            return Res.FAILED
                        }
                    }
                    val sol = Solver.solve(board.state, board.cap)
                    if (sol == null) {
                        say("No solution found")
                        return Res.RESTART
                    }
                    plan = sol
                    idx = 0
                    val info = "${board.state.size} tubes, ${board.palette.size} colours, ${sol.size} moves"
                    log("plan: " + sol.joinToString(" ") { "${it[0] + 1}>${it[1] + 1}" })
                    if (dry) {
                        say((if (board.balanced) "OK: " else "WARNING colours: ") + info)
                        return Res.DONE
                    }
                    say("Playing: $info")
                    if (!focused) {
                        tap(board.safe.first, board.safe.second, sp.tapMs)
                        sleepCancelable(600)
                        focused = true
                    }
                } else {
                    replans = 0
                }

                projected = board.state
                var done = 0
                while (idx < plan.size && done < sp.verifyEvery && !cancel) {
                    val mv = plan[idx]
                    say("Move ${idx + 1}/${plan.size}")
                    if (!doMove(board, mv, sp)) {
                        say("Tap failed")
                        return Res.FAILED
                    }
                    projected = Solver.applyMove(projected, mv)
                    idx++
                    done++
                    if (idx < plan.size && done < sp.verifyEvery) Thread.sleep(sp.moveWaitMs)
                }
                if (cancel) break
                expected = Solver.canonical(projected)
            }

            Thread.sleep(sp.moveWaitMs)
            val lk = look(levelCap, sp)
            if (!lk.shotOk) {
                say("Screenshot failed")
                return Res.FAILED
            }
            val nb = lk.board

            if (lk.next != null ||
                (Solver.isSolved(projected, board.cap) && (nb == null || !nb.balanced))
            ) {
                say("Level finished")
                return Res.DONE
            }
            if (nb == null) {
                say("Board unreadable mid-level (popup?)")
                return Res.FAILED
            }
            board = nb
        }
        return Res.STOPPED
    }

    private fun captureHidden(delayMs: Long): Bitmap? {
        setOverlayVisible(false)
        try {
            Thread.sleep(delayMs)
            return capture()
        } finally {
            setOverlayVisible(true)
        }
    }

    private fun capture(): Bitmap? {
        val latch = CountDownLatch(1)
        var result: Bitmap? = null
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(screenshot: ScreenshotResult) {
                try {
                    val hw = Bitmap.wrapHardwareBuffer(screenshot.hardwareBuffer, screenshot.colorSpace)
                    result = hw?.copy(Bitmap.Config.ARGB_8888, false)
                    screenshot.hardwareBuffer.close()
                } catch (e: Exception) {
                }
                latch.countDown()
            }

            override fun onFailure(errorCode: Int) {
                latch.countDown()
            }
        })
        latch.await(5, TimeUnit.SECONDS)
        return result
    }

    private fun tap(x: Int, y: Int, durMs: Long): Boolean {
        val path = Path()
        path.moveTo(x.toFloat(), y.toFloat())
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durMs))
            .build()
        val latch = CountDownLatch(1)
        var ok = false
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                ok = true
                latch.countDown()
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                latch.countDown()
            }
        }, null)
        if (!accepted) return false
        latch.await(2, TimeUnit.SECONDS)
        return ok
    }
}
