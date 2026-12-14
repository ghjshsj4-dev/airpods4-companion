package com.vinay.airpods4

import android.Manifest
import android.animation.*
import android.content.*
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.*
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
    private lateinit var routeBadge: TextView
    private lateinit var waveform: LiveWaveformView
    private lateinit var metaLine: TextView
    private lateinit var volGuard: TextView
    private lateinit var sleepStatus: TextView
    private lateinit var leftRing: RingRefs
    private lateinit var rightRing: RingRefs
    private lateinit var caseRing: RingRefs
    private lateinit var sparkline: BatterySparklineView
    private lateinit var radarView: SonarRadarView
    private lateinit var radarDist: TextView
    private lateinit var radarCoach: TextView
    private lateinit var radarDbm: TextView
    private lateinit var radarBar: ProgressBar
    private lateinit var rssiGraph: RssiWaveGraphView
    private lateinit var hexView: TextView
    private lateinit var debugView: TextView
    private val pages = mutableListOf<View>()
    private val navBtns = mutableListOf<TextView>()
    private var pulseAnim: ObjectAnimator? = null
    private var sleepTimer: CountDownTimer? = null
    private var pomoTimer: CountDownTimer? = null
    private var sessionStartMs = 0L
    private var activeTab = 0
    private var prevRssi: Int? = null
    private var peakRssi = -100
    private var lastHapticMs = 0L

    private val bgCard = Color.parseColor("#0E1015")
    private val stroke = Color.parseColor("#262933")
    private val white = Color.parseColor("#F8FAFC")
    private val muted = Color.parseColor("#7A8091")
    private val red = Color.parseColor("#F87171")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ViPodsV45Bridge.install(this)
        buildUi()
        AirPodsMonitorService.onStateUpdate = { s -> runOnUiThread { updateUi(s) } }
        updateUi(AirPodsMonitorService.latestState)
        ensurePermissionsAndStart()
    }

    override fun onResume() { super.onResume(); updateVolGuard(); updateUi(AirPodsMonitorService.latestState) }
    override fun onDestroy() {
        pulseAnim?.cancel(); sleepTimer?.cancel(); pomoTimer?.cancel()
        SoundLab.stop(); ViPodsExtras.shutdownTts()
        AirPodsMonitorService.onStateUpdate = null; super.onDestroy()
    }

    private fun buildUi() {
        val prefs = getSharedPreferences(AirPodsMonitorService.PREFS_NAME, MODE_PRIVATE)
        val bgMain = if (prefs.getBoolean("amoled_black", false)) Color.BLACK else Color.parseColor("#050507")
        val nick = prefs.getString("device_nickname", "ViPods")?.ifBlank { "ViPods" } ?: "ViPods"

        val rootFrame = FrameLayout(this).apply { setBackgroundColor(bgMain) }
        val shell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        ViewCompat.setOnApplyWindowInsetsListener(shell) { v, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, b.top + 10, 0, b.bottom); ins
        }

        // Top Header + Live Waveform
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(36, 18, 36, 14) }
        val logoBox = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(90, 90).apply { marginEnd = 18 }
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 22f; setStroke(2, stroke) }
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_launcher_foreground); setPadding(5, 5, 5, 5) })
        }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        titleCol.addView(TextView(this).apply { text = nick; textSize = 23f; setTypeface(Typeface.SANS_SERIF, Typeface.BOLD); setTextColor(white) })
        val sRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        pulseDot = TextView(this).apply { text = "● "; textSize = 11f; setTextColor(red) }
        statusBadge = TextView(this).apply { text = "Offline"; textSize = 11f; typeface = Typeface.MONOSPACE; setTextColor(muted) }
        sRow.addView(pulseDot); sRow.addView(statusBadge); titleCol.addView(sRow)
        waveform = LiveWaveformView(this).apply { layoutParams = LinearLayout.LayoutParams(130, 44) }
        header.addView(logoBox); header.addView(titleCol); header.addView(waveform)

        val contentFrame = FrameLayout(this).apply { layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) }

        // TAB 1: PODS
        val podsCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(34, 6, 34, 34) }
        val ringRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val (lV, lR) = makeRingCard("LEFT", R.drawable.ic_pod_left)
        val (rV, rR) = makeRingCard("RIGHT", R.drawable.ic_pod_right)
        val (cV, cR) = makeRingCard("CASE", R.drawable.ic_pod_case)
        leftRing = lR; rightRing = rR; caseRing = cR
        ringRow.addView(lV); ringRow.addView(rV); ringRow.addView(cV)

        metaLine = TextView(this).apply { text = "Waiting for AirPods 4..."; textSize = 11f; gravity = Gravity.CENTER; typeface = Typeface.MONOSPACE; setTextColor(muted); setPadding(0, 18, 0, 4) }
        volGuard = TextView(this).apply { text = "Safe Listening"; textSize = 11f; gravity = Gravity.CENTER; typeface = Typeface.MONOSPACE; setTextColor(muted); setPadding(0, 0, 0, 2) }
        routeBadge = TextView(this).apply { text = ""; textSize = 10f; gravity = Gravity.CENTER; typeface = Typeface.MONOSPACE; setTextColor(muted); setPadding(0, 0, 0, 6) }

        val chartCard = ViPodsTabs.sec(this, "SESSION DRAIN CURVE")
        sparkline = BatterySparklineView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, 220) }
        chartCard.addView(sparkline)

        val sleepCard = ViPodsTabs.sec(this, "SLEEP TIMER (AUTO-PAUSE)")
        sleepStatus = TextView(this).apply { text = "Off"; textSize = 13f; gravity = Gravity.CENTER; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(white); setPadding(0, 0, 0, 10) }
        val sleepRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m", 0 to "Off").forEachIndexed { i, (m, l) ->
            sleepRow.addView(ViPodsTabs.btn(this, l) { setSleepTimer(m) }.apply {
                textSize = 11f; setPadding(4, 16, 4, 16)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { if (i < 4) marginEnd = 6 }
            })
        }
        sleepCard.addView(sleepStatus); sleepCard.addView(sleepRow)
        podsCol.addView(ringRow); podsCol.addView(metaLine); podsCol.addView(volGuard); podsCol.addView(routeBadge); podsCol.addView(chartCard); podsCol.addView(sleepCard)
        val podsScroll = ScrollView(this).apply { addView(podsCol) }

        // TAB 2: RADAR
        val radarCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(34, 8, 34, 34) }
        val radarCard = ViPodsTabs.sec(this, "PROXIMITY SONAR & HOT/COLD COACH").apply { gravity = Gravity.CENTER_HORIZONTAL }
        radarView = SonarRadarView(this).apply { layoutParams = LinearLayout.LayoutParams(480, 480).apply { gravity = Gravity.CENTER_HORIZONTAL } }
        radarDist = TextView(this).apply { text = "Searching..."; textSize = 19f; gravity = Gravity.CENTER; setTypeface(Typeface.SANS_SERIF, Typeface.BOLD); setTextColor(white); setPadding(0, 10, 0, 2) }
        radarCoach = TextView(this).apply { text = "Walk slowly to calibrate"; textSize = 12f; gravity = Gravity.CENTER; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(muted) }
        radarDbm = TextView(this).apply { text = "Signal: -- dBm • 0%"; textSize = 11f; gravity = Gravity.CENTER; typeface = Typeface.MONOSPACE; setTextColor(muted); setPadding(0, 4, 0, 10) }
        radarBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progressTintList = ColorStateList.valueOf(white); layoutParams = LinearLayout.LayoutParams(-1, 12) }
        rssiGraph = RssiWaveGraphView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, 110).apply { topMargin = 14 } }
        radarCard.addView(radarView); radarCard.addView(radarDist); radarCard.addView(radarCoach); radarCard.addView(radarDbm); radarCard.addView(radarBar); radarCard.addView(rssiGraph)

        val locCard = ViPodsTabs.sec(this, "FIND & RECOVERY TOOLS")
        val pRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pRow.addView(ViPodsTabs.btn(this, "Ping Left") { AudioTools.playLocatorChime(1f, 0f) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = 8 } })
        pRow.addView(ViPodsTabs.btn(this, "Ping Right") { AudioTools.playLocatorChime(0f, 1f) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        val pRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 } }
        pRow2.addView(ViPodsTabs.btn(this, "Escalating Alarm") {
            val on = SoundLab.startEscalatingAlarm()
            Toast.makeText(this, if (on) "Alarm ramping up (tap again to stop)" else "Alarm stopped", Toast.LENGTH_SHORT).show()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = 8 } })
        pRow2.addView(ViPodsTabs.btn(this, "Flashlight") {
            val on = ViPodsExtras.toggleFlashlight(this)
            Toast.makeText(this, if (on) "Flashlight ON" else "Flashlight OFF", Toast.LENGTH_SHORT).show()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        locCard.addView(pRow); locCard.addView(pRow2)
        locCard.addView(ViPodsTabs.btn(this, "Open Last-Known GPS Pin in Maps") {
            if (!ViPodsExtras.openMapsPin(this)) Toast.makeText(this, "No GPS pin saved yet (connect AirPods once)", Toast.LENGTH_SHORT).show()
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 } })
        radarCol.addView(radarCard); radarCol.addView(locCard)
        val radarScroll = ScrollView(this).apply { addView(radarCol) }

        // TAB 3: LAB & TAB 4: CONTROLS
        val labScroll = ViPodsTabs.buildLabTab(this) { m, tv -> startPomodoro(m, tv) }
        val (ctrlScroll, hv, lv) = ViPodsTabs.buildControlsTab(this) { recreate() }
        hexView = hv; debugView = lv

        pages += listOf(podsScroll, radarScroll, labScroll, ctrlScroll)
        pages.forEachIndexed { i, p -> p.visibility = if (i == 0) View.VISIBLE else View.GONE; contentFrame.addView(p) }

        // 4-Tab Bottom Bar
        val navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(18, 12, 18, 16)
            background = GradientDrawable().apply { setColor(bgCard); setStroke(2, stroke) }
        }
        listOf("Pods", "Radar", "Lab", "Controls").forEachIndexed { idx, label ->
            val b = TextView(this).apply {
                text = label; textSize = 12f; gravity = Gravity.CENTER; setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                setPadding(0, 20, 0, 20); layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = 4; marginEnd = 4 }
                setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); selectTab(idx) }
            }
            navBtns += b; navBar.addView(b)
        }
        selectTab(0)
        shell.addView(header); shell.addView(contentFrame); shell.addView(navBar)
        rootFrame.addView(shell)

        // Cinematic App-Launch Double-Chevron Splash Overlay
        val splash = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val sLogo = ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_foreground)
            layoutParams = FrameLayout.LayoutParams(240, 240, Gravity.CENTER)
            scaleX = 0.6f; scaleY = 0.6f; alpha = 0f
        }
        splash.addView(sLogo); rootFrame.addView(splash)
        sLogo.animate().scaleX(1.05f).scaleY(1.05f).alpha(1f).setDuration(360L).setInterpolator(DecelerateInterpolator()).withEndAction {
            splash.animate().alpha(0f).setStartDelay(160L).setDuration(240L).withEndAction { rootFrame.removeView(splash) }.start()
        }.start()

        setContentView(rootFrame)
    }

    private fun selectTab(idx: Int) {
        activeTab = idx
        pages.forEachIndexed { i, p ->
            if (i == idx) { p.visibility = View.VISIBLE; p.alpha = 0f; p.animate().alpha(1f).setDuration(170L).start() }
            else p.visibility = View.GONE
        }
        navBtns.forEachIndexed { i, b ->
            val sel = i == idx
            b.setTextColor(if (sel) Color.BLACK else muted)
            b.background = GradientDrawable().apply { setColor(if (sel) white else Color.TRANSPARENT); cornerRadius = 24f }
        }
    }

    private fun makeRingCard(label: String, iconRes: Int): Pair<LinearLayout, RingRefs> {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(10, 18, 10, 16)
            background = GradientDrawable().apply { setColor(bgCard); cornerRadius = 26f; setStroke(2, stroke) }
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = 4; marginEnd = 4 }
        }
        val box = FrameLayout(this).apply { layoutParams = LinearLayout.LayoutParams(160, 160) }
        val ring = RadialBatteryView(this).apply { layoutParams = FrameLayout.LayoutParams(-1, -1) }
        val icon = ImageView(this).apply { setImageResource(iconRes); layoutParams = FrameLayout.LayoutParams(58, 58, Gravity.CENTER) }
        box.addView(ring); box.addView(icon)
        val lbl = TextView(this).apply { text = label; textSize = 10f; setTypeface(Typeface.SANS_SERIF, Typeface.BOLD); setTextColor(muted) }
        val pct = TextView(this).apply { text = "--%"; textSize = 20f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(white) }
        val sub = TextView(this).apply { text = "Offline"; textSize = 10f; gravity = Gravity.CENTER; setTextColor(muted) }
        card.addView(box); card.addView(lbl); card.addView(pct); card.addView(sub)
        return card to RingRefs(ring, icon, pct, sub)
    }

    private fun setPulse(active: Boolean) {
        if (active && pulseAnim == null) {
            pulseDot.setTextColor(white)
            pulseAnim = ObjectAnimator.ofFloat(pulseDot, "alpha", 1f, 0.2f).apply { duration = 900L; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE; start() }
        } else if (!active) { pulseAnim?.cancel(); pulseAnim = null; pulseDot.alpha = 1f; pulseDot.setTextColor(red) }
    }

    private fun updateUi(s: AirPodsState?) {
        val prefs = getSharedPreferences(AirPodsMonitorService.PREFS_NAME, MODE_PRIVATE)
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        waveform.setPlaying(am.isMusicActive)
        routeBadge.text = ViPodsExtras.getAudioRouteInfo(this)
        updateVolGuard()

        if (s == null) {
            setPulse(false); sessionStartMs = 0L; prevRssi = null
            val last = prefs.getString("last_seen_str", null)
            statusBadge.text = if (last != null) "Offline • Last seen $last" else "Offline • Disconnected"
            statusBadge.setTextColor(red)
            bindRing(leftRing, -1, false, "Offline", false); bindRing(rightRing, -1, false, "Offline", false); bindRing(caseRing, -1, false, "Offline", false)
            metaLine.text = "Open case or insert buds to connect"
            radarView.updateSignal(null); radarDist.text = "Out of Range"; radarCoach.text = "No signal"; radarDbm.text = "Signal: -- dBm • 0%"; radarBar.progress = 0
            hexView.text = "Waiting for 27-byte frame..."; debugView.text = "No active signal"; return
        }
        setPulse(true)
        if (sessionStartMs == 0L) { sessionStartMs = System.currentTimeMillis(); ViPodsExtras.saveLastGps(this) }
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

        // Radar Hot/Cold + Peak + Haptic Geiger
        radarView.updateSignal(s.rssi); rssiGraph.push(s.rssi)
        if (s.rssi > peakRssi) peakRssi = s.rssi
        val sigPct = ((s.rssi + 90) * 100 / 55).coerceIn(5, 100)
        radarDist.text = when { s.rssi >= -52 -> "Right Next to You (~0.5m)"; s.rssi >= -65 -> "Nearby (~1–2m)"; s.rssi >= -76 -> "Same Room (~3–5m)"; else -> "Far (~6m+)" }
        val pr = prevRssi
        if (pr != null) {
            radarCoach.text = when {
                s.rssi >= pr + 3 -> "↑ GETTING WARMER  (Best: $peakRssi dBm)"
                s.rssi <= pr - 3 -> "↓ GETTING COLDER  (Best: $peakRssi dBm)"
                else -> "• STEADY SIGNAL  (Best: $peakRssi dBm)"
            }
            radarCoach.setTextColor(if (s.rssi >= pr + 3) white else muted)
        }
        prevRssi = s.rssi
        radarDbm.text = "Signal: ${s.rssi} dBm • $sigPct% • Live"
        ObjectAnimator.ofInt(radarBar, "progress", radarBar.progress, sigPct).setDuration(260L).start()
        if (activeTab == 1) {
            val interval = (1600L - sigPct * 12L).coerceIn(350L, 1600L)
            val now = System.currentTimeMillis()
            if (now - lastHapticMs > interval) { lastHapticMs = now; radarView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
        }

        hexView.text = ViPodsExtras.decode27Bytes(s.rawHex)
        debugView.text = synchronized(AirPodsMonitorService.debugLog) { AirPodsMonitorService.debugLog.joinToString("\n") }.ifEmpty { "Waiting..." }
    }

    private fun bindRing(c: RingRefs, pct: Int, chg: Boolean, label: String, inEar: Boolean) {
        c.ring.setBattery(pct, inEar || chg)
        c.icon.animate().alpha(if (pct < 0) 0.3f else if (inEar || chg) 1f else 0.55f).translationY(if (inEar) -6f else 0f).setDuration(250L).start()
        if (pct < 0) { c.pct.text = "--%"; c.pct.setTextColor(muted); c.sub.text = label }
        else { c.pct.text = if (chg) "⚡$pct%" else "$pct%"; c.pct.setTextColor(if (pct <= 20) red else white); c.sub.text = if (chg) "Charging" else label }
    }

    private fun updateVolGuard() {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val pct = (am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100) / am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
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
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val t = SystemClock.uptimeMillis()
                am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
                Handler(Looper.getMainLooper()).postDelayed({ am.dispatchMediaKeyEvent(KeyEvent(t + 200L, t + 200L, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0)) }, 100L)
            }
        }.start()
    }

    private fun startPomodoro(mins: Int, tv: TextView) {
        pomoTimer?.cancel(); pomoTimer = null
        if (mins <= 0) { tv.text = "Ready (25m Focus / 5m Break)"; return }
        pomoTimer = object : CountDownTimer(mins * 60_000L, 1000L) {
            override fun onTick(ms: Long) { tv.text = "Timer: %02d:%02d".format(ms / 60_000L, (ms / 1000L) % 60L) }
            override fun onFinish() { tv.text = "Session Complete!"; SoundLab.playFreqBurst(880.0, 600) }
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

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        ViPodsV45Bridge.onTouch(ev)
        return super.dispatchTouchEvent(ev)
    }
}
