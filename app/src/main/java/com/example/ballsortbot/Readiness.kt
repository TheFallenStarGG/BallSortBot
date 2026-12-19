package com.example.ballsortbot

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast

object Readiness {
    fun accessibility(ctx: Context): Boolean =
        Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.contains(ctx.packageName) == true

    fun overlay(ctx: Context): Boolean = Settings.canDrawOverlays(ctx)

    fun notifications(ctx: Context): Boolean = Notifier.allowed(ctx)

    fun shizukuInstalled(ctx: Context): Boolean = try {
        ctx.packageManager.getPackageInfo(ShizukuLink.SHIZUKU_PACKAGE, 0)
        true
    } catch (e: Exception) {
        false
    }

    fun shizukuReady(ctx: Context): Boolean =
        shizukuInstalled(ctx) && ShizukuLink.state() == ShizukuLink.State.READY

    fun openAccessibility(a: Activity) {
        a.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    fun openAppInfo(a: Activity) {
        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        i.data = Uri.parse("package:" + a.packageName)
        a.startActivity(i)
    }

    fun openOverlay(a: Activity) {
        val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        i.data = Uri.parse("package:" + a.packageName)
        a.startActivity(i)
    }

    fun openNotificationSettings(a: Activity) {
        val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        i.putExtra(Settings.EXTRA_APP_PACKAGE, a.packageName)
        a.startActivity(i)
    }

    fun openShizuku(a: Activity) {
        val i = a.packageManager.getLaunchIntentForPackage(ShizukuLink.SHIZUKU_PACKAGE)
        if (i == null) {
            Toast.makeText(a, "Shizuku is not installed", Toast.LENGTH_LONG).show()
        } else {
            a.startActivity(i)
        }
    }

    fun gameName(ctx: Context): String? {
        val pkg = GameApp.get(ctx) ?: return null
        return try {
            ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }
    }
}
