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
    data class RingRefs(val ring: RadialBatteryView, val icon: ImageView, val pct: TextView, val sub: TextView)
    private lateinit var pulseDot: TextView
    private lateinit var statusBadge: TextView
    private lateinit var metaLine: TextView
    private lateinit var leftRing: RingRefs
    private lateinit var rightRing: RingRefs
    private lateinit var caseRing: RingRefs
    private lateinit var sparkline: BatterySparklineView
    private lateinit var radarView: SonarRadarView
    private lateinit var radarDist: TextView
    private lateinit var radarDbm: TextView
    private lateinit var radarBar: ProgressBar
    private lateinit var volGuard: TextView
    private lateinit var sleepStatus: TextView
    private var sleepTimer: CountDownTimer? = null
    private lateinit var debugView: TextView
    private val pages = mutableListOf<View>()
    private val navBtns = mutableListOf<TextView>()
    private var pulseAnim: ObjectAnimator? = null
    private var sessionStartMs = 0L

    private val bgMain = Color.parseColor("#050507")
    private val bgCard = Color.parseColor("#0E1015")
    private val stroke = Color.parseColor("#262933")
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

    override fun onResume() { super.onResume(); updateVolGuard(); updateUi(AirPodsMonitorService.latestState) }
    override fun onDestroy() { pulseAnim?.cancel(); sleepTimer?.cancel(); AirPodsMonitorService.onStateUpdate = null; super.onDestroy() }

    private fun buildUi() {
        val prefs = getSharedPreferences(AirPodsMonitorService.PREFS_NAME, MODE_PRIVATE)
        val shell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bgMain) }
        ViewCompat.setOnApplyWindowInsetsListener(shell) { v, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, b.top + 12, 0, b.bottom); ins
        }

        // Top Bar
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(40, 20, 40, 18) }
        val logoBox = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(94, 94).apply { marginEnd = 20 }
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 24f; setStroke(2, stroke) }
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_launcher_foreground); setPadding(6, 6, 6, 6) })
        }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(this).apply { text = "ViPods"; textSize = 24f; setTypeface(Typeface.SANS_SERIF, Typeface.BOLD); setTextColor(white) })
        val sRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        pulseDot = TextView(this).apply { text = "● "; textSize = 11f; setTextColor(red) }
        statusBadge = TextView(this).apply { text = "Offline"; textSize = 12f; typeface = Typeface.MONOSPACE; setTextColor(muted) }
        sRow.addView(pulseDot); sRow.addView(statusBadge)
        titleCol.addView(sRow); header.addView(logoBox); header.addView(titleCol)

        val contentFrame = FrameLayout(this).apply { layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) }

        // TAB 1: PODS
        val podsScroll = ScrollView(this)
        val podsCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(36, 8, 36, 36) }
        val ringRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val (lV, lR) = makeRingCard("LEFT", R.drawable.ic_pod_left)
        val (rV, rR) = makeRingCard("RIGHT", R.drawable.ic_pod_right)
        val (cV, cR) = makeRingCard("CASE", R.drawable.ic_pod_case)
        leftRing = lR; rightRing = rR; caseRing = cR
        ringRow.addView(lV); ringRow.addView(rV); ringRow.addView(cV)

        metaLine = TextView(this).apply { text = "Waiting for AirPods 4..."; textSize = 11f; gravity = Gravity.CENTER; typeface = Typeface.MONOSPACE; setTextColor(muted); setPadding(0, 22, 0, 8) }

        val chartCard = makeSection("SESSION DRAIN CURVE")
        sparkline = BatterySparklineView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, 260) }
        chartCard.addView(sparkline)
        chartCard.addView(TextView(this).apply {
            text = "Solid: Left   •   Dashed: Right   •   Dim: Case"; textSize = 10f; gravity = Gravity.CENTER; setTextColor(muted); setPadding(0, 10, 0, 0)
        })
        volGuard = TextView(this).apply { text = "Safe Listening"; textSize = 11f; gravity = Gravity.CENTER; typeface = Typeface.MONOSPACE; setTextColor(muted); setPadding(0, 0, 0, 6) }
        val sleepCard = makeSection("SLEEP TIMER (AUTO-PAUSE)")
        sleepStatus = TextView(this).apply { text = "Off"; textSize = 14f; gravity = Gravity.CENTER; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(white); setPadding(0, 0, 0, 12) }
        val sleepRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m", 0 to "Off").forEachIndexed { idx, (mins, lbl) ->
            sleepRow.addView(makeBtn(lbl) { setSleepTimer(mins) }.apply {
                textSize = 11f; setPadding(6, 18, 6, 18)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { if (idx < 4) marginEnd = 6 }
            })
        }
        sleepCard.addView(sleepStatus); sleepCard.addView(sleepRow)
        podsCol.addView(ringRow); podsCol.addView(metaLine); podsCol.addView(volGuard); podsCol.addView(chartCard); podsCol.addView(sleepCard)
        podsScroll.addView(podsCol)

        // TAB 2: RADAR
        val radarScroll = ScrollView(this)
        val radarCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(36, 12, 36, 36) }
        val radarCard = makeSection("PROXIMITY SONAR").apply { gravity = Gravity.CENTER_HORIZONTAL }
        radarView = SonarRadarView(this).apply { layoutParams = LinearLayout.LayoutParams(540, 540).apply { gravity = Gravity.CENTER_HORIZONTAL } }
        radarDist = TextView(this).apply { text = "Searching..."; textSize = 20f; gravity = Gravity.CENTER; setTypeface(Typeface.SANS_SERIF, Typeface.BOLD); setTextColor(white); setPadding(0, 14, 0, 4) }
        radarDbm = TextView(this).apply { text = "Signal: -- dBm"; textSize = 12f; gravity = Gravity.CENTER; typeface = Typeface.MONOSPACE; setTextColor(muted) }
        radarBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progress = 0; progressTintList = ColorStateList.valueOf(white)
            layoutParams = LinearLayout.LayoutParams(-1, 14).apply { topMargin = 16 }
        }
        radarCard.addView(radarView); radarCard.addView(radarDist); radarCard.addView(radarDbm); radarCard.addView(radarBar)

        val pingCard = makeSection("AUDIO LOCATOR")
        val pingRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pingRow.addView(makeBtn("Ping Left") { AudioTools.playLocatorChime(1f, 0f); Toast.makeText(this, "Pinging LEFT bud", Toast.LENGTH_SHORT).show() }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = 10 } })
        pingRow.addView(makeBtn("Ping Right") { AudioTools.playLocatorChime(0f, 1f); Toast.makeText(this, "Pinging RIGHT bud", Toast.LENGTH_SHORT).show() }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        pingCard.addView(pingRow)
        val careCard = makeSection("ACOUSTIC CARE & SOUND CHECK")
        careCard.addView(makeBtn("Water / Dust Eject (165 Hz)") {
            AudioTools.playWaterEject(); Toast.makeText(this, "Running 165 Hz eject pulse (6s)", Toast.LENGTH_SHORT).show()
        })
        careCard.addView(makeBtn("Stereo L/R Balance Check") {
            AudioTools.playStereoCheck(); Toast.makeText(this, "Playing: Left → Right → Both", Toast.LENGTH_SHORT).show()
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 } })
        radarCol.addView(radarCard); radarCol.addView(pingCard); radarCol.addView(careCard)
        radarScroll.addView(radarCol)

        // TAB 3: CONTROLS
        val ctrlScroll = ScrollView(this)
        val ctrlCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(36, 8, 36, 36) }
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
        smart.addView(makeBtn("Preview Lid Pop-Up") {
            if (!Settings.canDrawOverlays(this)) startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            else LidPopupOverlay.show(this, AirPodsMonitorService.latestState ?: AirPodsState("AirPods 4", "1920", 90, 90, 60, false, false, false, true, true, true, -48, ""))
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 14 } })

        val sys = makeSection("AUDIO & SWITCHER")
        sys.addView(makeBtn("Dolby Atmos / Spatial Audio") {
            try { startActivity(Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName).putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)) }
            catch (_: Exception) { startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }
        })
        sys.addView(makeBtn("Switch Device (Mac ↔ Moto)") { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 } })

        val dbgCard = makeSection("LIVE SIGNAL LOG")
        debugView = TextView(this).apply { text = "Waiting for signal..."; textSize = 11f; typeface = Typeface.MONOSPACE; setTextColor(muted) }
        dbgCard.addView(debugView)
        ctrlCol.addView(smart); ctrlCol.addView(sys); ctrlCol.addView(dbgCard)
        ctrlScroll.addView(ctrlCol)

        pages += listOf(podsScroll, radarScroll, ctrlScroll)
        pages.forEachIndexed { idx, p -> p.visibility = if (idx == 0) View.VISIBLE else View.GONE; contentFrame.addView(p) }

        // Bottom Navigation Bar
        val navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(24, 14, 24, 18)
            background = GradientDrawable().apply { setColor(bgCard); setStroke(2, stroke) }
        }
        listOf("Pods", "Radar", "Controls").forEachIndexed { idx, label ->
            val btn = TextView(this).apply {
                text = label; textSize = 13f; gravity = Gravity.CENTER; setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                setPadding(0, 22, 0, 22); layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = 6; marginEnd = 6 }
                setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); selectTab(idx) }
            }
            navBtns += btn; navBar.addView(btn)
        }
        selectTab(0)
        shell.addView(header); shell.addView(contentFrame); shell.addView(navBar)
        setContentView(shell)
    }

    private fun selectTab(active: Int) {
        pages.forEachIndexed { i, p ->
            if (i == active) { p.visibility = View.VISIBLE; p.alpha = 0f; p.animate().alpha(1f).setDuration(180L).start() }
            else p.visibility = View.GONE
        }
        navBtns.forEachIndexed { i, b ->
            val sel = i == active
            b.setTextColor(if (sel) Color.BLACK else muted)
            b.background = GradientDrawable().apply { setColor(if (sel) white else Color.TRANSPARENT); cornerRadius = 28f }
        }
    }

    private fun makeSection(h: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(28, 22, 28, 22)
        background = GradientDrawable().apply { setColor(bgCard); cornerRadius = 28f; setStroke(2, stroke) }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 18 }
        addView(TextView(context).apply { text = h; textSize = 11f; letterSpacing = 0.08f; setTypeface(Typeface.SANS_SERIF, Typeface.BOLD); setTextColor(muted); setPadding(0, 0, 0, 12) })
    }

    private fun makeBtn(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label; textSize = 13f; gravity = Gravity.CENTER; setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
        setTextColor(white); setPadding(18, 24, 18, 24)
        background = GradientDrawable().apply { setColor(Color.parseColor("#181A22")); cornerRadius = 20f; setStroke(2, stroke) }
        setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            animate().scaleX(0.96f).scaleY(0.96f).setDuration(70L).withEndAction { animate().scaleX(1f).scaleY(1f).setDuration(110L).start() }.start()
            onClick()
        }
    }

    private fun makeSwitch(label: String, init: Boolean, cb: (Boolean) -> Unit) = Switch(this).apply {
        text = label; isChecked = init; textSize = 14f; setTextColor(white); setPadding(0, 9, 0, 9)
        thumbTintList = ColorStateList.valueOf(white); trackTintList = ColorStateList.valueOf(stroke)
        setOnCheckedChangeListener { v, c -> v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); cb(c) }
    }

    private fun makeRingCard(label: String, iconRes: Int): Pair<LinearLayout, RingRefs> {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(12, 20, 12, 18)
            background = GradientDrawable().apply { setColor(bgCard); cornerRadius = 28f; setStroke(2, stroke) }
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = 5; marginEnd = 5 }
        }
        val box = FrameLayout(this).apply { layoutParams = LinearLayout.LayoutParams(170, 170) }
        val ring = RadialBatteryView(this).apply { layoutParams = FrameLayout.LayoutParams(-1, -1) }
        val icon = ImageView(this).apply { setImageResource(iconRes); layoutParams = FrameLayout.LayoutParams(62, 62, Gravity.CENTER) }
        box.addView(ring); box.addView(icon)
        val lbl = TextView(this).apply { text = label; textSize = 10f; letterSpacing = 0.08f; setTypeface(Typeface.SANS_SERIF, Typeface.BOLD); setTextColor(muted); setPadding(0, 2, 0, 0) }
        val pct = TextView(this).apply { text = "--%"; textSize = 21f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(white); setPadding(0, 2, 0, 2) }
        val sub = TextView(this).apply { text = "Offline"; textSize = 10f; gravity = Gravity.CENTER; setTextColor(muted) }
        card.addView(box); card.addView(lbl); card.addView(pct); card.addView(sub)
        return card to RingRefs(ring, icon, pct, sub)
    }

    private fun setPulse(active: Boolean) {
        if (active && pulseAnim == null) {
            pulseDot.setTextColor(white)
            pulseAnim = ObjectAnimator.ofFloat(pulseDot, "alpha", 1f, 0.2f).apply { duration = 950L; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE; start() }
        } else if (!active) { pulseAnim?.cancel(); pulseAnim = null; pulseDot.alpha = 1f; pulseDot.setTextColor(red) }
    }

    private fun updateUi(s: AirPodsState?) {
        val prefs = getSharedPreferences(AirPodsMonitorService.PREFS_NAME, MODE_PRIVATE)
        if (s == null) {
            setPulse(false); sessionStartMs = 0L
            val last = prefs.getString("last_seen_str", null)
            statusBadge.text = if (last != null) "Offline • Last seen $last" else "Offline • Disconnected"
            statusBadge.setTextColor(red)
            bindRing(leftRing, -1, false, "Offline", false); bindRing(rightRing, -1, false, "Offline", false); bindRing(caseRing, -1, false, "Offline", false)
            metaLine.text = "Open case or insert buds to connect"
            radarView.updateSignal(null); radarDist.text = "Out of Range"; radarDbm.text = "Signal: -- dBm  •  0%"; radarBar.progress = 0; updateVolGuard()
            debugView.text = "No active signal (disconnected)"; return
        }
        setPulse(true)
        if (sessionStartMs == 0L) sessionStartMs = System.currentTimeMillis()
        prefs.edit().putString("last_seen_str", SimpleDateFormat("hh:mm a", Locale.US).format(Date())).apply()

        statusBadge.text = "${s.modelName} • ${s.rssi} dBm"; statusBadge.setTextColor(white)
        bindRing(leftRing, s.leftBattery, s.leftCharging, (if (s.leftInEar) "In Ear" else "Out") + if (s.leftIsMic) " • Mic" else "", s.leftInEar)
        bindRing(rightRing, s.rightBattery, s.rightCharging, (if (s.rightInEar) "In Ear" else "Out") + if (!s.leftIsMic) " • Mic" else "", s.rightInEar)
        bindRing(caseRing, s.caseBattery, s.caseCharging, if (s.caseCharging) "Charging" else "Standby", false)
        sparkline.pushSample(s.leftBattery, s.rightBattery, s.caseBattery)

        val budMin = listOf(s.leftBattery, s.rightBattery).filter { it >= 0 }.minOrNull() ?: -1
        val bH = if (budMin >= 0) "%.1fh".format(budMin * 0.05) else "--"
        val cH = if (s.caseBattery >= 0) "%.1fh".format(s.caseBattery * 0.25) else "--"
        val mins = ((System.currentTimeMillis() - sessionStartMs) / 60_000L).coerceAtLeast(1L)
        val gap = if (s.leftBattery >= 0 && s.rightBattery >= 0) abs(s.leftBattery - s.rightBattery) else 0
        metaLine.text = "Est. $bH buds • $cH case • ${mins}m • ${if (gap >= 20) "⚠ Gap ${gap}%" else "Balanced"}"

        radarView.updateSignal(s.rssi)
        radarDist.text = when { s.rssi >= -52 -> "Right Next to You (~0.5m)"; s.rssi >= -65 -> "Nearby (~1–2m)"; s.rssi >= -76 -> "Same Room (~3–5m)"; else -> "Far (~6m+)" }
        val sigPct = ((s.rssi + 90) * 100 / 55).coerceIn(5, 100)
        radarDbm.text = "Signal: ${s.rssi} dBm  •  $sigPct%  •  Live"
        ObjectAnimator.ofInt(radarBar, "progress", radarBar.progress, sigPct).setDuration(300L).start()
        updateVolGuard()
        debugView.text = synchronized(AirPodsMonitorService.debugLog) { AirPodsMonitorService.debugLog.joinToString("\n") }.ifEmpty { "Waiting..." }
    }

    private fun bindRing(c: RingRefs, pct: Int, chg: Boolean, label: String, inEar: Boolean) {
        c.ring.setBattery(pct, inEar || chg)
        c.icon.animate().alpha(if (pct < 0) 0.3f else if (inEar || chg) 1f else 0.55f).translationY(if (inEar) -6f else 0f).setDuration(260L).start()
        if (pct < 0) { c.pct.text = "--%"; c.pct.setTextColor(muted); c.sub.text = label }
        else { c.pct.text = if (chg) "⚡$pct%" else "$pct%"; c.pct.setTextColor(if (pct <= 20) red else white); c.sub.text = if (chg) "Charging" else label }
    }

    private fun updateVolGuard() {
        val am = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        val pct = (am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) * 100) / am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        if (pct > 80) { volGuard.text = "⚠ High Volume ($pct%) — Protect Ears"; volGuard.setTextColor(red) }
        else { volGuard.text = "Safe Listening • Volume $pct%"; volGuard.setTextColor(muted) }
    }

    private fun setSleepTimer(mins: Int) {
        sleepTimer?.cancel(); sleepTimer = null
        if (mins <= 0) { sleepStatus.text = "Off"; return }
        sleepTimer = object : CountDownTimer(mins * 60_000L, 1000L) {
            override fun onTick(ms: Long) { sleepStatus.text = "Pausing in %02d:%02d".format(ms / 60_000L, (ms / 1000L) % 60L) }
            override fun onFinish() {
                sleepStatus.text = "Paused (Timer Done)"
                val am = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
                val t = SystemClock.uptimeMillis()
                am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
                Handler(Looper.getMainLooper()).postDelayed({ am.dispatchMediaKeyEvent(KeyEvent(t + 200L, t + 200L, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0)) }, 100L)
            }
        }.start()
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
