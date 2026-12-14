package com.vinay.airpods4

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.*

class MainActivity : AppCompatActivity() {
    data class CardRefs(val pct: TextView, val bar: ProgressBar, val sub: TextView)
    private lateinit var statusBadge: TextView
    private lateinit var caseEstimate: TextView
    private lateinit var debugView: TextView
    private lateinit var leftCard: CardRefs
    private lateinit var rightCard: CardRefs
    private lateinit var caseCard: CardRefs

    private val bgMain = Color.parseColor("#050709")
    private val bgCard = Color.parseColor("#0B1015")
    private val muted = Color.parseColor("#64748B")
    private val red = Color.parseColor("#F87171")
    private val cyan = Color.parseColor("#38BDF8")
    private var accent = Color.parseColor("#00FF66")
    private var stroke = Color.parseColor("#163826")
    private var btnBg = Color.parseColor("#0D1912")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val hex = getSharedPreferences(AirPodsMonitorService.PREFS_NAME, MODE_PRIVATE).getString("ui_accent_hex", "#00FF66") ?: "#00FF66"
        accent = Color.parseColor(hex)
        stroke = Color.argb(95, Color.red(accent), Color.green(accent), Color.blue(accent))
        btnBg = Color.argb(28, Color.red(accent), Color.green(accent), Color.blue(accent))
        buildUi()
        AirPodsMonitorService.onStateUpdate = { s -> runOnUiThread { updateUi(s) } }
        updateUi(AirPodsMonitorService.latestState)
        ensurePermissionsAndStart()
    }

    override fun onResume() { super.onResume(); updateUi(AirPodsMonitorService.latestState) }
    override fun onDestroy() { AirPodsMonitorService.onStateUpdate = null; super.onDestroy() }

    private fun buildUi() {
        val prefs = getSharedPreferences(AirPodsMonitorService.PREFS_NAME, MODE_PRIVATE)
        val scroll = ScrollView(this).apply { setBackgroundColor(bgMain) }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 40, 40, 64) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(40, b.top + 28, 40, b.bottom + 44); ins
        }

        // Clean Hacker Header
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val logoBox = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(108, 108).apply { marginEnd = 24 }
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 26f; setStroke(3, accent) }
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_launcher_foreground); setPadding(6, 6, 6, 6) })
        }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(this).apply {
            text = "ViPods"; textSize = 28f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(accent)
        })
        statusBadge = TextView(this).apply { text = "● Offline • Disconnected"; textSize = 12f; typeface = Typeface.MONOSPACE; setTextColor(red) }
        titleCol.addView(statusBadge)
        header.addView(logoBox); header.addView(titleCol)

        // Battery Hero Row
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 28 } }
        val (lV, lR) = makeBatteryCard("LEFT"); val (rV, rR) = makeBatteryCard("RIGHT"); val (cV, cR) = makeBatteryCard("CASE")
        leftCard = lR; rightCard = rR; caseCard = cR
        row.addView(lV); row.addView(rV); row.addView(cV)

        caseEstimate = TextView(this).apply {
            text = ""; textSize = 11f; gravity = Gravity.CENTER; typeface = Typeface.MONOSPACE
            setTextColor(accent); setPadding(0, 16, 0, 2)
        }

        // Smart Features
        val smart = makeSection("SMART FEATURES")
        smart.addView(makeSwitch("Background Monitor & Widget", true) { on ->
            val i = Intent(this, AirPodsMonitorService::class.java)
            if (on) ContextCompat.startForegroundService(this, i) else stopService(i)
        })
        smart.addView(makeSwitch("In-Ear Auto-Pause & Resume", prefs.getBoolean(AirPodsMonitorService.KEY_AUTO_PAUSE, true)) { prefs.edit().putBoolean(AirPodsMonitorService.KEY_AUTO_PAUSE, it).apply() })
        smart.addView(makeSwitch("Animated Lid-Open Pop-Up", prefs.getBoolean(AirPodsMonitorService.KEY_LID_POPUP, true)) { on ->
            prefs.edit().putBoolean(AirPodsMonitorService.KEY_LID_POPUP, on).apply()
            if (on && !Settings.canDrawOverlays(this)) startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        smart.addView(makeSwitch("Charge & Low-Case Alerts", prefs.getBoolean(AirPodsMonitorService.KEY_CHARGE_ALERTS, true)) { prefs.edit().putBoolean(AirPodsMonitorService.KEY_CHARGE_ALERTS, it).apply() })
        smart.addView(makeBtn("Preview Pop-Up") {
            if (!Settings.canDrawOverlays(this)) startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            else LidPopupOverlay.show(this, AirPodsMonitorService.latestState ?: AirPodsState("AirPods 4", "1920", 90, 90, 60, false, false, false, true, true, true, -48, ""))
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 14 } })

        // Audio & Locator
        val audio = makeSection("AUDIO & LOCATOR")
        val findRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        findRow.addView(makeBtn("Find Left") { AudioTools.playLocatorChime(1f, 0f); Toast.makeText(this, "Pinging LEFT bud", Toast.LENGTH_SHORT).show() }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = 10 } })
        findRow.addView(makeBtn("Find Right") { AudioTools.playLocatorChime(0f, 1f); Toast.makeText(this, "Pinging RIGHT bud", Toast.LENGTH_SHORT).show() }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        audio.addView(findRow)
        audio.addView(makeBtn("Dolby Atmos / Spatial Audio") {
            try { startActivity(Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName).putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)) }
            catch (_: Exception) { startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 12 } })
        audio.addView(makeBtn("Switch Device (Mac ↔ Moto)") { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 } })

        // Theme Accent Switcher
        val themeCard = makeSection("ACCENT THEME")
        val tRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Green" to "#00FF66", "Cyan" to "#00E5FF", "White" to "#F8FAFC", "Red" to "#FF3B5C").forEachIndexed { idx, (name, hex) ->
            val c = Color.parseColor(hex)
            val pill = TextView(this).apply {
                text = name; textSize = 11f; gravity = Gravity.CENTER; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(c)
                setPadding(8, 18, 8, 18)
                background = GradientDrawable().apply { setColor(Color.argb(30, Color.red(c), Color.green(c), Color.blue(c))); cornerRadius = 14f; setStroke(2, c) }
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { if (idx < 3) marginEnd = 8 }
                setOnClickListener { prefs.edit().putString("ui_accent_hex", hex).apply(); recreate() }
            }
            tRow.addView(pill)
        }
        themeCard.addView(tRow)

        // Collapsible Live Signal Log
        val dbgCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(28, 20, 28, 20)
            background = GradientDrawable().apply { setColor(bgCard); cornerRadius = 20f; setStroke(2, stroke) }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 20 }
        }
        debugView = TextView(this).apply { text = "Waiting for signal..."; textSize = 11f; typeface = Typeface.MONOSPACE; setTextColor(accent); setPadding(0, 12, 0, 0); visibility = View.GONE }
        val dbgToggle = TextView(this).apply {
            text = "Live Signal Log ▾"; textSize = 12f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(muted)
            setOnClickListener {
                val show = debugView.visibility == View.GONE
                debugView.visibility = if (show) View.VISIBLE else View.GONE
                text = if (show) "Live Signal Log ▴" else "Live Signal Log ▾"
            }
        }
        dbgCard.addView(dbgToggle); dbgCard.addView(debugView)

        root.addView(header); root.addView(row); root.addView(caseEstimate); root.addView(smart); root.addView(audio); root.addView(themeCard); root.addView(dbgCard)
        scroll.addView(root); setContentView(scroll)
    }

    private fun makeSection(h: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(28, 22, 28, 22)
        background = GradientDrawable().apply { setColor(bgCard); cornerRadius = 20f; setStroke(2, stroke) }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 20 }
        addView(TextView(context).apply { text = h; textSize = 11f; letterSpacing = 0.08f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(accent); setPadding(0, 0, 0, 12) })
    }

    private fun makeBtn(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label; textSize = 13f; gravity = Gravity.CENTER; setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        setTextColor(accent); setPadding(18, 24, 18, 24)
        background = GradientDrawable().apply { setColor(btnBg); cornerRadius = 16f; setStroke(2, stroke) }
        setOnClickListener { onClick() }
    }

    private fun makeSwitch(label: String, init: Boolean, cb: (Boolean) -> Unit) = Switch(this).apply {
        text = label; isChecked = init; textSize = 14f; setTextColor(Color.parseColor("#E2E8F0")); setPadding(0, 9, 0, 9)
        thumbTintList = ColorStateList.valueOf(accent); trackTintList = ColorStateList.valueOf(stroke)
        setOnCheckedChangeListener { _, c -> cb(c) }
    }

    private fun makeBatteryCard(label: String): Pair<LinearLayout, CardRefs> {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(16, 22, 16, 20)
            background = GradientDrawable().apply { setColor(bgCard); cornerRadius = 20f; setStroke(2, stroke) }
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = 5; marginEnd = 5 }
        }
        val lbl = TextView(this).apply { text = label; textSize = 11f; letterSpacing = 0.08f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(muted) }
        val pct = TextView(this).apply { text = "--%"; textSize = 24f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(accent); setPadding(0, 10, 0, 10) }
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progressTintList = ColorStateList.valueOf(accent); layoutParams = LinearLayout.LayoutParams(-1, 12) }
        val sub = TextView(this).apply { text = "Offline"; textSize = 11f; gravity = Gravity.CENTER; setTextColor(muted); setPadding(0, 10, 0, 0) }
        card.addView(lbl); card.addView(pct); card.addView(bar); card.addView(sub)
        return card to CardRefs(pct, bar, sub)
    }

    private fun rssiBars(rssi: Int) = when { rssi >= -55 -> "▂▄▆█"; rssi >= -68 -> "▂▄▆_"; rssi >= -78 -> "▂▄__"; else -> "▂___" }

    private fun updateUi(s: AirPodsState?) {
        if (s == null) {
            statusBadge.text = "● Offline • Disconnected"; statusBadge.setTextColor(red)
            bindCard(leftCard, -1, false, "Offline"); bindCard(rightCard, -1, false, "Offline"); bindCard(caseCard, -1, false, "Offline")
            caseEstimate.text = ""; debugView.text = "No active signal (disconnected)"; return
        }
        statusBadge.text = "${rssiBars(s.rssi)} ${s.modelName} • ${s.rssi} dBm"; statusBadge.setTextColor(accent)
        bindCard(leftCard, s.leftBattery, s.leftCharging, (if (s.leftInEar) "In Ear" else "Out") + if (s.leftIsMic) " • Mic" else "")
        bindCard(rightCard, s.rightBattery, s.rightCharging, (if (s.rightInEar) "In Ear" else "Out") + if (!s.leftIsMic) " • Mic" else "")
        bindCard(caseCard, s.caseBattery, s.caseCharging, if (s.caseCharging) "Charging" else "Standby")
        val budMin = listOf(s.leftBattery, s.rightBattery).filter { it >= 0 }.minOrNull() ?: -1
        val bH = if (budMin >= 0) "%.1fh".format(budMin * 0.05) else "--"
        val cH = if (s.caseBattery >= 0) "%.1fh".format(s.caseBattery * 0.25) else "--"
        val chg = if (s.caseBattery >= 0) "%.1f".format(s.caseBattery / 20.0) else "--"
        caseEstimate.text = "Est. $bH buds  •  $cH case (~$chg charges)"
        debugView.text = synchronized(AirPodsMonitorService.debugLog) { AirPodsMonitorService.debugLog.joinToString("\n") }.ifEmpty { "Waiting..." }
    }

    private fun bindCard(c: CardRefs, pct: Int, chg: Boolean, label: String) {
        if (pct < 0) { c.pct.text = "--%"; c.pct.setTextColor(muted); c.bar.progress = 0; c.sub.text = label }
        else {
            val col = when { chg -> cyan; pct <= 20 -> red; else -> accent }
            c.pct.text = if (chg) "⚡$pct%" else "$pct%"; c.pct.setTextColor(col)
            c.bar.progress = pct; c.bar.progressTintList = ColorStateList.valueOf(col)
            c.sub.text = if (chg) "Charging" else label
        }
    }

    private fun ensurePermissionsAndStart() {
        val req = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) { req += Manifest.permission.BLUETOOTH_SCAN; req += Manifest.permission.BLUETOOTH_CONNECT }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) req += Manifest.permission.POST_NOTIFICATIONS
        val miss = req.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (miss.isNotEmpty()) ActivityCompat.requestPermissions(this, miss.toTypedArray(), 101)
        else ContextCompat.startForegroundService(this, Intent(this, AirPodsMonitorService::class.java))
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r)
        if (rc == 101 && r.all { it == PackageManager.PERMISSION_GRANTED }) ContextCompat.startForegroundService(this, Intent(this, AirPodsMonitorService::class.java))
    }
}
