package com.example.ballsortbot

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager

/**
 * Hosts the bot for the Shizuku backend. Being a foreground service keeps the app process (and
 * with it the Shizuku user service that owns the virtual display) alive while the screen is off or
 * another app is in front. Controlled from the notification buttons, the app, or the optional panel.
 */
class BotForegroundService : Service(), BotEngine.Host, ControlPanel.Actions {

    companion object {
        const val ACTION_START = "com.example.ballsortbot.START"
        const val ACTION_SOLVE = "com.example.ballsortbot.SOLVE"
        const val ACTION_AUTO = "com.example.ballsortbot.AUTO"
        const val ACTION_DRY = "com.example.ballsortbot.DRY"
        const val ACTION_STOP = "com.example.ballsortbot.STOP"
        const val ACTION_QUIT = "com.example.ballsortbot.QUIT"

        @Volatile var instance: BotForegroundService? = null
            private set

        fun isRunning(): Boolean = instance != null

        fun send(ctx: Context, action: String) {
            ctx.startForegroundService(Intent(ctx, BotForegroundService::class.java).setAction(action))
        }

        fun quit(ctx: Context) {
            ctx.stopService(Intent(ctx, BotForegroundService::class.java))
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var engine: BotEngine
    private var panel: ControlPanel? = null
    @Volatile private var lastStatus = "Ready"
    private var lastNotifyMs = 0L
    private var notifyPending = false

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        main.post { syncPanel() }
    }

    private val notifyRunnable = Runnable {
        notifyPending = false
        lastNotifyMs = SystemClock.uptimeMillis()
        Notifier.updateStatus(this, lastStatus)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        Notifier.ensureChannels(this)
        engine = BotEngine(this, this)
        getSharedPreferences("ballsort", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefListener)
        goForeground()
        syncPanel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        when (intent?.action) {
            ACTION_SOLVE -> engine.start(false, false)
            ACTION_AUTO -> engine.start(false, true)
            ACTION_DRY -> engine.start(true, false)
            ACTION_STOP -> engine.stop()
            ACTION_QUIT -> stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        instance = null
        main.removeCallbacks(notifyRunnable)
        try {
            getSharedPreferences("ballsort", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(prefListener)
        } catch (e: Exception) {
        }
        if (::engine.isInitialized) engine.stop()
        panel?.stop()
        panel = null
        try {
            ShizukuLink.disconnect()
        } catch (e: Throwable) {
        }
        super.onDestroy()
    }

    private fun goForeground() {
        try {
            val n = Notifier.status(this, lastStatus)
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(Notifier.ID_STATUS, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(Notifier.ID_STATUS, n)
            }
        } catch (e: Exception) {
            android.util.Log.d("BallSort", "startForeground failed: $e")
        }
    }

    /** The on-screen panel is optional in Shizuku mode (the notification buttons do the same). */
    private fun syncPanel() {
        val want = BackendPrefs.panelEnabled(this) && Settings.canDrawOverlays(this)
        if (want && panel == null) {
            val p = ControlPanel(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, this)
            p.setStatus(lastStatus)
            panel = p
            p.start()
        } else if (!want && panel != null) {
            panel?.stop()
            panel = null
        }
    }

    /** Called by BotService while it takes a fallback screenshot, so the panel isn't in the picture. */
    fun setPanelVisibleForCapture(visible: Boolean) {
        panel?.setVisibleForCapture(visible)
    }

    // ---- BotEngine.Host ------------------------------------------------------------

    override fun status(text: String) {
        lastStatus = text
        panel?.setStatus(text)
        main.post {
            val wait = 800L - (SystemClock.uptimeMillis() - lastNotifyMs)
            if (wait <= 0L) {
                lastNotifyMs = SystemClock.uptimeMillis()
                Notifier.updateStatus(this, text)
            } else if (!notifyPending) {
                notifyPending = true
                main.postDelayed(notifyRunnable, wait)
            }
        }
    }

    override fun running(on: Boolean) {
        if (!on) panel?.setVisibleForCapture(true)
    }

    override fun backend(kind: BackendKind): Backend? = when (kind) {
        BackendKind.SHIZUKU -> Backends.shizuku(this)
        BackendKind.ACCESSIBILITY -> BotService.instance?.let { AccessibilityBackend(it, true) }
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
