package com.example.ballsortbot

import android.content.Context

/** One shared ShizukuBackend, so "game already launched on the virtual display" survives between runs. */
object Backends {
    @Volatile private var shizuku: ShizukuBackend? = null

    fun shizuku(ctx: Context): ShizukuBackend =
        shizuku ?: synchronized(this) {
            shizuku ?: ShizukuBackend(ctx.applicationContext).also { shizuku = it }
        }
}
