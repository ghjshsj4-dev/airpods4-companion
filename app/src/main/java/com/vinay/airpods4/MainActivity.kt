package com.vinay.airpods4

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.*

class MainActivity : AppCompatActivity() {
    private lateinit var statusBadge: TextView
    private lateinit var modelTitle: TextView
    private lateinit var caseEstimate: TextView
    private lateinit var leftCard: CardRefs
    private lateinit var rightCard: CardRefs
    private lateinit var caseCard: CardRefs
    private lateinit var monitorSwitch: Switch
    private lateinit var popupBtn: Button

    private data class CardRefs(val pct: TextView, val bar: ProgressBar, val sub: TextView)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences(AirPodsMonitorService.PREFS_NAME, Context.MODE_PRIVATE)
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0D0D12")); isFillViewport = true }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, i ->
            val b = i.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(44, b.top + 32, 44, b.bottom + 36); i
        }

        modelTitle = TextView(this).apply { text = "Vinay's AirPods 4"; textSize = 25f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE) }
        statusBadge = TextView(this).apply { text = "Starting background monitor..."; textSize = 14f; setTextColor(Color.parseColor("#9BA1A6")); setPadding(0, 8, 0, 22) }

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; weightSum = 3f }
        val (lv, lr) = makeBatteryCard("LEFT"); val (rv, rr) = makeBatteryCard("RIGHT"); val (cv, cr) = makeBatteryCard("CASE")
        leftCard = lr; rightCard = rr; caseCard = cr
        row.addView(lv); row.addView(rv); row.addView(cv)

        caseEstimate = TextView(this).apply {
            text = ""; textSize = 13f; gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#8E929B")); setPadding(0, 14, 0, 0)
        }

        val smart = makeSection("SMART FEATURES")
        monitorSwitch = makeSwitch("Background Battery & Widget", true) { on ->
            if (on) startMonitorIfPermitted() else {
                stopService(Intent(this, AirPodsMonitorService::class.java))
                statusBadge.text = "Background monitor paused"; statusBadge.setTextColor(Color.parseColor("#9BA1A6"))
            }
        }
        smart.addView(monitorSwitch)
        smart.addView(makeSwitch("Fast 1-Bud Auto-Pause / Resume", prefs.getBoolean(AirPodsMonitorService.KEY_AUTO_PAUSE, true)) {
            prefs.edit().putBoolean(AirPodsMonitorService.KEY_AUTO_PAUSE, it).apply()
        })
        smart.addView(makeSwitch("Animated Lid-Open Pop-Up", prefs.getBoolean(AirPodsMonitorService.KEY_LID_POPUP, true)) {
            prefs.edit().putBoolean(AirPodsMonitorService.KEY_LID_POPUP, it).apply()
        })
        smart.addView(makeSwitch("Full-Charge & Low-Case Alerts", prefs.getBoolean(AirPodsMonitorService.KEY_CHARGE_ALERTS, true)) {
            prefs.edit().putBoolean(AirPodsMonitorService.KEY_CHARGE_ALERTS, it).apply()
        })
        popupBtn = Button(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 10, 0, 0) }
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                } else {
                    val sample = AirPodsMonitorService.latestState ?: AirPodsState("AirPods 4", "1920", 100, 100, 60, false, false, false, false, false, true, -50, "")
                    LidPopupOverlay.show(this@MainActivity, sample)
                }
            }
        }
        smart.addView(popupBtn)

        val audio = makeSection("AUDIO & LOCATOR STUDIO")
        val findRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; weightSum = 2f }
        findRow.addView(Button(this).apply {
            text = "Find Left Bud"; layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(0, 0, 8, 0) }
            setOnClickListener { Toast.makeText(context, "Chiming LEFT bud...", Toast.LENGTH_SHORT).show(); AudioTools.playLocatorChime(1f, 0f) }
        })
        findRow.addView(Button(this).apply {
            text = "Find Right Bud"; layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(8, 0, 0, 0) }
            setOnClickListener { Toast.makeText(context, "Chiming RIGHT bud...", Toast.LENGTH_SHORT).show(); AudioTools.playLocatorChime(0f, 1f) }
        })
        audio.addView(findRow)
        audio.addView(Button(this).apply {
            text = "Open Dolby Atmos / Spatial Audio"; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 12, 0, 0) }
            setOnClickListener {
                try {
                    val i = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
                    i.putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                    i.putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                    startActivity(i)
                } catch (_: Exception) { startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }
            }
        })
        audio.addView(Button(this).apply {
            text = "Quick Bluetooth Switcher (Mac ↔ Moto)"; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 10, 0, 0) }
            setOnClickListener { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        })

        root.addView(modelTitle); root.addView(statusBadge); root.addView(row); root.addView(caseEstimate); root.addView(smart); root.addView(audio)
        scroll.addView(root); setContentView(scroll)
    }

    private fun makeSection(h: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(30, 24, 30, 24)
        background = GradientDrawable().apply { setColor(Color.parseColor("#1A1A24")); cornerRadius = 34f }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 20, 0, 0) }
        addView(TextView(context).apply { text = h; textSize = 12f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#8E929B")); setPadding(0, 0, 0, 8) })
    }

    private fun makeSwitch(label: String, init: Boolean, cb: (Boolean) -> Unit) = Switch(this).apply {
        text = label; isChecked = init; textSize = 15f; setTextColor(Color.WHITE); setPadding(0, 9, 0, 9)
        setOnCheckedChangeListener { _, c -> cb(c) }
    }

    private fun makeBatteryCard(label: String): Pair<LinearLayout, CardRefs> {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(20, 24, 20, 24)
            background = GradientDrawable().apply { setColor(Color.parseColor("#1A1A24")); cornerRadius = 34f }
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(8, 0, 8, 0) }
        }
        val lbl = TextView(this).apply { text = label; textSize = 12f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#8E929B")) }
        val pct = TextView(this).apply { text = "--%"; textSize = 24f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE); setPadding(0, 12, 0, 12) }
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; layoutParams = LinearLayout.LayoutParams(-1, 14) }
        val sub = TextView(this).apply { text = "—"; textSize = 11f; gravity = Gravity.CENTER; setTextColor(Color.parseColor("#A0A4AD")); setPadding(0, 12, 0, 0) }
        card.addView(lbl); card.addView(pct); card.addView(bar); card.addView(sub)
        return card to CardRefs(pct, bar, sub)
    }

    private fun updateUi(s: AirPodsState) {
        modelTitle.text = "Vinay's ${s.modelName}"
        statusBadge.text = "Live • RSSI ${s.rssi} dBm • Hits: ${AirPodsMonitorService.hitCount}"
        statusBadge.setTextColor(Color.parseColor("#4ADE80"))
        bindCard(leftCard, s.leftBattery, s.leftCharging, (if (s.leftInEar) "In Ear" else "Out") + if (s.leftIsMic) " • Mic" else "")
        bindCard(rightCard, s.rightBattery, s.rightCharging, (if (s.rightInEar) "In Ear" else "Out") + if (!s.leftIsMic) " • Mic" else "")
        bindCard(caseCard, s.caseBattery, s.caseCharging, if (s.caseCharging) "Charging" else "Standby")
        caseEstimate.text = if (s.caseBattery >= 0) "~${"%.1f".format(s.caseBattery / 20.0)} more full charges for both earbuds" else ""
    }

    private fun bindCard(c: CardRefs, pct: Int, chg: Boolean, label: String) {
        if (pct < 0) { c.pct.text = "--"; c.bar.progress = 0; c.sub.text = "Not detected" }
        else { c.pct.text = if (chg) "⚡$pct%" else "$pct%"; c.bar.progress = pct; c.sub.text = if (chg) "Charging" else label }
    }

    override fun onResume() {
        super.onResume()
        popupBtn.text = if (Settings.canDrawOverlays(this)) "Preview iPhone Pop-Up Animation" else "Enable iPhone Pop-Up Permission"
        AirPodsMonitorService.onStateUpdate = { updateUi(it) }
        AirPodsMonitorService.latestState?.let { updateUi(it) }
        if (monitorSwitch.isChecked) startMonitorIfPermitted()
    }

    override fun onPause() { super.onPause(); AirPodsMonitorService.onStateUpdate = null }

    override fun onRequestPermissionsResult(req: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(req, p, r); if (req == 301) startMonitorIfPermitted()
    }

    private fun startMonitorIfPermitted() {
        val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) { perms.add(Manifest.permission.BLUETOOTH_SCAN); perms.add(Manifest.permission.BLUETOOTH_CONNECT) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = perms.filter { ActivityCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) { ActivityCompat.requestPermissions(this, missing.toTypedArray(), 301); return }
        if (!AirPodsMonitorService.isRunning) {
            ContextCompat.startForegroundService(this, Intent(this, AirPodsMonitorService::class.java))
            statusBadge.text = "Background monitor active"; statusBadge.setTextColor(Color.parseColor("#4ADE80"))
        }
    }
}
