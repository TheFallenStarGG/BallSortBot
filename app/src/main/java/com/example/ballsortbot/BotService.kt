package com.example.ballsortbot

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

/**
 * Accessibility backend host. Owns the floating panel (on the real screen) and a BotEngine.
 * The Shizuku mode is hosted by BotForegroundService instead; this service is then only
 * used as an optional fallback.
 */
class BotService : AccessibilityService(), BotEngine.Host, ControlPanel.Actions {

    companion object {
        @Volatile var instance: BotService? = null
            private set
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var engine: BotEngine
    private var panel: ControlPanel? = null
    @Volatile private var lastStatus = "Ready"
    @Volatile private var lastPkg: String? = null

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        main.post { syncPanel() }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        engine = BotEngine(this, this)
        getSharedPreferences("ballsort", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefListener)
        syncPanel()
    }

    /** The on-screen panel belongs to the Accessibility backend only (Shizuku has its own). */
    private fun syncPanel() {
        val want = BackendPrefs.get(this) == BackendKind.ACCESSIBILITY
        if (want && panel == null) {
            val p = ControlPanel(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, this)
            p.setStatus(lastStatus)
            panel = p
            p.start()
        } else if (!want && panel != null) {
            panel?.stop()
            panel = null
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        panel?.poke()
        val p = event?.packageName?.toString() ?: return
        if (usable(p)) lastPkg = p
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        try {
            getSharedPreferences("ballsort", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(prefListener)
        } catch (e: Exception) {
        }
        if (::engine.isInitialized) engine.stop()
        panel?.stop()
        panel = null
        return super.onUnbind(intent)
    }

    // ---- used by AccessibilityBackend -------------------------------------------------

    private fun usable(p: String?): Boolean =
        p != null && p != packageName && p != "com.android.systemui" &&
            !p.contains("inputmethod") && !p.contains("launcher")

    /** Package of the app currently on screen (ignores this app, system UI, keyboards, launchers). */
    fun foregroundPackage(): String? {
        val p = rootInActiveWindow?.packageName?.toString()
        if (usable(p)) return p
        try {
            for (w in windows) {
                val pk = w.root?.packageName?.toString()
                if (usable(pk)) return pk
            }
        } catch (e: Exception) {
            Log.d("BallSort", "window scan failed: " + e.message)
        }
        return null
    }

    fun detectGamePackage(): String? {
        GameApp.get(this)?.let { return it }
        return foregroundPackage() ?: lastPkg
    }

    fun setOverlayVisible(visible: Boolean) {
        panel?.setVisibleForCapture(visible)
        BotForegroundService.instance?.setPanelVisibleForCapture(visible)
    }

    fun goHome() {
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    // ---- BotEngine.Host ------------------------------------------------------------

    override fun status(text: String) {
        lastStatus = text
        panel?.setStatus(text)
    }

    override fun running(on: Boolean) {
        if (!on) setOverlayVisible(true)
    }

    override fun backend(kind: BackendKind): Backend? = when (kind) {
        BackendKind.ACCESSIBILITY ->
            AccessibilityBackend(this, BackendPrefs.get(this) == BackendKind.SHIZUKU)
        BackendKind.SHIZUKU -> Backends.shizuku(this)
    }

    override fun alert(title: String, text: String) {
        Notifier.alert(this, title, text)
    }

    // ---- ControlPanel.Actions -----------------------------------------------------------

    override fun solve() = engine.start(false, false)
    override fun auto() = engine.start(false, true)
    override fun dry() = engine.start(true, false)
    override fun stop() = engine.stop()
    override fun logText(): String = engine.logText()
    override fun killAds(): Boolean = engine.killAds
    override fun setKillAds(on: Boolean) {
        engine.killAds = on
    }
}
