package com.example.ballsortbot

import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class SetupGuide(private val act: MainActivity, private val onClose: () -> Unit) : FrameLayout(act) {
    private val handler = Handler(Looper.getMainLooper())
    private val mascot = StarMascot(act)
    private val bubble = SpeechBubble(act)
    private val dots = LinearLayout(act)
    private val actions = LinearLayout(act)
    private val column = LinearLayout(act)
    private var order: List<String> = emptyList()
    private var pos = 0
    private var current = ""
    private var busy = false
    private var closed = false
    private var lastKey = ""

    private val tick = object : Runnable {
        override fun run() {
            poll()
            handler.postDelayed(this, 900)
        }
    }

    init {
        setBackgroundColor(0xEA060818.toInt())
        isClickable = true
        val scroll = ScrollView(act)
        scroll.isFillViewport = true
        scroll.isVerticalScrollBarEnabled = false
        column.orientation = LinearLayout.VERTICAL
        column.gravity = Gravity.CENTER_HORIZONTAL
        scroll.addView(column, FrameLayout.LayoutParams(MATCH, MATCH))
        addView(scroll, LayoutParams(MATCH, MATCH))

        val top = LinearLayout(act)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        dots.orientation = LinearLayout.HORIZONTAL
        dots.gravity = Gravity.CENTER_VERTICAL
        top.addView(dots, lin(0, WRAP, 1f))
        val skip = act.label("Skip", 14f, Sky.DIM, "sans-serif-medium")
        skip.setPadding(dp(14), dp(10), dp(4), dp(10))
        skip.bounceClick { finish() }
        top.addView(skip)
        column.addView(top, lin(MATCH, WRAP))

        column.addView(mascot, lin(MATCH, dp(230)).margins(0, dp(8), 0, 0))
        bubble.onTalking = { mascot.talking = it }
        column.addView(bubble, lin(MATCH, WRAP).margins(0, dp(-8), 0, 0))
        actions.orientation = LinearLayout.VERTICAL
        column.addView(actions, lin(MATCH, WRAP).margins(0, dp(22), 0, 0))
    }

    fun applyInsets(top: Int, bottom: Int) {
        column.setPadding(dp(24), top + dp(12), dp(24), bottom + dp(24))
    }

    private fun computeOrder(): List<String> {
        val l = ArrayList<String>()
        l.add("welcome")
        l.add("mode")
        l.add(if (BackendPrefs.get(act) == BackendKind.SHIZUKU) "shizuku" else "access")
        l.add("overlay")
        l.add("notify")
        l.add("game")
        l.add("speed")
        l.add("finish")
        return l
    }

    private fun buildDots() {
        dots.removeAllViews()
        for (i in order.indices) {
            val d = View(act)
            val active = i == pos
            d.background = roundRect(
                if (active) Sky.GOLD else if (i < pos) 0xAAFFA11F.toInt() else 0x33FFFFFF,
                dpf(4f)
            )
            dots.addView(d, lin(if (active) dp(24) else dp(8), dp(8)).margins(0, 0, dp(6), 0))
        }
    }

    fun begin() {
        order = computeOrder()
        go(0)
    }

    private fun autoSkip(id: String): Boolean = when (id) {
        "access" -> Readiness.accessibility(act)
        "shizuku" -> Readiness.shizukuReady(act)
        "overlay" -> Readiness.overlay(act)
        "notify" -> Readiness.notifications(act)
        else -> false
    }

    private fun go(i: Int) {
        order = computeOrder()
        if (i >= order.size) {
            finish()
            return
        }
        pos = i
        current = order[i]
        lastKey = ""
        busy = false
        buildDots()
        if (autoSkip(current)) {
            go(i + 1)
            return
        }
        actions.removeAllViews()
        mascot.mood = StarMascot.Mood.IDLE
        render()
        actions.staggerIn(500L, 90L)
    }

    private fun next() {
        go(pos + 1)
    }

    private fun primary(text: String, onClick: () -> Unit): TextView {
        val b = act.pill(text, Sky.GOLD, Sky.GOLD_DEEP, Sky.INK, 16f, onClick)
        actions.addView(b, lin(MATCH, WRAP).margins(0, 0, 0, dp(10)))
        return b
    }

    private fun ghost(text: String, onClick: () -> Unit): TextView {
        val b = act.ghostPill(text, onClick)
        actions.addView(b, lin(MATCH, WRAP).margins(0, 0, 0, dp(10)))
        return b
    }

    private fun choice(title: String, sub: String, onClick: () -> Unit): LinearLayout {
        val r = LinearLayout(act)
        r.orientation = LinearLayout.VERTICAL
        r.setPadding(dp(18), dp(16), dp(18), dp(16))
        r.background = gradRect(0x553A2C9E, 0x33241A66, dpf(20f), Sky.STROKE_HI, dp(1))
        r.addView(act.heading(title))
        r.addView(act.body(sub), lin(WRAP, WRAP).margins(0, dp(4), 0, 0))
        r.bounceClick(onClick)
        actions.addView(r, lin(MATCH, WRAP).margins(0, 0, 0, dp(12)))
        return r
    }

    private fun render() {
        when (current) {
            "welcome" -> {
                bubble.say("Hi! I'm Nova, the little star who lives in this app. I'll get BallSort Bot ready for you. It takes about a minute.")
                primary("Let's go") { next() }
            }
            "mode" -> {
                bubble.say("First, how should I play for you? You can change your mind later in Settings.")
                choice("Accessibility", "Plays on your visible screen. The easiest way to start.") {
                    BackendPrefs.set(act, BackendKind.ACCESSIBILITY)
                    pickedMode("On your screen, then. Simple and sturdy!")
                }
                choice("Shizuku", "Plays in the background on a hidden screen, so you can keep using your phone.") {
                    BackendPrefs.set(act, BackendKind.SHIZUKU)
                    pickedMode("Background mode! Fancy. Let's wake Shizuku up.")
                }
            }
            "access" -> {
                bubble.say("I need the Accessibility service to see the board and tap for you. Switch me on in the list and I'll wait right here.")
                primary("Open Accessibility settings") { Readiness.openAccessibility(act) }
                ghost("It's greyed out") {
                    bubble.say("Open App info, tap the three dots at the top right, choose Allow restricted settings, then try again.")
                    Readiness.openAppInfo(act)
                }
            }
            "shizuku" -> renderShizuku()
            "overlay" -> {
                bubble.say("Next, I'd love to float my little control panel over your game, and reopen the game after skipping ads. Please allow Display over other apps.")
                primary("Allow it") { Readiness.openOverlay(act) }
                ghost("Skip for now") { next() }
            }
            "notify" -> {
                bubble.say("Want me to tell you when something goes wrong? Notifications also keep my background service happy.")
                primary("Allow notifications") { act.fixNotifications() }
                ghost("Skip for now") { next() }
            }
            "game" -> renderGame()
            "speed" -> {
                bubble.say("How fast should I play? Slower is safer if your game ever misses a tap.")
                val blurb = act.body("")
                val slider = StepSlider(act, Speeds.all.map { it.label })
                slider.select(Speeds.index(act), false)
                val show = {
                    val sp = Speeds.get(act)
                    blurb.text = sp.label + ": " + sp.blurb
                }
                show()
                slider.onSelect = { i ->
                    Speeds.set(act, i)
                    show()
                    mascot.hop()
                }
                val card = act.card()
                card.addView(slider, lin(MATCH, WRAP))
                card.addView(blurb, lin(MATCH, WRAP).margins(0, dp(4), 0, 0))
                actions.addView(card, lin(MATCH, WRAP).margins(0, 0, 0, dp(14)))
                primary("Continue") { next() }
            }
            "finish" -> {
                mascot.mood = StarMascot.Mood.CHEER
                bubble.say("All set! Open your game and press Solve. I'll be right here, cheering you on.")
                primary("Start playing") { finish() }
            }
        }
    }

    private fun pickedMode(line: String) {
        if (busy) return
        busy = true
        mascot.hop()
        bubble.say(line, 18L)
        handler.postDelayed({
            busy = false
            if (!closed) next()
        }, 1700)
    }

    private fun shizukuKey(): String = Readiness.shizukuInstalled(act).toString() + ShizukuLink.state().name

    private fun renderShizuku() {
        lastKey = shizukuKey()
        actions.removeAllViews()
        val installed = Readiness.shizukuInstalled(act)
        val st = ShizukuLink.state()
        when {
            !installed -> {
                bubble.say("Shizuku isn't installed yet. Install it, start it with wireless debugging, then come back to me. Or use Accessibility instead.")
                primary("Open Shizuku") { Readiness.openShizuku(act) }
                ghost("Use Accessibility instead") { switchToAccessibility() }
            }
            st == ShizukuLink.State.NOT_RUNNING -> {
                bubble.say("Shizuku is installed but asleep. Open it and start it with wireless debugging. I'll wait.")
                primary("Open Shizuku") { Readiness.openShizuku(act) }
                ghost("Use Accessibility instead") { switchToAccessibility() }
            }
            st == ShizukuLink.State.TOO_OLD -> {
                bubble.say("Your Shizuku is a bit old. Please update it and come back.")
                primary("Open Shizuku") { Readiness.openShizuku(act) }
            }
            st == ShizukuLink.State.NO_PERMISSION -> {
                bubble.say("Almost there! Let me use Shizuku, then I can play in the background.")
                primary("Allow Shizuku permission") { ShizukuLink.requestPermission(2002) }
            }
            else -> {
                advanceWithCheer("Shizuku is ready. Now I can play from the shadows.")
                return
            }
        }
        actions.staggerIn(450L, 90L)
    }

    private fun switchToAccessibility() {
        BackendPrefs.set(act, BackendKind.ACCESSIBILITY)
        go(pos)
    }

    private fun renderGame() {
        bubble.say("Which app is the game? I'll close and reopen it to skip ads. Auto-detect works too.")
        val name = Readiness.gameName(act)
        val info = act.card()
        info.addView(act.label(if (name == null) "Auto-detect" else name, 16f, Sky.GOLD, "sans-serif-black"))
        info.addView(
            act.body(if (name == null) "Uses whichever game is open." else "Chosen game app."),
            lin(WRAP, WRAP).margins(0, dp(4), 0, 0)
        )
        actions.addView(info, lin(MATCH, WRAP).margins(0, 0, 0, dp(12)))
        ghost("Choose the game") {
            act.pickGame {
                actions.removeAllViews()
                renderGame()
                mascot.hop()
            }
        }
        primary("Continue") { next() }
    }

    private fun advanceWithCheer(msg: String) {
        if (busy) return
        busy = true
        mascot.mood = StarMascot.Mood.CHEER
        bubble.say(msg, 18L)
        handler.postDelayed({
            mascot.mood = StarMascot.Mood.IDLE
            if (!closed) next()
        }, 1900)
    }

    fun poll() {
        if (closed || busy) return
        when (current) {
            "access" -> if (Readiness.accessibility(act)) advanceWithCheer("Yes! I can see now. Thank you!")
            "shizuku" -> {
                if (shizukuKey() != lastKey) renderShizuku()
            }
            "overlay" -> if (Readiness.overlay(act)) advanceWithCheer("Perfect. Now I can float over your game.")
            "notify" -> if (Readiness.notifications(act)) advanceWithCheer("Lovely. I'll shout if anything breaks.")
        }
    }

    fun dismiss() {
        finish()
    }

    private fun finish() {
        if (closed) return
        closed = true
        Onboarding.setDone(act, true)
        handler.removeCallbacksAndMessages(null)
        bubble.cancel()
        animate().alpha(0f).setDuration(350).withEndAction { onClose() }.start()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        alpha = 0f
        animate().alpha(1f).setDuration(350).start()
        mascot.translationY = -dpf(300f)
        mascot.rotation = -35f
        mascot.animate().translationY(0f).rotation(0f).setDuration(900).setStartDelay(150)
            .setInterpolator(OvershootInterpolator(1.4f)).start()
        handler.postDelayed(tick, 900)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacksAndMessages(null)
        bubble.cancel()
        super.onDetachedFromWindow()
    }
}
