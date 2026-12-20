package com.example.ballsortbot

import android.content.Context

object LevelLimit {
    const val DEFAULT = 100
    const val MAX = 9999
    private const val PREFS = "ballsort"
    private const val KEY_COUNT = "level_goal"
    private const val KEY_OFF = "level_goal_off"

    fun count(ctx: Context): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_COUNT, DEFAULT).coerceIn(1, MAX)

    fun setCount(ctx: Context, n: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_COUNT, n.coerceIn(1, MAX)).apply()
    }

    fun enabled(ctx: Context): Boolean =
        !ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_OFF, false)

    fun setEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_OFF, !on).apply()
    }

    fun active(ctx: Context): Int = if (enabled(ctx)) count(ctx) else 0
}
