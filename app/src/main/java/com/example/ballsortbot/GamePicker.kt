package com.example.ballsortbot

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

class GamePicker(private val act: Activity, private val onPicked: (String?) -> Unit) {
    private class Entry(val label: String, val pkg: String?, val icon: Drawable?)

    fun show() {
        val pm = act.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != act.packageName }
            .map { Entry(it.loadLabel(pm).toString(), it.activityInfo.packageName, it.loadIcon(pm)) }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
        val all = listOf(Entry("Auto-detect", null, null)) + apps
        val shown = ArrayList<Entry>(all)
        val current = GameApp.get(act)

        val dialog = Dialog(act)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val root = LinearLayout(act)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(act.dp(18), act.dp(10), act.dp(18), act.dp(16))
        root.background = gradRect(0xFF1B2152.toInt(), 0xFF0C1030.toInt(), act.dpf(30f), Sky.STROKE, act.dp(1))

        val grab = View(act)
        grab.background = roundRect(0x55FFFFFF, act.dpf(4f))
        root.addView(grab, lin(act.dp(44), act.dp(4)).margins(0, 0, 0, act.dp(14)).also { it.gravity = Gravity.CENTER_HORIZONTAL })

        root.addView(act.bigTitle("Pick your game", 22f))
        root.addView(
            act.body("Nova needs to know which app to close and reopen when she skips ads."),
            lin(MATCH, WRAP).margins(0, act.dp(6), 0, act.dp(12))
        )

        val search = EditText(act)
        search.hint = "Search apps"
        search.setHintTextColor(Sky.DIM)
        search.setTextColor(Sky.TEXT)
        search.textSize = 15f
        search.isSingleLine = true
        search.setPadding(act.dp(16), act.dp(12), act.dp(16), act.dp(12))
        search.background = roundRect(0x22FFFFFF, act.dpf(24f), Sky.STROKE, act.dp(1))
        root.addView(search, lin(MATCH, WRAP).margins(0, 0, 0, act.dp(10)))

        val list = ListView(act)
        list.divider = null
        list.selector = ColorDrawable(Color.TRANSPARENT)
        list.setBackgroundColor(Color.TRANSPARENT)
        list.cacheColorHint = Color.TRANSPARENT
        list.overScrollMode = View.OVER_SCROLL_NEVER

        fun dismiss() {
            root.animate().translationY(root.height.toFloat()).setDuration(240)
                .setInterpolator(DecelerateInterpolator()).withEndAction { dialog.dismiss() }.start()
        }

        val adapter = object : BaseAdapter() {
            override fun getCount(): Int = shown.size
            override fun getItem(p: Int): Any = shown[p]
            override fun getItemId(p: Int): Long = p.toLong()
            override fun getView(p: Int, convert: View?, parent: ViewGroup?): View {
                val row: LinearLayout
                val icon: ImageView
                val name: TextView
                val tick: TextView
                if (convert == null) {
                    row = LinearLayout(act)
                    row.orientation = LinearLayout.HORIZONTAL
                    row.gravity = Gravity.CENTER_VERTICAL
                    row.setPadding(act.dp(10), act.dp(8), act.dp(10), act.dp(8))
                    icon = ImageView(act)
                    row.addView(icon, lin(act.dp(42), act.dp(42)))
                    name = act.label("", 15.5f, Sky.TEXT, "sans-serif-medium")
                    row.addView(name, lin(0, WRAP, 1f).margins(act.dp(14), 0, act.dp(8), 0))
                    tick = act.label("\u2605", 18f, Sky.GOLD)
                    row.addView(tick)
                    row.tag = arrayOf(icon, name, tick)
                } else {
                    row = convert as LinearLayout
                    @Suppress("UNCHECKED_CAST")
                    val t = row.tag as Array<View>
                    icon = t[0] as ImageView
                    name = t[1] as TextView
                    tick = t[2] as TextView
                }
                val e = shown[p]
                name.text = e.label
                if (e.icon != null) {
                    icon.setImageDrawable(e.icon)
                } else {
                    icon.setImageDrawable(null)
                    icon.background = gradRect(Sky.VIOLET, Sky.VIOLET_DEEP, act.dpf(12f))
                }
                if (e.icon != null) icon.background = null
                val sel = e.pkg == current
                tick.visibility = if (sel) View.VISIBLE else View.INVISIBLE
                row.background = if (sel) roundRect(0x22FFD35A, act.dpf(16f), 0x55FFD35A, act.dp(1)) else null
                return row
            }
        }
        list.adapter = adapter
        list.setOnItemClickListener { _, _, p, _ ->
            val e = shown[p]
            onPicked(e.pkg)
            dismiss()
        }
        root.addView(list, lin(MATCH, 0, 1f))

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim()?.lowercase().orEmpty()
                shown.clear()
                shown.addAll(if (q.isEmpty()) all else all.filter { it.label.lowercase().contains(q) })
                adapter.notifyDataSetChanged()
            }
        })

        dialog.setContentView(root)
        val w = dialog.window
        if (w != null) {
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.setGravity(Gravity.BOTTOM)
            w.setDimAmount(0.65f)
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (act.resources.displayMetrics.heightPixels * 0.82f).toInt())
        }
        dialog.show()
        root.translationY = act.resources.displayMetrics.heightPixels.toFloat()
        root.animate().translationY(0f).setDuration(420).setInterpolator(DecelerateInterpolator(2.2f)).start()
    }
}
