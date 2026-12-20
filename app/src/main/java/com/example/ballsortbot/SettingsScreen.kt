package com.example.ballsortbot

import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class SettingsScreen(private val act: MainActivity) : ScrollView(act) {
    private val content = LinearLayout(act)
    private val modeRows = ArrayList<LinearLayout>()
    private val modeMarks = ArrayList<TextView>()
    private val shizukuCard = act.card()
    private val shizukuDot = LinearLayout(act)
    private val shizukuText = act.body("")
    private val speedBlurb = act.body("")
    private val gameName = act.label("", 15.5f, Sky.TEXT, "sans-serif-medium")
    private val gameSub = act.body("")
    private val gameIcon = ImageView(act)
    private val goalValue = act.label("", 30f, Sky.GOLD, "sans-serif-black")
    private lateinit var slider: StepSlider
    private lateinit var panelSwitch: StarSwitch
    private lateinit var goalSwitch: StarSwitch

    init {
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        content.orientation = LinearLayout.VERTICAL
        addView(content, LayoutParams(MATCH, WRAP))
        content.addView(act.bigTitle("Settings", 28f))
        content.addView(act.body("Tune how Nova plays."), lin(WRAP, WRAP).margins(0, dp(4), 0, dp(18)))
        buildMode()
        buildShizuku()
        buildSpeed()
        buildGoal()
        buildGame()
        buildPanel()
        buildTrouble()
        setOnScrollChangeListener { _, _, y, _, _ -> act.starfield.drift = y.toFloat() }
    }

    fun applyInsets(top: Int, bottom: Int) {
        content.setPadding(dp(20), top + dp(14), dp(20), bottom + dp(116))
    }

    private fun gap(v: View) {
        content.addView(v, lin(MATCH, WRAP).margins(0, 0, 0, dp(14)))
    }

    private fun optionRow(title: String, sub: String): LinearLayout {
        val r = LinearLayout(act)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(14), dp(14), dp(14), dp(14))
        val mark = act.label("\u2605", 22f, Sky.GOLD)
        mark.gravity = Gravity.CENTER
        r.addView(mark, lin(dp(30), WRAP))
        val col = LinearLayout(act)
        col.orientation = LinearLayout.VERTICAL
        col.addView(act.heading(title))
        col.addView(act.body(sub), lin(WRAP, WRAP).margins(0, dp(3), 0, 0))
        r.addView(col, lin(0, WRAP, 1f).margins(dp(8), 0, 0, 0))
        modeMarks.add(mark)
        return r
    }

    private fun buildMode() {
        val c = act.card()
        c.addView(act.sectionTitle("Mode"))
        val a = optionRow("Accessibility", "Plays on your visible screen with floating buttons.")
        val s = optionRow("Shizuku", "Plays in the background on a hidden virtual display.")
        modeRows.add(a)
        modeRows.add(s)
        c.addView(a, lin(MATCH, WRAP).margins(0, dp(12), 0, dp(8)))
        c.addView(s, lin(MATCH, WRAP))
        a.bounceClick { pickMode(BackendKind.ACCESSIBILITY) }
        s.bounceClick { pickMode(BackendKind.SHIZUKU) }
        gap(c)
        paintModes(false)
    }

    private fun paintModes(animate: Boolean) {
        val shz = BackendPrefs.get(act) == BackendKind.SHIZUKU
        for ((i, r) in modeRows.withIndex()) {
            val sel = (i == 1) == shz
            r.background = if (sel) gradRect(0x553A2C9E, 0x33241A66, dpf(18f), Sky.STROKE_HI, dp(1))
            else roundRect(0x11FFFFFF, dpf(18f), Sky.STROKE, dp(1))
            modeMarks[i].text = if (sel) "\u2605" else "\u2606"
            modeMarks[i].setTextColor(if (sel) Sky.GOLD else Sky.DIM)
            if (animate && sel) modeMarks[i].pulse()
        }
    }

    private fun pickMode(k: BackendKind) {
        if (BackendPrefs.get(act) == k) return
        BackendPrefs.set(act, k)
        paintModes(true)
        syncShizukuCard(true)
    }

    private fun buildShizuku() {
        shizukuCard.addView(act.sectionTitle("Shizuku"))
        val row = LinearLayout(act)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        shizukuDot.orientation = LinearLayout.HORIZONTAL
        row.addView(shizukuDot)
        row.addView(shizukuText, lin(0, WRAP, 1f).margins(dp(12), 0, 0, 0))
        shizukuCard.addView(row, lin(MATCH, WRAP).margins(0, dp(12), 0, dp(12)))
        val btns = LinearLayout(act)
        btns.orientation = LinearLayout.HORIZONTAL
        btns.addView(act.ghostPill("Open Shizuku") { Readiness.openShizuku(act) }, lin(0, WRAP, 1f).margins(0, 0, dp(6), 0))
        btns.addView(act.ghostPill("Allow permission") { act.fixShizuku() }, lin(0, WRAP, 1f).margins(dp(6), 0, 0, 0))
        shizukuCard.addView(btns, lin(MATCH, WRAP))
        gap(shizukuCard)
        syncShizukuCard(false)
    }

    private fun syncShizukuCard(animate: Boolean) {
        val shz = BackendPrefs.get(act) == BackendKind.SHIZUKU
        val ok = Readiness.shizukuReady(act)
        shizukuDot.removeAllViews()
        shizukuDot.addView(act.statusDot(ok))
        shizukuText.text = if (!Readiness.shizukuInstalled(act)) "Shizuku is not installed yet."
        else ShizukuLink.describe(ShizukuLink.state())
        val was = shizukuCard.visibility
        shizukuCard.visibility = if (shz) View.VISIBLE else View.GONE
        if (animate && shz && was != View.VISIBLE) shizukuCard.popIn(0L, 14)
    }

    private fun buildSpeed() {
        val c = act.card()
        c.addView(act.sectionTitle("Speed"))
        slider = StepSlider(act, Speeds.all.map { it.label })
        slider.select(Speeds.index(act), false)
        slider.onSelect = { i ->
            Speeds.set(act, i)
            showBlurb()
            speedBlurb.pulse()
        }
        c.addView(slider, lin(MATCH, WRAP).margins(0, dp(10), 0, 0))
        c.addView(speedBlurb, lin(MATCH, WRAP).margins(0, dp(4), 0, dp(8)))
        c.addView(
            act.label("Faster means less waiting between taps. If the game misses taps, go one step slower. You can also change it live from the SPEED chip on the floating panel.", 12f, Sky.DIM),
            lin(MATCH, WRAP)
        )
        showBlurb()
        gap(c)
    }

    private fun showBlurb() {
        val sp = Speeds.get(act)
        speedBlurb.text = sp.label + ": " + sp.blurb
        speedBlurb.setTextColor(Sky.TEXT)
    }

    private fun buildGoal() {
        val c = act.card()
        c.addView(act.sectionTitle("Level goal"))
        c.addView(
            act.body("AUTO stops by itself once the game shows this many levels past the one it started on. The bot reads the level number on screen, so a level that only looked finished never counts."),
            lin(MATCH, WRAP).margins(0, dp(10), 0, dp(12))
        )
        goalValue.gravity = Gravity.CENTER
        c.addView(goalValue, lin(MATCH, WRAP).margins(0, dp(4), 0, dp(14)))
        val row = LinearLayout(act)
        row.orientation = LinearLayout.HORIZONTAL
        row.addView(act.ghostPill("-10") { stepGoal(-10) }, lin(0, WRAP, 1f).margins(0, 0, dp(4), 0))
        row.addView(act.ghostPill("-1") { stepGoal(-1) }, lin(0, WRAP, 1f).margins(dp(4), 0, dp(4), 0))
        row.addView(act.ghostPill("+1") { stepGoal(1) }, lin(0, WRAP, 1f).margins(dp(4), 0, dp(4), 0))
        row.addView(act.ghostPill("+10") { stepGoal(10) }, lin(0, WRAP, 1f).margins(dp(4), 0, 0, 0))
        c.addView(row, lin(MATCH, WRAP))
        val sw = LinearLayout(act)
        sw.orientation = LinearLayout.HORIZONTAL
        sw.gravity = Gravity.CENTER_VERTICAL
        val col = LinearLayout(act)
        col.orientation = LinearLayout.VERTICAL
        col.addView(act.heading("No limit"))
        col.addView(act.body("Keep going until you press STOP."), lin(WRAP, WRAP).margins(0, dp(3), 0, 0))
        sw.addView(col, lin(0, WRAP, 1f).margins(0, 0, dp(12), 0))
        goalSwitch = StarSwitch(act)
        goalSwitch.setChecked(!LevelLimit.enabled(act), false)
        goalSwitch.onChange = { on ->
            LevelLimit.setEnabled(act, !on)
            showGoal()
        }
        sw.addView(goalSwitch)
        c.addView(sw, lin(MATCH, WRAP).margins(0, dp(16), 0, 0))
        gap(c)
        showGoal()
    }

    private fun stepGoal(d: Int) {
        LevelLimit.setCount(act, LevelLimit.count(act) + d)
        showGoal()
        goalValue.pulse()
    }

    private fun showGoal() {
        val on = LevelLimit.enabled(act)
        val n = LevelLimit.count(act)
        goalValue.text = if (!on) "No limit" else if (n == 1) "1 level" else "$n levels"
        goalValue.setTextColor(if (on) Sky.GOLD else Sky.DIM)
    }

    private fun buildGame() {
        val c = act.card()
        c.addView(act.sectionTitle("Game app"))
        val row = LinearLayout(act)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.addView(gameIcon, lin(dp(46), dp(46)))
        val col = LinearLayout(act)
        col.orientation = LinearLayout.VERTICAL
        col.addView(gameName)
        col.addView(gameSub, lin(WRAP, WRAP).margins(0, dp(3), 0, 0))
        row.addView(col, lin(0, WRAP, 1f).margins(dp(14), 0, dp(8), 0))
        row.addView(act.ghostPill("Choose") { act.pickGame { syncGame() } })
        c.addView(row, lin(MATCH, WRAP).margins(0, dp(12), 0, 0))
        gap(c)
        syncGame()
    }

    fun syncGame() {
        val pkg = GameApp.get(act)
        val name = Readiness.gameName(act)
        gameName.text = name ?: "Auto-detect"
        gameSub.text = if (name == null) "Uses whatever game is open" else "Closed and reopened to skip ads"
        if (pkg != null) {
            try {
                gameIcon.setImageDrawable(act.packageManager.getApplicationIcon(pkg))
                gameIcon.background = null
            } catch (e: Exception) {
                gameIcon.setImageDrawable(null)
                gameIcon.background = gradRect(Sky.VIOLET, Sky.VIOLET_DEEP, dpf(14f))
            }
        } else {
            gameIcon.setImageDrawable(null)
            gameIcon.background = gradRect(Sky.VIOLET, Sky.VIOLET_DEEP, dpf(14f))
        }
    }

    private fun buildPanel() {
        val c = act.card()
        val row = LinearLayout(act)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val col = LinearLayout(act)
        col.orientation = LinearLayout.VERTICAL
        col.addView(act.heading("Floating panel"))
        col.addView(act.body("Show the control panel over other apps in Shizuku mode."), lin(WRAP, WRAP).margins(0, dp(4), 0, 0))
        row.addView(col, lin(0, WRAP, 1f).margins(0, 0, dp(12), 0))
        panelSwitch = StarSwitch(act)
        panelSwitch.setChecked(BackendPrefs.panelEnabled(act), false)
        panelSwitch.onChange = { on -> BackendPrefs.setPanelEnabled(act, on) }
        row.addView(panelSwitch)
        c.addView(row)
        gap(c)
    }

    private fun buildTrouble() {
        val c = act.card()
        c.addView(act.sectionTitle("Troubleshooting"))
        val a = act.ghostPill("Replay setup guide") { act.openGuide() }
        val b = act.ghostPill("Accessibility settings") { Readiness.openAccessibility(act) }
        val d = act.ghostPill("App info (allow restricted settings)") { Readiness.openAppInfo(act) }
        val e = act.ghostPill("Notification settings") { Readiness.openNotificationSettings(act) }
        for (v in listOf<View>(a, b, d, e)) c.addView(v, lin(MATCH, WRAP).margins(0, dp(10), 0, 0))
        gap(c)
    }

    fun refresh() {
        slider.select(Speeds.index(act), false)
        showBlurb()
        paintModes(false)
        syncShizukuCard(false)
        syncGame()
        panelSwitch.setChecked(BackendPrefs.panelEnabled(act), false)
        goalSwitch.setChecked(!LevelLimit.enabled(act), false)
        showGoal()
    }

    fun onShow() {
        refresh()
        content.staggerIn(0L, 70L)
    }
}
