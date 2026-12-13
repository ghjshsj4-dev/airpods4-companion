package com.vinay.airpods4

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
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
    private lateinit var volLabel: TextView
    private lateinit var volBar: SeekBar
    private lateinit var leftCard: CardRefs
    private lateinit var rightCard: CardRefs
    private lateinit var caseCard: CardRefs

    private val bgMain = Color.parseColor("#0B0B10")
    private val bgCard = Color.parseColor("#14141D")
    private val strokeCard = Color.parseColor("#272736")
    private val gold = Color.parseColor("#EAB308")
    private val goldSoft = Color.parseColor("#FDE047")
    private val muted = Color.parseColor("#8E92A4")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        AirPodsMonitorService.onStateUpdate = { s -> runOnUiThread { updateUi(s) } }
        AirPodsMonitorService.latestState?.let { updateUi(it) }
        ensurePermissionsAndStart()
    }

    override fun onResume() {
        super.onResume()
        syncVolumeUi()
        AirPodsMonitorService.latestState?.let { updateUi(it) }
    }

    override fun onDestroy() {
        AirPodsMonitorService.onStateUpdate = null
        super.onDestroy()
    }

    private fun buildUi() {
        val prefs = getSharedPreferences(AirPodsMonitorService.PREFS_NAME, MODE_PRIVATE)
        val scroll = ScrollView(this).apply { setBackgroundColor(bgMain) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(44, 44, 44, 72)
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(44, b.top + 32, 44, b.bottom + 48); ins
        }

        // Brand Header with Double-Chevron Logo
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val logoBox = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(120, 120).apply { marginEnd = 28 }
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 32f; setStroke(3, gold) }
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_launcher_foreground); setPadding(8, 8, 8, 8) })
        }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(this).apply { text = "ViPods"; textSize = 28f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE) })
        statusBadge = TextView(this).apply { text = "● Scanning for AirPods 4..."; textSize = 13f; setTextColor(goldSoft) }
        titleCol.addView(statusBadge)
        header.addView(logoBox); header.addView(titleCol)

        // Battery Row
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 32 }
        }
        val (lV, lR) = makeBatteryCard("LEFT"); val (rV, rR) = makeBatteryCard("RIGHT"); val (cV, cR) = makeBatteryCard("CASE")
        leftCard = lR; rightCard = rR; caseCard = cR
        row.addView(lV); row.addView(rV); row.addView(cV)

        caseEstimate = TextView(this).apply {
            text = ""; textSize = 12f; gravity = Gravity.CENTER; setTextColor(goldSoft)
            setPadding(0, 18, 0, 4)
        }

        // Media & Volume Studio
        val media = makeSection("MEDIA & VOLUME CONTROLS")
        val playRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        playRow.addView(makePill("⏮ PREV", false) { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = 10 } })
        playRow.addView(makePill("⏯ PLAY / PAUSE", true) { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1.4f).apply { marginEnd = 10 } })
        playRow.addView(makePill("NEXT ⏭", false) { sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        media.addView(playRow)

        volLabel = TextView(this).apply { text = "Volume: --%"; textSize = 12f; setTextColor(muted); setPadding(4, 22, 0, 6) }
        media.addView(volLabel)
        val volRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        volBar = SeekBar(this).apply {
            max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            progressTintList = ColorStateList.valueOf(gold); thumbTintList = ColorStateList.valueOf(goldSoft)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = 12; marginEnd = 12 }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) am.setStreamVolume(AudioManager.STREAM_MUSIC, p, 0)
                    volLabel.text = "Volume: ${(p * 100) / max.coerceAtLeast(1)}%"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        volRow.addView(makePill("−", false) { adjustVol(-1) }.apply { layoutParams = LinearLayout.LayoutParams(120, -2) })
        volRow.addView(volBar)
        volRow.addView(makePill("+", false) { adjustVol(1) }.apply { layoutParams = LinearLayout.LayoutParams(120, -2) })
        media.addView(volRow)

        // Smart Features
        val smart = makeSection("SMART FEATURES")
        smart.addView(makeSwitch("Background Battery & Widget", true) { on ->
            val i = Intent(this, AirPodsMonitorService::class.java)
            if (on) ContextCompat.startForegroundService(this, i) else stopService(i)
        })
        smart.addView(makeSwitch("In-Ear Auto-Pause / Resume (Beta)", prefs.getBoolean(AirPodsMonitorService.KEY_AUTO_PAUSE, true)) { prefs.edit().putBoolean(AirPodsMonitorService.KEY_AUTO_PAUSE, it).apply() })
        smart.addView(makeSwitch("Animated Lid-Open Pop-Up", prefs.getBoolean(AirPodsMonitorService.KEY_LID_POPUP, true)) { on ->
            prefs.edit().putBoolean(AirPodsMonitorService.KEY_LID_POPUP, on).apply()
            if (on && !Settings.canDrawOverlays(this)) startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        smart.addView(makeSwitch("Full-Charge & Low-Case Alerts", prefs.getBoolean(AirPodsMonitorService.KEY_CHARGE_ALERTS, true)) { prefs.edit().putBoolean(AirPodsMonitorService.KEY_CHARGE_ALERTS, it).apply() })
        smart.addView(makePill("PREVIEW VIPODS POP-UP", false) {
            if (!Settings.canDrawOverlays(this)) startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            else LidPopupOverlay.show(this, AirPodsMonitorService.latestState ?: AirPodsState("AirPods 4", "1920", 90, 90, 60, false, false, false, true, true, true, -48, ""))
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 14 } })

        // Audio & Locator Studio
        val audio = makeSection("AUDIO & LOCATOR STUDIO")
        val findRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        findRow.addView(makePill("FIND LEFT BUD", false) { AudioTools.playLocatorChime(1f, 0f); Toast.makeText(this, "Playing in LEFT bud", Toast.LENGTH_SHORT).show() }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = 10 } })
        findRow.addView(makePill("FIND RIGHT BUD", false) { AudioTools.playLocatorChime(0f, 1f); Toast.makeText(this, "Playing in RIGHT bud", Toast.LENGTH_SHORT).show() }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        audio.addView(findRow)
        audio.addView(makePill("OPEN DOLBY ATMOS / SPATIAL AUDIO", false) {
            try { startActivity(Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName).putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)) }
            catch (_: Exception) { startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 12 } })
        audio.addView(makePill("BLUETOOTH SWITCHER (MAC ↔ MOTO)", false) { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 } })

        root.addView(header); root.addView(row); root.addView(caseEstimate); root.addView(media); root.addView(smart); root.addView(audio)
        scroll.addView(root); setContentView(scroll); syncVolumeUi()
    }

    private fun makeSection(h: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(30, 24, 30, 24)
        background = GradientDrawable().apply { setColor(bgCard); cornerRadius = 36f; setStroke(2, strokeCard) }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 22 }
        addView(TextView(context).apply { text = h; textSize = 11f; letterSpacing = 0.08f; setTypeface(null, Typeface.BOLD); setTextColor(gold); setPadding(0, 0, 0, 14) })
    }

    private fun makePill(label: String, accent: Boolean, onClick: () -> Unit) = TextView(this).apply {
        text = label; textSize = 12f; gravity = Gravity.CENTER; setTypeface(null, Typeface.BOLD)
        setTextColor(if (accent) Color.parseColor("#0B0B10") else Color.WHITE)
        setPadding(20, 26, 20, 26)
        background = GradientDrawable().apply {
            setColor(if (accent) gold else Color.parseColor("#1E1E2B"))
            cornerRadius = 26f
            if (!accent) setStroke(2, Color.parseColor("#34344A"))
        }
        setOnClickListener { onClick() }
    }

    private fun makeSwitch(label: String, init: Boolean, cb: (Boolean) -> Unit) = Switch(this).apply {
        text = label; isChecked = init; textSize = 14f; setTextColor(Color.WHITE); setPadding(0, 10, 0, 10)
        thumbTintList = ColorStateList.valueOf(goldSoft); trackTintList = ColorStateList.valueOf(Color.parseColor("#3A3520"))
        setOnCheckedChangeListener { _, c -> cb(c) }
    }

    private fun makeBatteryCard(label: String): Pair<LinearLayout, CardRefs> {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(18, 24, 18, 22)
            background = GradientDrawable().apply { setColor(bgCard); cornerRadius = 34f; setStroke(2, strokeCard) }
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = 6; marginEnd = 6 }
        }
        val lbl = TextView(this).apply { text = label; textSize = 11f; letterSpacing = 0.08f; setTypeface(null, Typeface.BOLD); setTextColor(muted) }
        val pct = TextView(this).apply { text = "--%"; textSize = 24f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE); setPadding(0, 10, 0, 10) }
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progressTintList = ColorStateList.valueOf(gold); layoutParams = LinearLayout.LayoutParams(-1, 14) }
        val sub = TextView(this).apply { text = "—"; textSize = 11f; gravity = Gravity.CENTER; setTextColor(muted); setPadding(0, 10, 0, 0) }
        card.addView(lbl); card.addView(pct); card.addView(bar); card.addView(sub)
        return card to CardRefs(pct, bar, sub)
    }

    private fun updateUi(s: AirPodsState) {
        statusBadge.text = "● ${s.modelName} • ${s.rssi} dBm • Hits ${AirPodsMonitorService.hitCount}"
        statusBadge.setTextColor(Color.parseColor("#4ADE80"))
        bindCard(leftCard, s.leftBattery, s.leftCharging, (if (s.leftInEar) "In Ear" else "Out") + if (s.leftIsMic) " • Mic" else "")
        bindCard(rightCard, s.rightBattery, s.rightCharging, (if (s.rightInEar) "In Ear" else "Out") + if (!s.leftIsMic) " • Mic" else "")
        bindCard(caseCard, s.caseBattery, s.caseCharging, if (s.caseCharging) "Charging" else "Standby")
        caseEstimate.text = if (s.caseBattery >= 0) "⚡ ~${"%.1f".format(s.caseBattery / 20.0)} more full charges left in case" else ""
    }

    private fun bindCard(c: CardRefs, pct: Int, chg: Boolean, label: String) {
        if (pct < 0) { c.pct.text = "--"; c.bar.progress = 0; c.sub.text = "Not detected" }
        else {
            c.pct.text = if (chg) "⚡$pct%" else "$pct%"; c.bar.progress = pct; c.sub.text = if (chg) "Charging" else label
            val col = when { chg -> Color.parseColor("#4ADE80"); pct <= 20 -> Color.parseColor("#EF4444"); else -> gold }
            c.bar.progressTintList = ColorStateList.valueOf(col)
        }
    }

    private fun sendMediaKey(code: Int) {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val t = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        am.dispatchMediaKeyEvent(KeyEvent(t, t + 25L, KeyEvent.ACTION_UP, code, 0))
    }

    private fun adjustVol(delta: Int) {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val next = (am.getStreamVolume(AudioManager.STREAM_MUSIC) + delta).coerceIn(0, max)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
        syncVolumeUi()
    }

    private fun syncVolumeUi() {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        volBar.max = max; volBar.progress = cur; volLabel.text = "Volume: ${(cur * 100) / max}%"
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
