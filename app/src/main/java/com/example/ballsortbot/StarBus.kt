package com.example.ballsortbot

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArrayList

object StarBus {
    fun interface Listener {
        fun onChange()
    }

    @Volatile var status: String = "Ready"
        private set
    @Volatile var running: Boolean = false
        private set

    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<Listener>()

    fun listen(l: Listener) {
        listeners.addIfAbsent(l)
    }

    fun unlisten(l: Listener) {
        listeners.remove(l)
    }

    private fun fire() {
        main.post { for (l in listeners) l.onChange() }
    }

    fun setStatus(text: String) {
        status = text
        fire()
    }

    fun setRunning(on: Boolean) {
        running = on
        fire()
    }
}

object Onboarding {
    private const val PREFS = "ballsort"
    private const val KEY = "setup_done"

    fun done(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun setDone(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }
}
