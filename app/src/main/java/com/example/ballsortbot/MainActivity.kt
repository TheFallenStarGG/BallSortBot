package com.example.ballsortbot

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.Toast
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    lateinit var starfield: StarfieldView
    private lateinit var root: FrameLayout
    private lateinit var holder: FrameLayout
    private lateinit var home: HomeScreen
    private lateinit var settings: SettingsScreen
    private lateinit var about: AboutScreen
    private lateinit var nav: NavBar
    private lateinit var screens: List<View>
    private var tab = 0
    private var guide: SetupGuide? = null
    private var insetTop = 0
    private var insetBottom = 0
    private var started = false

    @Volatile var lastTouch = SystemClock.uptimeMillis()

    private val shizukuPermListener = Shizuku.OnRequestPermissionResultListener { _, _ ->
        runOnUiThread { externalChange() }
    }
    private val shizukuBinderListener = Shizuku.OnBinderReceivedListener {
        runOnUiThread { externalChange() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setDecorFitsSystemWindows(false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        window.isNavigationBarContrastEnforced = false

        root = FrameLayout(this)
        root.setBackgroundColor(Sky.BG)
        starfield = StarfieldView(this)
        root.addView(starfield, FrameLayout.LayoutParams(MATCH, MATCH))

        holder = FrameLayout(this)
        root.addView(holder, FrameLayout.LayoutParams(MATCH, MATCH))
        home = HomeScreen(this)
        settings = SettingsScreen(this)
        about = AboutScreen(this)
        screens = listOf(home, settings, about)
        for ((i, s) in screens.withIndex()) {
            holder.addView(s, FrameLayout.LayoutParams(MATCH, MATCH))
            s.visibility = if (i == 0) View.VISIBLE else View.GONE
        }

        nav = NavBar(this, listOf("Home", "Settings", "About")) { i -> switchTab(i) }
        val navLp = FrameLayout.LayoutParams(MATCH, dp(68))
        navLp.gravity = Gravity.BOTTOM
        navLp.setMargins(dp(24), 0, dp(24), dp(16))
        root.addView(nav, navLp)

        root.setOnApplyWindowInsetsListener { _, ins ->
            val b = ins.getInsets(WindowInsets.Type.systemBars())
            insetTop = b.top
            insetBottom = b.bottom
            applyInsets()
            ins
        }
        setContentView(root)
        root.requestApplyInsets()

        try {
            Shizuku.addRequestPermissionResultListener(shizukuPermListener)
            Shizuku.addBinderReceivedListenerSticky(shizukuBinderListener)
        } catch (e: Throwable) {
        }

        root.post {
            home.onShow()
            nav.popIn(500L, 40)
            if (!Onboarding.done(this)) openGuide()
        }
    }

    private fun applyInsets() {
        home.applyInsets(insetTop, insetBottom)
        settings.applyInsets(insetTop, insetBottom)
        about.applyInsets(insetTop, insetBottom)
        guide?.applyInsets(insetTop, insetBottom)
        val lp = nav.layoutParams as FrameLayout.LayoutParams
        lp.bottomMargin = insetBottom + dp(14)
        nav.layoutParams = lp
    }

    private fun switchTab(i: Int) {
        if (i == tab) return
        val old = screens[tab]
        val next = screens[i]
        val dir = if (i > tab) 1 else -1
        tab = i
        for (s in screens) {
            if (s !== old && s !== next) {
                s.animate().cancel()
                s.visibility = View.GONE
            }
        }
        old.animate().cancel()
        old.animate().alpha(0f).translationX(-dir * dp(40).toFloat()).setDuration(180).withEndAction {
            if (screens[tab] !== old) old.visibility = View.GONE
        }.start()
        next.animate().cancel()
        next.visibility = View.VISIBLE
        next.alpha = 0f
        next.translationX = dir * dp(40).toFloat()
        next.animate().alpha(1f).translationX(0f).setStartDelay(60).setDuration(340)
            .setInterpolator(DecelerateInterpolator(2f)).start()
        nav.select(i, true)
        when (i) {
            0 -> home.onShow()
            1 -> settings.onShow()
            else -> about.onShow()
        }
    }

    fun openGuide() {
        if (guide != null) return
        val g = SetupGuide(this) {
            guide?.let { root.removeView(it) }
            guide = null
            home.onShow()
        }
        g.applyInsets(insetTop, insetBottom)
        guide = g
        root.addView(g, FrameLayout.LayoutParams(MATCH, MATCH))
        g.begin()
    }

    fun guideOpen(): Boolean = guide != null

    fun send(action: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 3001)
        }
        BotForegroundService.send(this, action)
    }

    fun toggleService(on: Boolean) {
        if (on) send(BotForegroundService.ACTION_START) else BotForegroundService.quit(this)
    }

    fun fixNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 3001)
        } else {
            Readiness.openNotificationSettings(this)
        }
    }

    fun fixShizuku() {
        if (!Readiness.shizukuInstalled(this)) {
            Toast.makeText(this, "Shizuku is not installed", Toast.LENGTH_LONG).show()
            return
        }
        if (ShizukuLink.state() == ShizukuLink.State.NO_PERMISSION) {
            ShizukuLink.requestPermission(2002)
        } else if (ShizukuLink.state() == ShizukuLink.State.READY) {
            Toast.makeText(this, ShizukuLink.describe(ShizukuLink.State.READY), Toast.LENGTH_SHORT).show()
        } else {
            Readiness.openShizuku(this)
        }
    }

    fun pickGame(done: () -> Unit) {
        GamePicker(this) { pkg ->
            GameApp.set(this, pkg)
            done()
        }.show()
    }

    private fun externalChange() {
        guide?.poll()
        settings.refresh()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        externalChange()
    }

    override fun onUserInteraction() {
        lastTouch = SystemClock.uptimeMillis()
    }

    override fun onResume() {
        super.onResume()
        lastTouch = SystemClock.uptimeMillis()
        if (started) externalChange()
        started = true
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        val g = guide
        if (g != null) {
            g.dismiss()
        } else if (tab != 0) {
            switchTab(0)
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(shizukuPermListener)
            Shizuku.removeBinderReceivedListener(shizukuBinderListener)
        } catch (e: Throwable) {
        }
        super.onDestroy()
    }
}
