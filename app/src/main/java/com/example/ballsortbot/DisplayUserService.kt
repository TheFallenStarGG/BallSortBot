package com.example.ballsortbot

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import android.view.Surface
import java.io.DataOutputStream
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

class DisplayUserService : IUserService.Stub() {

    private class Frame(val w: Int, val h: Int, val data: ByteArray)

    private companion object {
        const val F_PUBLIC = 1
        const val F_PRESENTATION = 2
        const val F_OWN_CONTENT_ONLY = 8
        const val F_SUPPORTS_TOUCH = 64
        const val F_ROTATES_WITH_CONTENT = 128
        const val F_DESTROY_CONTENT_ON_REMOVAL = 256
        const val F_TRUSTED = 1024
        const val F_OWN_DISPLAY_GROUP = 2048
        const val F_ALWAYS_UNLOCKED = 4096
        const val F_TOUCH_FEEDBACK_DISABLED = 8192
        const val F_OWN_FOCUS = 16384
        const val F_DEVICE_DISPLAY_GROUP = 32768
        const val SHELL_PACKAGE = "com.android.shell"
        const val QUIET_MS = 70L
    }

    private val lock = Any()
    private val frameLock = Any()
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var latest: Image? = null
    private var baseContext: Context? = null
    private var injectTarget: Any? = null
    private var injectMethod: Method? = null
    private var displayIdMethod: Method? = null
    private var injectTried = false

    // Animation settling: while a settle() call is waiting, each new frame is compared (on a coarse
    // grid over the board area) with the previous one to see whether anything is still moving.
    @Volatile private var settling = false
    @Volatile private var moved = false
    @Volatile private var lastMotionAt = 0L
    private var prevSamples: IntArray? = null

    @Volatile private var shown = -1
    @Volatile private var error = ""

    override fun destroy() {
        synchronized(lock) { releaseLocked() }
        try {
            thread?.quitSafely()
        } catch (e: Throwable) {
        }
        exitProcess(0)
    }

