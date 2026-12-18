package com.example.ballsortbot

import android.content.Context
import android.graphics.Bitmap

enum class BackendKind { ACCESSIBILITY, SHIZUKU }

object BackendPrefs {
    private const val PREFS = "ballsort"
    private const val KEY_BACKEND = "backend"
    private const val KEY_PANEL = "panel_shizuku"

    fun get(ctx: Context): BackendKind {
        val s = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_BACKEND, null)
        return if (s == BackendKind.SHIZUKU.name) BackendKind.SHIZUKU else BackendKind.ACCESSIBILITY
    }

    fun set(ctx: Context, kind: BackendKind) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_BACKEND, kind.name).apply()
    }

    fun panelEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_PANEL, true)

    fun setPanelEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_PANEL, on).apply()
    }
}

interface Backend {
    val kind: BackendKind

    fun gamePackage(): String?

    fun prepare(pkg: String?, say: (String) -> Unit, pause: (Long) -> Unit): String?

    fun capture(delayMs: Long): Bitmap?

    fun tap(x: Int, y: Int, durMs: Long): Boolean

    fun restartGame(pkg: String, pause: (Long) -> Unit, log: (String) -> Unit): String?

    fun problem(): String

    /** True if settle() can tell when on-screen animation has finished. */
    val canSettle: Boolean get() = false

    /**
     * Wait until the screen stops moving. Returns true when it settled, false if it was still moving
     * after maxMs (or the backend can't tell). Never returns before minMs.
     */
    fun settle(minMs: Long, maxMs: Long): Boolean = false
}
