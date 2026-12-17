package com.example.ballsortbot

import android.app.Activity
import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    private lateinit var info: TextView
    private lateinit var speedGroup: RadioGroup
    private lateinit var gameInfo: TextView
    private lateinit var backendGroup: RadioGroup
    private lateinit var shizukuInfo: TextView
    private lateinit var serviceBtn: Button

    private val shizukuPermListener = Shizuku.OnRequestPermissionResultListener { _, _ ->
        runOnUiThread { refreshShizuku() }
    }
    private val shizukuBinderListener = Shizuku.OnBinderReceivedListener {
        runOnUiThread { refreshShizuku() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(pad, pad * 2, pad, pad)

        info = TextView(this)
        info.textSize = 16f
        root.addView(info)

        val backendTitle = TextView(this)
        backendTitle.text = "Mode"
        backendTitle.textSize = 18f
        root.addView(backendTitle)

        val bg = RadioGroup(this)
        bg.orientation = RadioGroup.VERTICAL
        val rbAcc = RadioButton(this)
        rbAcc.id = 2000
        rbAcc.text = "Accessibility - plays on the visible screen"
        val rbShz = RadioButton(this)
        rbShz.id = 2001
        rbShz.text = "Shizuku - plays in the background on a virtual display"
        bg.addView(rbAcc)
        bg.addView(rbShz)
        bg.check(if (BackendPrefs.get(this) == BackendKind.SHIZUKU) 2001 else 2000)
        bg.setOnCheckedChangeListener { _, id ->
            BackendPrefs.set(this, if (id == 2001) BackendKind.SHIZUKU else BackendKind.ACCESSIBILITY)
        }
        backendGroup = bg
        root.addView(bg)

        shizukuInfo = TextView(this)
        shizukuInfo.textSize = 13f
        root.addView(shizukuInfo)

        val bs1 = Button(this)
        bs1.text = "Open Shizuku app"
        bs1.setOnClickListener {
            val i = packageManager.getLaunchIntentForPackage(ShizukuLink.SHIZUKU_PACKAGE)
            if (i == null) {
                Toast.makeText(this, "Shizuku is not installed", Toast.LENGTH_LONG).show()
            } else {
                startActivity(i)
            }
        }
        root.addView(bs1)

        val bs2 = Button(this)
        bs2.text = "Allow Shizuku permission"
        bs2.setOnClickListener {
            when (ShizukuLink.state()) {
                ShizukuLink.State.NO_PERMISSION -> ShizukuLink.requestPermission(2002)
                else -> Toast.makeText(this, ShizukuLink.describe(ShizukuLink.state()), Toast.LENGTH_LONG).show()
            }
            refreshShizuku()
        }
        root.addView(bs2)

        serviceBtn = Button(this)
        serviceBtn.setOnClickListener { toggleService() }
        root.addView(serviceBtn)

        val runRow = LinearLayout(this)
        runRow.orientation = LinearLayout.HORIZONTAL
        for ((label, act) in listOf(
            "SOLVE" to BotForegroundService.ACTION_SOLVE,
            "AUTO" to BotForegroundService.ACTION_AUTO,
            "DRY" to BotForegroundService.ACTION_DRY,
            "STOP" to BotForegroundService.ACTION_STOP
        )) {
            val b = Button(this)
            b.text = label
            b.setOnClickListener { sendToService(act) }
            runRow.addView(b)
        }
        root.addView(runRow)

        val panelBox = CheckBox(this)
        panelBox.text = "Show floating panel in Shizuku mode (needs 'Display over other apps')"
        panelBox.isChecked = BackendPrefs.panelEnabled(this)
        panelBox.setOnCheckedChangeListener { _, on -> BackendPrefs.setPanelEnabled(this, on) }
        root.addView(panelBox)

        val b1 = Button(this)
        b1.text = "Open Accessibility settings"
        b1.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        root.addView(b1)

        val b2 = Button(this)
        b2.text = "App info (restricted settings)"
        b2.setOnClickListener {
            val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            i.data = Uri.parse("package:$packageName")
            startActivity(i)
        }
        root.addView(b2)

        val b3 = Button(this)
        b3.text = "Allow 'Display over other apps'"
        b3.setOnClickListener {
            val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
            i.data = Uri.parse("package:$packageName")
            startActivity(i)
        }
        root.addView(b3)

        val b4 = Button(this)
        b4.text = "Choose the game app (for KILL AD)"
        b4.setOnClickListener { pickGame() }
        root.addView(b4)

        gameInfo = TextView(this)
        gameInfo.textSize = 13f
        root.addView(gameInfo)

        val speedTitle = TextView(this)
        speedTitle.text = "\nSpeed"
        speedTitle.textSize = 18f
        root.addView(speedTitle)

        val group = RadioGroup(this)
        group.orientation = RadioGroup.VERTICAL
        val current = Speeds.index(this)
        for ((i, sp) in Speeds.all.withIndex()) {
            val rb = RadioButton(this)
            rb.id = 1000 + i
            rb.text = sp.label + " - " + sp.blurb
            rb.textSize = 14f
            group.addView(rb)
            if (i == current) rb.isChecked = true
        }
        group.setOnCheckedChangeListener { _, checkedId ->
            Speeds.set(this, checkedId - 1000)
        }
        speedGroup = group
        root.addView(group)

        val speedNote = TextView(this)
        speedNote.textSize = 12f
        speedNote.text = "You can also change the speed while playing with the SPEED button " +
            "on the floating panel. Faster = less waiting between taps; if the game misses taps, " +
            "go one step slower."
        root.addView(speedNote)

        val help = TextView(this)
        help.textSize = 14f
        help.text = "\nSteps:\n" +
            "1. Accessibility settings > Installed apps > BallSort Bot > turn on.\n" +
            "   If it is greyed out: App info > top-right menu > Allow restricted settings, then retry.\n" +
            "2. Open your ball sort game. Floating buttons appear:\n" +
            "   SOLVE = read board and play it\n" +
            "   DRY = read and solve only (no taps)\n" +
            "   STOP = abort a running solve\n" +
            "   AUTO = keep going level after level\n" +
            "   SPEED = cycle Slow / Normal / Fast / Turbo / Max\n" +
            "   the handle = drag to move, tap to collapse/expand\n" +
            "   Hidden ('?') levels are played one move at a time: the bot re-reads the board after every move because each move can reveal a ball.\n" +
            "3. Use DRY first to check the status line says tubes/colours look right.\n" +
            "4. 'Display over other apps' is only needed so the app can reopen the game after closing it (KILL AD).\n" +
            "5. LOG copies the run log to the clipboard so you can paste it into chat.\n" +
            "\nShizuku mode (fully in the background):\n" +
            "1. Install Shizuku, turn on Developer options > Wireless debugging, and start Shizuku from its app (pair + start).\n" +
            "2. Pick Shizuku mode above, tap 'Allow Shizuku permission', and choose the game app.\n" +
            "3. Tap 'Start background service', then SOLVE / AUTO here, in the notification, or on the floating panel.\n" +
            "   The game is launched on a hidden virtual display - it does not appear on your screen.\n" +
            "4. If Shizuku isn't available the bot falls back to Accessibility (game must be on screen).\n" +
            "   Shizuku stops after a reboot until you start it again."
        root.addView(help)

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)

        try {
            Shizuku.addRequestPermissionResultListener(shizukuPermListener)
            Shizuku.addBinderReceivedListenerSticky(shizukuBinderListener)
        } catch (e: Throwable) {
        }
    }

    override fun onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(shizukuPermListener)
            Shizuku.removeBinderReceivedListener(shizukuBinderListener)
        } catch (e: Throwable) {
        }
        super.onDestroy()
    }

    private fun refreshShizuku() {
        val installed = try {
            packageManager.getPackageInfo(ShizukuLink.SHIZUKU_PACKAGE, 0)
            true
        } catch (e: Exception) {
            false
        }
        shizukuInfo.text = if (!installed) "Shizuku: NOT installed (install it from GitHub / Play, then start it with wireless debugging)"
        else "Shizuku: " + ShizukuLink.describe(ShizukuLink.state())
        serviceBtn.text = if (BotForegroundService.isRunning()) "Stop background service" else "Start background service"
    }

    private fun toggleService() {
        if (BotForegroundService.isRunning()) {
            BotForegroundService.quit(this)
            serviceBtn.postDelayed({ refreshShizuku() }, 300)
        } else {
            sendToService(BotForegroundService.ACTION_START)
        }
    }

    private fun sendToService(action: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 3001)
        }
        BotForegroundService.send(this, action)
        serviceBtn.postDelayed({ refreshShizuku() }, 300)
    }

    override fun onResume() {
        super.onResume()
        refreshGame()
        backendGroup.check(if (BackendPrefs.get(this) == BackendKind.SHIZUKU) 2001 else 2000)
        refreshShizuku()
        speedGroup.check(1000 + Speeds.index(this))   // the overlay's SPEED button may have changed it
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        )?.contains(packageName) == true
        val overlay = Settings.canDrawOverlays(this)
        info.text = (if (enabled) "Accessibility: ON (floating buttons should be visible).\n"
        else "Accessibility: OFF - enable it in Accessibility settings.\n") +
            (if (overlay) "Display over other apps: allowed." else "Display over other apps: NOT allowed (needed to reopen the game).")
    }

    private fun refreshGame() {
        val pkg = GameApp.get(this)
        val name = if (pkg == null) null else try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }
        gameInfo.text = if (name == null) "Game app: auto-detect (pick it here if KILL AD says it can't tell which app)"
        else "Game app: $name"
    }

    private fun pickGame() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map { Pair(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .distinctBy { it.second }
            .sortedBy { it.first.lowercase() }
        val names = (listOf<CharSequence>("Auto-detect") + apps.map { it.first }).toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Which app is the game?")
            .setItems(names) { _, which ->
                GameApp.set(this, if (which == 0) null else apps[which - 1].second)
                refreshGame()
            }
            .show()
    }
}