    override fun createDisplay(width: Int, height: Int, dpi: Int): Int = synchronized(lock) {
        var r: ImageReader? = null
        try {
            releaseLocked()
            ensureThread()
            val made = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 4)
            r = made
            made.setOnImageAvailableListener(ImageReader.OnImageAvailableListener { rd -> onFrame(rd) }, handler)
            val vd = openDisplay(displayManager(), width, height, dpi, made.surface)
            reader = made
            display = vd
            shown = vd.display.displayId
            error = ""
            shown
        } catch (t: Throwable) {
            error = describe(t)
            try {
                r?.close()
            } catch (e: Throwable) {
            }
            releaseLocked()
            -1
        }
    }

    override fun releaseDisplay() {
        synchronized(lock) { releaseLocked() }
    }

    override fun hasDisplay(): Boolean = synchronized(lock) { display != null && shown >= 0 }

    override fun displayId(): Int = shown

    override fun hasFrame(): Boolean = synchronized(frameLock) { latest != null }

    override fun lastError(): String = error

    override fun launchApp(component: String, pkg: String): Boolean {
        val id = shown
        if (id < 0) {
            error = "no virtual display"
            return false
        }
        val target = if (component.isNotEmpty()) "-n " + quote(component) else "-p " + quote(pkg)
        val r = run(
            "am start --display $id -a android.intent.action.MAIN " +
                "-c android.intent.category.LAUNCHER -f 0x10008000 $target",
            25
        )
        val bad = r.first != 0 || r.second.contains("error", true) || r.second.contains("exception", true)
        if (bad) {
            error = "am start: " + r.second.trim().take(300)
            return false
        }
        return true
    }

    override fun stopApp(pkg: String): Boolean {
        val r = run("am force-stop " + quote(pkg), 15)
        if (r.first != 0) {
            error = "am force-stop: " + r.second.trim().take(200)
            return false
        }
        return true
    }

    override fun screenshot(): ParcelFileDescriptor? {
        val frame: Frame? = try {
            grab()
        } catch (t: Throwable) {
            error = "grab: " + describe(t)
            null
        }
        if (frame == null) return null
        return try {
            val pipe = ParcelFileDescriptor.createPipe()
            val writeEnd = pipe[1]
            Thread {
                try {
                    DataOutputStream(ParcelFileDescriptor.AutoCloseOutputStream(writeEnd)).use { out ->
                        out.writeInt(frame.w)
                        out.writeInt(frame.h)
                        out.write(frame.data)
                        out.flush()
                    }
                } catch (e: Throwable) {
                    try {
                        writeEnd.close()
                    } catch (e2: Throwable) {
                    }
                }
            }.start()
            pipe[0]
        } catch (t: Throwable) {
            error = "pipe: " + describe(t)
            null
        }
    }

    override fun tap(x: Int, y: Int, durMs: Long): Boolean {
        val id = shown
        if (id < 0) {
            error = "no virtual display"
            return false
        }
        try {
            if (injectTap(id, x, y, durMs)) return true
        } catch (t: Throwable) {
            error = "inject: " + describe(t)
        }
        return try {
            shellTap(id, x, y, durMs)
        } catch (t: Throwable) {
            error = "input: " + describe(t)
            false
        }
    }

    private fun ensureThread() {
        if (handler != null) return
        val t = HandlerThread("ballsort-display")
        t.start()
        thread = t
        handler = Handler(t.looper)
    }

    private fun onFrame(rd: ImageReader) {
        val img: Image? = try {
            rd.acquireLatestImage()
        } catch (e: Throwable) {
            null
        }
        if (img == null) return
        synchronized(frameLock) {
            try {
                latest?.close()
            } catch (e: Throwable) {
            }
            latest = img
            if (settling) noteFrame(img)
        }
    }

    /** Caller must hold frameLock. */
    private fun noteFrame(img: Image) {
        try {
            val plane = img.planes[0]
            val buf = plane.buffer
            val w = img.width
            val h = img.height
            val stride = plane.rowStride
            val step = 16
            val y0 = (h * 0.16).toInt()
            val y1 = (h * 0.84).toInt()
            val cols = w / step
            val rows = (y1 - y0) / step
            val n = cols * rows
            val cur = IntArray(n)
            var i = 0
            for (r in 0 until rows) {
                val rowBase = (y0 + r * step) * stride
                for (c in 0 until cols) {
                    cur[i++] = buf.getInt(rowBase + c * step * 4)
                }
            }
            val prev = prevSamples
            if (prev != null && prev.size == n) {
                var diff = 0
                for (k in 0 until n) if (cur[k] != prev[k]) diff++
                if (diff >= 3) {
                    moved = true
                    lastMotionAt = SystemClock.uptimeMillis()
                }
            }
            prevSamples = cur
        } catch (e: Throwable) {
        }
    }

    override fun settle(minMs: Long, maxMs: Long): Boolean {
        val start = SystemClock.uptimeMillis()
        synchronized(frameLock) {
            prevSamples = null
            moved = false
            lastMotionAt = 0L
            val img = latest
            if (img != null) noteFrame(img)   // seed the comparison with what is on screen now
            settling = true
        }
        try {
            while (true) {
                val now = SystemClock.uptimeMillis()
                val elapsed = now - start
                // Never earlier than minMs. After that: done once nothing has moved for QUIET_MS (or if
                // nothing moved at all); if a ball is still moving, keep waiting up to maxMs.
                if (elapsed >= minMs && (!moved || now - lastMotionAt >= QUIET_MS)) return true
                if (elapsed >= maxMs) return false
                Thread.sleep(8)
            }
        } finally {
            settling = false
        }
    }

    private fun grab(): Frame? = synchronized(frameLock) {
        val img = latest
        if (img == null) {
            null
        } else {
            val plane = img.planes[0]
            val buf = plane.buffer
            val w = img.width
            val h = img.height
            val stride = plane.rowStride
            val rowBytes = w * 4
            val out = ByteArray(rowBytes * h)
            if (stride == rowBytes) {
                buf.position(0)
                buf.get(out, 0, out.size)
            } else {
                for (y in 0 until h) {
                    buf.position(y * stride)
                    buf.get(out, y * rowBytes, rowBytes)
                }
            }
            Frame(w, h, out)
        }
    }

    private fun releaseLocked() {
        shown = -1
        try {
            display?.release()
        } catch (e: Throwable) {
        }
        display = null
        try {
            reader?.setOnImageAvailableListener(null, null)
        } catch (e: Throwable) {
        }
        synchronized(frameLock) {
            try {
                latest?.close()
            } catch (e: Throwable) {
            }
            latest = null
        }
        try {
            reader?.close()
        } catch (e: Throwable) {
        }
        reader = null
    }

    private fun flagSets(): List<Int> {
        val base = F_PUBLIC or F_PRESENTATION or F_OWN_CONTENT_ONLY or F_SUPPORTS_TOUCH or
            F_ROTATES_WITH_CONTENT or F_DESTROY_CONTENT_ON_REMOVAL
        val sets = ArrayList<Int>()
        if (Build.VERSION.SDK_INT >= 33) {
            var full = base or F_TRUSTED or F_OWN_DISPLAY_GROUP or F_ALWAYS_UNLOCKED or F_TOUCH_FEEDBACK_DISABLED
            if (Build.VERSION.SDK_INT >= 34) full = full or F_OWN_FOCUS or F_DEVICE_DISPLAY_GROUP
            sets.add(full)
            sets.add(base or F_TRUSTED or F_OWN_DISPLAY_GROUP or F_ALWAYS_UNLOCKED)
            sets.add(base or F_TRUSTED)
        }
        sets.add(base)
        return sets
    }

    private fun openDisplay(dm: DisplayManager, w: Int, h: Int, dpi: Int, surface: Surface): VirtualDisplay {
        var last: Throwable? = null
        for (flags in flagSets()) {
            try {
                val vd = dm.createVirtualDisplay("BallSortBot", w, h, dpi, surface, flags, null, handler)
                if (vd != null) return vd
            } catch (t: Throwable) {
                last = t
            }
        }
        throw last ?: IllegalStateException("createVirtualDisplay returned null")
    }

    private fun displayManager(): DisplayManager {
        val ctx = shellContext()
        val ctor = DisplayManager::class.java.getDeclaredConstructor(Context::class.java)
        ctor.isAccessible = true
        return ctor.newInstance(ctx)
    }

    private fun shellContext(): Context {
        val cached = baseContext
        if (cached != null) return cached
        try {
            if (Looper.getMainLooper() == null) Looper.prepareMainLooper()
        } catch (e: Throwable) {
        }
        val atClass = Class.forName("android.app.ActivityThread")
        var at: Any? = atClass.getMethod("currentActivityThread").invoke(null)
        if (at == null) {
            val ctor = atClass.getDeclaredConstructor()
            ctor.isAccessible = true
            at = ctor.newInstance()
            val cur = atClass.getDeclaredField("sCurrentActivityThread")
            cur.isAccessible = true
            cur.set(null, at)
            val sys = atClass.getDeclaredField("mSystemThread")
            sys.isAccessible = true
            sys.setBoolean(at, true)
        }
        val sys = atClass.getMethod("getSystemContext").invoke(at) as Context
        try {
            val f = Class.forName("android.app.ContextImpl").getDeclaredField("mOpPackageName")
            f.isAccessible = true
            f.set(sys, SHELL_PACKAGE)
        } catch (t: Throwable) {
        }
        val ctx = ShellContext(sys)
        baseContext = ctx
        return ctx
    }

    private fun prepareInjector(): Boolean {
        if (injectMethod != null) return true
        if (injectTried) return false
        injectTried = true
        try {
            displayIdMethod = InputEvent::class.java.getMethod("setDisplayId", Int::class.javaPrimitiveType)
        } catch (t: Throwable) {
            error = "setDisplayId: " + describe(t)
            return false
        }
        try {
            val cls = Class.forName("android.hardware.input.InputManager")
            val inst = cls.getDeclaredMethod("getInstance").invoke(null)
            val m = cls.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
            injectTarget = inst
            injectMethod = m
            return true
        } catch (t: Throwable) {
            error = "InputManager: " + describe(t)
        }
        try {
            val sm = Class.forName("android.os.ServiceManager")
            val binder = sm.getMethod("getService", String::class.java).invoke(null, "input") as IBinder
            val stub = Class.forName("android.hardware.input.IInputManager\$Stub")
            val svc = stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
            val m = Class.forName("android.hardware.input.IInputManager")
                .getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
            injectTarget = svc
            injectMethod = m
            return true
        } catch (t: Throwable) {
            error = error + " | IInputManager: " + describe(t)
        }
        return false
    }

    private fun makeEvent(down: Long, time: Long, action: Int, x: Int, y: Int, id: Int): MotionEvent {
        val pressure = if (action == MotionEvent.ACTION_UP) 0f else 1f
        val e = MotionEvent.obtain(down, time, action, x.toFloat(), y.toFloat(), pressure, 1f, 0, 1f, 1f, 0, 0)
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN)
        displayIdMethod?.invoke(e, id)
        return e
    }

    private fun injectEvent(e: MotionEvent): Boolean {
        try {
            val r = injectMethod!!.invoke(injectTarget, e, 0)
            return (r as? Boolean) ?: true
        } finally {
            e.recycle()
        }
    }

    private fun injectTap(id: Int, x: Int, y: Int, durMs: Long): Boolean {
        if (!prepareInjector()) return false
        val down = SystemClock.uptimeMillis()
        if (!injectEvent(makeEvent(down, down, MotionEvent.ACTION_DOWN, x, y, id))) return false
        SystemClock.sleep(durMs)
        return injectEvent(makeEvent(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, id))
    }

    private fun shellTap(id: Int, x: Int, y: Int, durMs: Long): Boolean {
        val d = if (durMs < 1L) 1L else durMs
        val r = run("input touchscreen -d $id swipe $x $y $x $y $d", 10)
        if (r.first != 0) {
            error = "input: " + r.second.trim().take(200)
            return false
        }
        return true
    }

    private fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    private fun run(cmd: String, timeoutSec: Long): Pair<Int, String> {
        val p = ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start()
        val text = StringBuilder()
        val t = Thread {
            try {
                p.inputStream.bufferedReader().forEachLine { text.append(it).append('\n') }
            } catch (e: Throwable) {
            }
        }
        t.start()
        val done = p.waitFor(timeoutSec, TimeUnit.SECONDS)
        if (!done) p.destroyForcibly()
        t.join(500)
        return Pair(if (done) p.exitValue() else -1, text.toString())
    }

    private fun describe(t: Throwable): String {
        var c: Throwable = t
        while (c is InvocationTargetException) {
            val n = c.targetException ?: break
            c = n
        }
        val m = c.message
        return c.javaClass.simpleName + (if (m.isNullOrEmpty()) "" else ": $m")
    }
}
