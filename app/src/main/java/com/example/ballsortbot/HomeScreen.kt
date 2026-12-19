package com.example.ballsortbot

import android.animation.ValueAnimator
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class HomeScreen(private val act: MainActivity) : ScrollView(act) {
    private val handler = Handler(Looper.getMainLooper())
    private val content = LinearLayout(act)
    private val mascot = StarMascot(act)
    private val bubble = SpeechBubble(act)
    private lateinit var mainBtn: TextView
    private lateinit var autoBtn: TextView
    private lateinit var dryBtn: TextView
    private lateinit var serviceSwitch: StarSwitch
    private lateinit var serviceSub: TextView
    private val checklist = act.card()
    private val barFill = View(act)
    private val checkCount = act.label("", 13f, Sky.GOLD, "sans-serif-black")
    private val checkRows = LinearLayout(act)
    private var mainBg: GradientDrawable? = null
    private var halo: ValueAnimator? = null
    private var lastStatus = ""
    private var lastRunning = false
    private var lastSig = ""
    private var lastTalk = 0L
    private var tipIndex = 0
    private var greeted = false

    private val tips = listOf(
        "Tip: run DRY first. It reads the board and solves it without tapping.",
        "If the game misses taps, go one speed step slower in Settings.",
        "Hidden levels are played one move at a time, because every move can reveal a ball.",
        "Shizuku mode lets me play on a hidden screen while you use your phone.",
        "Tap me. I like it.",
        "AUTO keeps going level after level until you press STOP."
    )

    private val busListener = StarBus.Listener { onBus() }

    private val tick = object : Runnable {
        override fun run() {
            refreshChecklist()
            syncService()
            idleLife()
            handler.postDelayed(this, 1000)
        }
    }

    init {
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        content.orientation = LinearLayout.VERTICAL
        addView(content, LayoutParams(MATCH, WRAP))
        buildHeader()
        buildHero()
        buildControls()
        buildService()
        buildChecklist()
        setOnScrollChangeListener { _, _, y, _, _ -> act.starfield.drift = y.toFloat() }
    }

    fun applyInsets(top: Int, bottom: Int) {
        content.setPadding(dp(20), top + dp(14), dp(20), bottom + dp(116))
    }

    private fun buildHeader() {
        val row = LinearLayout(act)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val col = LinearLayout(act)
        col.orientation = LinearLayout.VERTICAL
        col.addView(act.bigTitle("BallSort Bot", 28f))
        col.addView(act.label("Solving puzzles by starlight", 13f, Sky.GOLD, "sans-serif-medium"), lin(WRAP, WRAP).margins(0, dp(4), 0, 0))
        row.addView(col, lin(0, WRAP, 1f))
        row.addView(act.ghostPill("Guide me") { act.openGuide() })
        content.addView(row, lin(MATCH, WRAP))
    }

    private fun buildHero() {
        val box = LinearLayout(act)
        box.orientation = LinearLayout.VERTICAL
        box.addView(mascot, lin(MATCH, dp(210)))
        bubble.onTalking = { mascot.talking = it }
        box.addView(bubble, lin(MATCH, WRAP).margins(0, dp(-6), 0, 0))
        content.addView(box, lin(MATCH, WRAP).margins(0, dp(4), 0, dp(16)))
    }

    private fun buildControls() {
        val c = act.card()
        mainBtn = act.pill("SOLVE LEVEL", Sky.GOLD, Sky.GOLD_DEEP, Sky.INK, 17f) {
            if (StarBus.running) act.send(BotForegroundService.ACTION_STOP) else act.send(BotForegroundService.ACTION_SOLVE)
        }
        c.addView(mainBtn, lin(MATCH, WRAP))
        val row = LinearLayout(act)
        row.orientation = LinearLayout.HORIZONTAL
        autoBtn = act.pill("AUTO", Sky.VIOLET, Sky.VIOLET_DEEP) { if (!StarBus.running) act.send(BotForegroundService.ACTION_AUTO) }
        dryBtn = act.pill("DRY RUN", Sky.BLUE, 0xFF2548A8.toInt()) { if (!StarBus.running) act.send(BotForegroundService.ACTION_DRY) }
        row.addView(autoBtn, lin(0, WRAP, 1f).margins(0, 0, dp(6), 0))
        row.addView(dryBtn, lin(0, WRAP, 1f).margins(dp(6), 0, 0, 0))
        c.addView(row, lin(MATCH, WRAP).margins(0, dp(12), 0, 0))
        content.addView(c, lin(MATCH, WRAP).margins(0, 0, 0, dp(14)))
        applyRunning()
    }

    private fun buildService() {
        val c = act.card()
        val row = LinearLayout(act)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val col = LinearLayout(act)
        col.orientation = LinearLayout.VERTICAL
        col.addView(act.heading("Background service"))
        serviceSub = act.body("Keeps the bot alive while you use other apps")
        col.addView(serviceSub, lin(WRAP, WRAP).margins(0, dp(4), 0, 0))
        row.addView(col, lin(0, WRAP, 1f).margins(0, 0, dp(12), 0))
        serviceSwitch = StarSwitch(act)
        serviceSwitch.onChange = { on -> act.toggleService(on) }
        row.addView(serviceSwitch)
        c.addView(row)
        content.addView(c, lin(MATCH, WRAP).margins(0, 0, 0, dp(14)))
    }

    private fun buildChecklist() {
        val head = LinearLayout(act)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(act.sectionTitle("Launch checklist"), lin(0, WRAP, 1f))
        head.addView(checkCount)
        checklist.addView(head)
        val track = FrameLayout(act)
        track.background = roundRect(0x22FFFFFF, dpf(6f))
        barFill.background = gradRect(Sky.GOLD, Sky.GOLD_DEEP, dpf(6f), 0, 0, GradientDrawable.Orientation.LEFT_RIGHT)
        barFill.pivotX = 0f
        barFill.scaleX = 0f
        track.addView(barFill, FrameLayout.LayoutParams(MATCH, MATCH))
        checklist.addView(track, lin(MATCH, dp(6)).margins(0, dp(12), 0, dp(6)))
        checkRows.orientation = LinearLayout.VERTICAL
        checklist.addView(checkRows, lin(MATCH, WRAP))
        content.addView(checklist, lin(MATCH, WRAP))
    }

    private data class Item(val name: String, val ok: Boolean, val fix: String, val action: () -> Unit)

    private fun items(): List<Item> {
        val list = ArrayList<Item>()
        if (BackendPrefs.get(act) == BackendKind.SHIZUKU) {
            list.add(Item("Shizuku running and allowed", Readiness.shizukuReady(act), "Fix") { act.fixShizuku() })
        } else {
            list.add(Item("Accessibility service on", Readiness.accessibility(act), "Turn on") { Readiness.openAccessibility(act) })
        }
        list.add(Item("Display over other apps", Readiness.overlay(act), "Allow") { Readiness.openOverlay(act) })
        list.add(Item("Notifications", Readiness.notifications(act), "Allow") { act.fixNotifications() })
        return list
    }

    private fun refreshChecklist() {
        val its = items()
        val sig = its.joinToString("") { if (it.ok) "1" else "0" } + BackendPrefs.get(act).name
        if (sig == lastSig) return
        val first = lastSig.isEmpty()
        lastSig = sig
        checkRows.removeAllViews()
        var done = 0
        for (it in its) {
            if (it.ok) done++
            val r = LinearLayout(act)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            r.setPadding(0, dp(8), 0, dp(8))
            r.addView(act.statusDot(it.ok))
            val t = act.label(it.name, 14.5f, if (it.ok) Sky.TEXT else Sky.DIM, "sans-serif-medium")
            r.addView(t, lin(0, WRAP, 1f).margins(dp(12), 0, dp(8), 0))
            if (!it.ok) r.addView(act.ghostPill(it.fix) { it.action() })
            else r.addView(act.label("\u2713", 16f, Sky.MINT, "sans-serif-black"))
            checkRows.addView(r, lin(MATCH, WRAP))
        }
        checkCount.text = "$done/${its.size}"
        barFill.animate().cancel()
        barFill.animate().scaleX(done.toFloat() / its.size).setDuration(if (first) 700 else 450)
            .setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
        if (!first) checkCount.pulse()
    }

    private fun syncService() {
        val on = BotForegroundService.isRunning()
        if (serviceSwitch.checked != on) serviceSwitch.setChecked(on, true)
        serviceSub.text = if (on) "Running. The star is on watch." else "Keeps the bot alive while you use other apps"
    }

    private fun applyRunning() {
        val run = StarBus.running
        val bg = if (run) gradRect(Sky.ROSE, Sky.ROSE_DEEP, dpf(40f), 0x88FFFFFF.toInt(), dp(2))
        else gradRect(Sky.GOLD, Sky.GOLD_DEEP, dpf(40f), 0x88FFFFFF.toInt(), dp(2))
        mainBg = bg
        mainBtn.background = bg
        mainBtn.text = if (run) "STOP" else "SOLVE LEVEL"
        mainBtn.setTextColor(if (run) 0xFFFFFFFF.toInt() else Sky.INK)
        autoBtn.animate().alpha(if (run) 0.35f else 1f).setDuration(250).start()
        dryBtn.animate().alpha(if (run) 0.35f else 1f).setDuration(250).start()
    }

    private fun moodFor(st: String, run: Boolean): StarMascot.Mood {
        val low = st.lowercase()
        return when {
            low.contains("giving up") || low.contains("error") || low.contains("unavailable") ||
                low.contains("stuck") || low.contains("no solution") || low.contains("don't know") ||
                low.contains("unsolvable") -> StarMascot.Mood.WORRY
            low.contains("level solved") || low.contains("level finished") ||
                low.contains("level complete") || low.contains("game reopened") -> StarMascot.Mood.CHEER
            run -> StarMascot.Mood.WORK
            else -> StarMascot.Mood.IDLE
        }
    }

    private fun onBus() {
        val st = StarBus.status
        val run = StarBus.running
        if (run != lastRunning) {
            lastRunning = run
            applyRunning()
            if (run) mascot.hop()
        }
        val mood = moodFor(st, run)
        mascot.mood = mood
        if (mood == StarMascot.Mood.CHEER) {
            handler.removeCallbacks(calmDown)
            handler.postDelayed(calmDown, 2600)
        }
        if (st != lastStatus) {
            lastStatus = st
            lastTalk = SystemClock.uptimeMillis()
            if (run) bubble.setInstant(st) else bubble.say(st, 16L)
        }
    }

    private val calmDown = Runnable {
        if (mascot.mood == StarMascot.Mood.CHEER) mascot.mood = if (StarBus.running) StarMascot.Mood.WORK else StarMascot.Mood.IDLE
    }

    private fun idleLife() {
        if (StarBus.running) return
        val now = SystemClock.uptimeMillis()
        if (mascot.mood == StarMascot.Mood.SLEEP) {
            if (now - act.lastTouch < 2500) {
                mascot.mood = StarMascot.Mood.IDLE
                mascot.hop()
                bubble.say("Oh! You're back. I was just resting my eyes.")
                lastTalk = now
            }
            return
        }
        if (now - act.lastTouch > 50000 && mascot.mood == StarMascot.Mood.IDLE) {
            mascot.mood = StarMascot.Mood.SLEEP
            bubble.setInstant("Zzz...")
            return
        }
        if (mascot.mood == StarMascot.Mood.IDLE && now - lastTalk > 16000 && !act.guideOpen()) {
            lastTalk = now
            bubble.say(tips[tipIndex % tips.size])
            tipIndex++
        }
    }

    fun onShow() {
        content.staggerIn(0L, 80L)
        refreshChecklist()
        syncService()
        val ready = items().all { it.ok }
        val text = when {
            StarBus.running -> StarBus.status
            ready -> "Ready when you are! Open your game, then press Solve."
            else -> "A few things still need setting up. Tap Guide me and I'll walk you through it."
        }
        lastTalk = SystemClock.uptimeMillis()
        if (StarBus.running) {
            bubble.setInstant(text)
        } else if (!greeted) {
            greeted = true
            bubble.say(text)
        } else {
            bubble.say(text, 18L)
        }
        onBus()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        StarBus.listen(busListener)
        handler.post(tick)
        val a = ValueAnimator.ofFloat(0.25f, 1f)
        a.duration = 1500
        a.repeatCount = ValueAnimator.INFINITE
        a.repeatMode = ValueAnimator.REVERSE
        a.addUpdateListener {
            val f = it.animatedValue as Float
            val color = if (StarBus.running) 0xFFFF9AB0.toInt() else 0xFFFFF3C4.toInt()
            val alpha = (255 * f).toInt()
            mainBg?.setStroke(dp(2), (alpha shl 24) or (color and 0x00FFFFFF))
        }
        halo = a
        a.start()
    }

    override fun onDetachedFromWindow() {
        StarBus.unlisten(busListener)
        handler.removeCallbacksAndMessages(null)
        halo?.cancel()
        super.onDetachedFromWindow()
    }
}
