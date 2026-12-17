package com.example.ballsortbot

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object ShizukuLink {
    enum class State { NOT_RUNNING, TOO_OLD, NO_PERMISSION, READY }

    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    @Volatile private var service: IUserService? = null
    @Volatile private var args: Shizuku.UserServiceArgs? = null
    @Volatile private var connection: ServiceConnection? = null
    private val bindLock = Any()
    private val main = Handler(Looper.getMainLooper())
    private var deadListenerAdded = false

    fun state(): State {
        return try {
            if (!Shizuku.pingBinder()) {
                State.NOT_RUNNING
            } else if (Shizuku.isPreV11()) {
                State.TOO_OLD
            } else if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                State.NO_PERMISSION
            } else {
                State.READY
            }
        } catch (e: Throwable) {
            State.NOT_RUNNING
        }
    }

    fun describe(s: State): String = when (s) {
        State.NOT_RUNNING -> "Shizuku is not running - start it with wireless debugging in the Shizuku app"
        State.TOO_OLD -> "The Shizuku app is too old - update it"
        State.NO_PERMISSION -> "Shizuku permission not granted - open the BallSort app and allow it"
        State.READY -> "Shizuku is running and allowed"
    }

    fun requestPermission(code: Int) {
        try {
            Shizuku.requestPermission(code)
        } catch (e: Throwable) {
        }
    }

    fun current(): IUserService? {
        val s = service
        return if (s != null && s.asBinder().pingBinder()) s else null
    }

    fun connect(ctx: Context, timeoutMs: Long): IUserService? = synchronized(bindLock) {
        val live = current()
        if (live != null) {
            live
        } else if (state() != State.READY) {
            null
        } else {
            dropBinding()
            if (!deadListenerAdded) {
                deadListenerAdded = true
                try {
                    Shizuku.addBinderDeadListener(Shizuku.OnBinderDeadListener { service = null })
                } catch (e: Throwable) {
                }
            }
            val latch = CountDownLatch(1)
            val conn = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    service = if (binder != null && binder.pingBinder()) {
                        IUserService.Stub.asInterface(binder)
                    } else {
                        null
                    }
                    latch.countDown()
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    service = null
                }
            }
            val a = Shizuku.UserServiceArgs(ComponentName(ctx.packageName, DisplayUserService::class.java.name))
                .daemon(false)
                .processNameSuffix("display")
                .version(versionOf(ctx))
            args = a
            connection = conn
            main.post {
                try {
                    Shizuku.bindUserService(a, conn)
                } catch (e: Throwable) {
                    latch.countDown()
                }
            }
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
            current()
        }
    }

    private fun dropBinding() {
        val a = args
        val c = connection
        args = null
        connection = null
        service = null
        if (a != null && c != null) {
            try {
                Shizuku.unbindUserService(a, c, true)
            } catch (e: Throwable) {
            }
        }
    }

    fun disconnect() {
        val s = service
        try {
            s?.releaseDisplay()
        } catch (e: Throwable) {
        }
        dropBinding()
    }

    private fun versionOf(ctx: Context): Int {
        return try {
            (ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime / 1000L).toInt()
        } catch (e: Exception) {
            1
        }
    }
}
