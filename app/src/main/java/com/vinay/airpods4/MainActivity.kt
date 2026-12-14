package com.vinay.airpods4

import android.Manifest
import android.animation.*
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
import android.view.animation.DecelerateInterpolator
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

class MainActivity : AppCompatActivity() {
    data class CardRefs(val icon: ImageView, val pct: TextView, val bar: ProgressBar, val sub: TextView)
    private lateinit var pulseDot: TextView
    private lateinit var statusBadge: TextView
    private lateinit var metaLine: TextView
    private lateinit var signalLabel: TextView
    private lateinit var signalBar: ProgressBar
    private lateinit var debugView: TextView
    private lateinit var leftCard: CardRefs
    private lateinit var rightCard: CardRefs
    private lateinit var caseCard: CardRefs
    private var pulseAnim: ObjectAnimator? = null
    private var sessionStartMs: Long = 0L

    private val bgMain = Color.parseColor("#050507")
    private val bgCard = Color.parseColor("#0F1014")
    private val stroke = Color.parseColor("#2A2C35")
    private val white = Color.parseColor("#F8FAFC")
    private val muted = Color.parseColor("#7A8091")
    private val red = Color.parseColor("#F87171")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        AirPodsMonitorService.onStateUpdate = { s -> runOnUiThread { updateUi(s) } }
        updateUi(AirPodsMonitorService.latestState)
        ensurePermissionsAndStart()
    }

    override fun onResume() { super.onResume(); updateUi(AirPodsMonitorService.latestState) }
    override fun onDestroy() { pulseAnim?.cancel(); AirPodsMonitorService.onStateUpdate = null; super.onDestroy() }

    private fun buildUi() {
        val prefs = getSharedPreferences(AirPodsMonitorService.PREFS_NAME, MODE_PRIVATE)
        val scroll = ScrollView(this).apply { setBackgroundColor(bgMain) }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 40, 40, 64) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(40, b.top + 28, 40, b.bottom + 44); ins
        }

        // Stealth Header with Breathing Pulse Dot
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val logoBox = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(106, 106).apply { marginEnd = 24 }
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 26f; setStroke(2, stroke) }
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_launcher_foreground); setPadding(6, 6, 6, 6) })
        }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(this).apply { text = "ViPods"; textSize = 28f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(white) })
        val statusRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        pulseDot = TextView(this).apply { text = "● "; textSize = 12f; setTextColor(muted) }
        statusBadge = TextView(this).apply { text = "Offline"; textSize = 12f; typeface = Typeface.MONOSPACE; setTextColor(muted) }
        statusRow.addView(pulseDot); statusRow.addView(statusBadge)
        titleCol.addView(statusRow)
        header.addView(logoBox); header.addView(titleCol)

        // Battery Hero Row with Vector Icons
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 26 } }
        val (lV, lR) = makeBatteryCard("LEFT", R.drawable.ic_pod_left)
        val (rV, rR) = makeBatteryCard("RIGHT", R.drawable.ic_pod_right)
        val (cV, cR) = makeBatteryCard("CASE", R.drawable.ic_pod_case)
        leftCard = lR; rightCard = rR; caseCard = cR
        row.addView(lV); row.addView(rV); row.addView(cV)

        metaLine = TextView(this).apply { text = ""; textSize = 11f; gravity = Gravity.CENTER; typeface = Typeface.MONOSPACE; setTextColor(muted); setPadding(0, 16, 0, 2) }

        // Live Signal Finder Radar Card
        val sigCard = makeSection("LIVE SIGNAL FINDER")
        signalLabel = TextView(this).apply { text = "Waiting for signal..."; textSize = 12f; typeface = Typeface.MONOSPACE; setTextColor(muted); setPadding(0, 0, 0, 10) }
        signalBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progress = 0; progressTintList = ColorStateList.valueOf(white); layoutParams = LinearLayout.LayoutParams(-1, 14)
        }
        sigCard.addView(signalLabel); sigCard.addView(signalBar)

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

        // Collapsible Live Signal Log
        val dbgCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(28, 20, 28, 20)
            background = GradientDrawable().apply { setColor(bgCard); cornerRadius = 22f; setStroke(2, stroke) }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 20 }
        }
        debugView = TextView(this).apply { text = "Waiting for signal..."; textSize = 11f; typeface = Typeface.MONOSPACE; setTextColor(white); setPadding(0, 12, 0, 0); visibility = View.GONE }
        val dbgToggle = TextView(this).apply {
            text = "Live Signal Log ▾"; textSize = 12f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(muted)
            setOnClickListener {
                val show = debugView.visibility == View.GONE
                debugView.visibility = if (show) View.VISIBLE else View.GONE
                text = if (show) "Live Signal Log ▴" else "Live Signal Log ▾"
            }
        }
        dbgCard.addView(dbgToggle); dbgCard.addView(debugView)

        val blocks = listOf<View>(header, row, metaLine, sigCard, smart, audio, dbgCard)
        blocks.forEachIndexed { idx, v ->
            root.addView(v)
            v.alpha = 0f; v.translationY = 28f
            v.animate().alpha(1f).translationY(0f).setStartDelay(idx * 55L).setDuration(300L).setInterpolator(DecelerateInterpolator()).start()
        }
        scroll.addView(root); setContentView(scroll)
    }

    private fun makeSection(h: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(28, 22, 28, 22)
        background = GradientDrawable().apply { setColor(bgCard); cornerRadius = 22f; setStroke(2, stroke) }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 20 }
        addView(TextView(context).apply { text = h; textSize = 11f; letterSpacing = 0.09f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(white); setPadding(0, 0, 0, 12) })
    }

    private fun makeBtn(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label; textSize = 13f; gravity = Gravity.CENTER; setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        setTextColor(white); setPadding(18, 24, 18, 24)
        background = GradientDrawable().apply { setColor(Color.parseColor("#181A22")); cornerRadius = 16f; setStroke(2, stroke) }
        setOnClickListener {
            animate().scaleX(0.96f).scaleY(0.96f).setDuration(70L).withEndAction {
                animate().scaleX(1f).scaleY(1f).setDuration(110L).start()
            }.start()
            onClick()
        }
    }

    private fun makeSwitch(label: String, init: Boolean, cb: (Boolean) -> Unit) = Switch(this).apply {
        text = label; isChecked = init; textSize = 14f; setTextColor(white); setPadding(0, 9, 0, 9)
        thumbTintList = ColorStateList.valueOf(white); trackTintList = ColorStateList.valueOf(stroke)
        setOnCheckedChangeListener { _, c -> cb(c) }
    }

    private fun makeBatteryCard(label: String, iconRes: Int): Pair<LinearLayout, CardRefs> {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(16, 20, 16, 18)
            background = GradientDrawable().apply { setColor(bgCard); cornerRadius = 22f; setStroke(2, stroke) }
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = 5; marginEnd = 5 }
        }
        val icon = ImageView(this).apply { setImageResource(iconRes); layoutParams = LinearLayout.LayoutParams(68, 68) }
        val lbl = TextView(this).apply { text = label; textSize = 10f; letterSpacing = 0.09f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(muted); setPadding(0, 6, 0, 2) }
        val pct = TextView(this).apply { text = "--%"; textSize = 22f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(white); setPadding(0, 4, 0, 8) }
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progressTintList = ColorStateList.valueOf(white); layoutParams = LinearLayout.LayoutParams(-1, 10) }
        val sub = TextView(this).apply { text = "Offline"; textSize = 10f; gravity = Gravity.CENTER; setTextColor(muted); setPadding(0, 8, 0, 0) }
        card.addView(icon); card.addView(lbl); card.addView(pct); card.addView(bar); card.addView(sub)
        return card to CardRefs(icon, pct, bar, sub)
    }

    private fun animateBar(bar: ProgressBar, target: Int) {
        ObjectAnimator.ofInt(bar, "progress", bar.progress, target.coerceIn(0, 100)).setDuration(380L).start()
    }

    private fun setPulse(active: Boolean) {
        if (active && pulseAnim == null) {
            pulseDot.setTextColor(white)
            pulseAnim = ObjectAnimator.ofFloat(pulseDot, "alpha", 1f, 0.2f).apply {
                duration = 950L; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE; start()
            }
        } else if (!active) {
            pulseAnim?.cancel(); pulseAnim = null; pulseDot.alpha = 1f; pulseDot.setTextColor(red)
        }
    }

    private fun updateUi(s: AirPodsState?) {
        val prefs = getSharedPreferences(AirPodsMonitorService.PREFS_NAME, MODE_PRIVATE)
        if (s == null) {
            setPulse(false); sessionStartMs = 0L
            val last = prefs.getString("last_seen_str", null)
            statusBadge.text = if (last != null) "Offline • Last seen $last" else "Offline • Disconnected"
            statusBadge.setTextColor(red)
            bindCard(leftCard, -1, false, "Offline", false)
            bindCard(rightCard, -1, false, "Offline", false)
            bindCard(caseCard, -1, false, "Offline", false)
            metaLine.text = ""; signalLabel.text = "No signal detected"; animateBar(signalBar, 0)
            debugView.text = "No active signal (disconnected)"; return
        }
        setPulse(true)
        if (sessionStartMs == 0L) sessionStartMs = System.currentTimeMillis()
        val nowStr = SimpleDateFormat("hh:mm a", Locale.US).format(Date())
        prefs.edit().putString("last_seen_str", nowStr).apply()

        val strength = ((s.rssi + 90) * 100 / 55).coerceIn(5, 100)
        val q = when { strength >= 70 -> "Strong"; strength >= 40 -> "Good"; else -> "Weak" }
        statusBadge.text = "${s.modelName} • $q (${s.rssi} dBm)"; statusBadge.setTextColor(white)
        signalLabel.text = "Proximity: $strength%  ($q • ${s.rssi} dBm)"
        animateBar(signalBar, strength)

        bindCard(leftCard, s.leftBattery, s.leftCharging, (if (s.leftInEar) "In Ear" else "Out") + if (s.leftIsMic) " • Mic" else "", s.leftInEar)
        bindCard(rightCard, s.rightBattery, s.rightCharging, (if (s.rightInEar) "In Ear" else "Out") + if (!s.leftIsMic) " • Mic" else "", s.rightInEar)
        bindCard(caseCard, s.caseBattery, s.caseCharging, if (s.caseCharging) "Charging" else "Standby", false)

        val budMin = listOf(s.leftBattery, s.rightBattery).filter { it >= 0 }.minOrNull() ?: -1
        val bH = if (budMin >= 0) "%.1fh".format(budMin * 0.05) else "--"
        val cH = if (s.caseBattery >= 0) "%.1fh".format(s.caseBattery * 0.25) else "--"
        val mins = ((System.currentTimeMillis() - sessionStartMs) / 60_000L).coerceAtLeast(1L)
        val gap = if (s.leftBattery >= 0 && s.rightBattery >= 0) abs(s.leftBattery - s.rightBattery) else 0
        val bal = if (gap >= 20) "⚠ Gap ${gap}%" else "Balanced"
        metaLine.text = "Est. $bH buds • $cH case • ${mins}m • $bal"
        debugView.text = synchronized(AirPodsMonitorService.debugLog) { AirPodsMonitorService.debugLog.joinToString("\n") }.ifEmpty { "Waiting..." }
    }

    private fun bindCard(c: CardRefs, pct: Int, chg: Boolean, label: String, floatUp: Boolean) {
        c.icon.animate().translationY(if (floatUp) -8f else 0f).setDuration(250L).start()
        if (pct < 0) { c.pct.text = "--%"; c.pct.setTextColor(muted); animateBar(c.bar, 0); c.sub.text = label }
        else {
            val col = if (pct <= 20) red else white
            c.pct.text = if (chg) "⚡$pct%" else "$pct%"; c.pct.setTextColor(col)
            c.bar.progressTintList = ColorStateList.valueOf(col); animateBar(c.bar, pct)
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
