package com.example.ballsortbot

import android.content.Context
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.nio.ByteBuffer

class ShizukuBackend(private val ctx: Context) : Backend {
    override val kind = BackendKind.SHIZUKU

    @Volatile private var gameUp = false
    @Volatile private var issue = ""

    override fun gamePackage(): String? = GameApp.get(ctx)

    override fun problem(): String = issue

    override fun prepare(pkg: String?, say: (String) -> Unit, pause: (Long) -> Unit): String? {
        var st = ShizukuLink.state()
        var waited = 0
        while (st == ShizukuLink.State.NOT_RUNNING && waited < 6) {
            pause(500)
            waited++
            st = ShizukuLink.state()
        }
        if (st != ShizukuLink.State.READY) return ShizukuLink.describe(st)
        if (pkg == null) {
            return "Pick the game app in the BallSort app first - the game is launched on the virtual display"
        }
        say("Connecting to the Shizuku service...")
        val svc = ShizukuLink.connect(ctx, 12000L) ?: return "Couldn't start the Shizuku user service"
        try {
            if (!svc.hasDisplay()) {
                gameUp = false
                say("Creating the virtual display...")
                val size = displaySize()
                val dpi = (ctx.resources.displayMetrics.densityDpi * DISPLAY_SCALE).toInt().coerceAtLeast(100)
                val id = svc.createDisplay(size.first, size.second, dpi)
                if (id < 0) return "Couldn't create the virtual display: " + svc.lastError()
            }
            if (!gameUp) {
                say("Launching the game on the virtual display...")
                val err = launch(svc, pkg, pause)
                if (err != null) return err
                gameUp = true
                say("Waiting for the game to load...")
                pause(Config.RELAUNCH_WAIT_MS)
            }
            return null
        } catch (e: Exception) {
            return "Shizuku service error: " + (e.message ?: e.javaClass.simpleName)
        }
    }

    override fun capture(delayMs: Long): Bitmap? {
        val svc = ShizukuLink.current()
        if (svc == null) {
            issue = "Shizuku service not connected"
            return null
        }
        return try {
            val pfd = svc.screenshot()
            if (pfd == null) {
                val e = svc.lastError()
                issue = if (e.isNotEmpty()) e else "no frame from the virtual display yet"
                null
            } else {
                ParcelFileDescriptor.AutoCloseInputStream(pfd).use { ins ->
                    val d = DataInputStream(BufferedInputStream(ins, 1 shl 16))
                    val w = d.readInt()
                    val h = d.readInt()
                    if (w <= 0 || h <= 0 || w > 8192 || h > 8192) {
                        issue = "bad frame size ${w}x$h"
                        null
                    } else {
                        val bytes = ByteArray(w * h * 4)
                        d.readFully(bytes)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
                        bmp.setHasAlpha(false)
                        issue = ""
                        bmp
                    }
                }
            }
        } catch (e: Exception) {
            issue = "screenshot: " + (e.message ?: e.javaClass.simpleName)
            null
        }
    }

    override fun tap(x: Int, y: Int, durMs: Long): Boolean {
        val svc = ShizukuLink.current()
        if (svc == null) {
            issue = "Shizuku service not connected"
            return false
        }
        return try {
            val ok = svc.tap(x, y, durMs)
            if (!ok) issue = svc.lastError()
            ok
        } catch (e: Exception) {
            issue = "tap: " + (e.message ?: e.javaClass.simpleName)
            false
        }
    }

    override val canSettle: Boolean get() = true

    override fun settle(minMs: Long, maxMs: Long): Boolean {
        val svc = ShizukuLink.current() ?: return false
        return try {
            svc.settle(minMs, maxMs)
        } catch (e: Exception) {
            false
        }
    }

    override fun restartGame(pkg: String, pause: (Long) -> Unit, log: (String) -> Unit): String? {
        val svc = ShizukuLink.connect(ctx, 12000L) ?: return "Shizuku service is gone - press SOLVE again"
        return try {
            if (!svc.hasDisplay()) {
                gameUp = false
                "The virtual display is gone - press SOLVE again"
            } else {
                val err = launch(svc, pkg, pause)
                if (err == null) {
                    gameUp = true
                    log("game relaunched on display ${svc.displayId()}")
                }
                err
            }
        } catch (e: Exception) {
            "Shizuku service error: " + (e.message ?: e.javaClass.simpleName)
        }
    }

    private fun launch(svc: IUserService, pkg: String, pause: (Long) -> Unit): String? {
        val comp = ctx.packageManager.getLaunchIntentForPackage(pkg)?.component?.flattenToShortString() ?: ""
        svc.stopApp(pkg)
        pause(1200L)
        if (!svc.launchApp(comp, pkg)) {
            return "Can't launch the game on the virtual display: " + svc.lastError()
        }
        return null
    }

    private fun displaySize(): Pair<Int, Int> {
        val wm = ctx.getSystemService(WindowManager::class.java)
        val b = wm.maximumWindowMetrics.bounds
        // Smaller virtual display = much less GPU/CPU work for the phone. The dpi is scaled by the
        // same factor, so the game lays out exactly as on the full-size screen, just fewer pixels.
        val w = (minOf(b.width(), b.height()) * DISPLAY_SCALE).toInt() and 1.inv()
        val h = (maxOf(b.width(), b.height()) * DISPLAY_SCALE).toInt() and 1.inv()
        return Pair(w, h)
    }

    companion object {
        /** 1.0 = full screen size. Lower is lighter on the phone; ~0.5 is the lowest the board reader handles well. */
        const val DISPLAY_SCALE = 0.6
    }
}
