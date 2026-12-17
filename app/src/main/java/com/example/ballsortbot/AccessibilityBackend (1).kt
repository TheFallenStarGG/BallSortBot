package com.example.ballsortbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.provider.Settings
import android.view.Display
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AccessibilityBackend(
    private val svc: BotService,
    private val requireForeground: Boolean
) : Backend {
    override val kind = BackendKind.ACCESSIBILITY

    @Volatile private var issue = ""

    override fun gamePackage(): String? = svc.detectGamePackage()

    override fun problem(): String = issue

    override fun prepare(pkg: String?, say: (String) -> Unit, pause: (Long) -> Unit): String? {
        if (!requireForeground) return null
        if (pkg == null) return "Pick the game app in the BallSort app, then open the game on screen"
        val fg = svc.foregroundPackage()
        if (fg != pkg) return "The game isn't on screen - open it and press SOLVE"
        return null
    }

    override fun capture(delayMs: Long): Bitmap? {
        svc.setOverlayVisible(false)
        try {
            Thread.sleep(delayMs)
            return grab()
        } finally {
            svc.setOverlayVisible(true)
        }
    }

    private fun grab(): Bitmap? {
        issue = ""
        val latch = CountDownLatch(1)
        var result: Bitmap? = null
        svc.takeScreenshot(
            Display.DEFAULT_DISPLAY,
            svc.mainExecutor,
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                    try {
                        val hw = Bitmap.wrapHardwareBuffer(screenshot.hardwareBuffer, screenshot.colorSpace)
                        result = hw?.copy(Bitmap.Config.ARGB_8888, false)
                        screenshot.hardwareBuffer.close()
                    } catch (e: Exception) {
                    }
                    latch.countDown()
                }

                override fun onFailure(errorCode: Int) {
                    issue = "takeScreenshot error $errorCode"
                    latch.countDown()
                }
            }
        )
        latch.await(5, TimeUnit.SECONDS)
        return result
    }

    override fun tap(x: Int, y: Int, durMs: Long): Boolean {
        val path = Path()
        path.moveTo(x.toFloat(), y.toFloat())
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durMs))
            .build()
        val latch = CountDownLatch(1)
        var ok = false
        val accepted = svc.dispatchGesture(gesture, object : AccessibilityService.GestureResultCallback() {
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

    override fun restartGame(pkg: String, pause: (Long) -> Unit, log: (String) -> Unit): String? {
        svc.goHome()
        pause(1500)
        val am = svc.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        for (n in 1..2) {
            try {
                am.killBackgroundProcesses(pkg)
            } catch (e: Exception) {
                log("kill failed: " + e.message)
            }
            pause(700)
        }
        val i = svc.packageManager.getLaunchIntentForPackage(pkg) ?: return "Can't reopen the game ($pkg)"
        if (!Settings.canDrawOverlays(svc)) {
            log("WARNING: 'Display over other apps' is off - Android may refuse to reopen the game")
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return try {
            svc.startActivity(i)
            null
        } catch (e: Exception) {
            log("launch failed: " + e)
            "Can't reopen the game - allow 'Display over other apps' in the BallSort app"
        }
    }
}
