package com.vinay.airpods4

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : AppCompatActivity() {

    private lateinit var statusBadge: TextView
    private lateinit var modelTitle: TextView
    private lateinit var leftCard: BatteryCardViews
    private lateinit var rightCard: BatteryCardViews
    private lateinit var caseCard: BatteryCardViews
    private lateinit var monitorSwitch: Switch
    private lateinit var spatialBtn: Button

    private var spatialEnabled = false

    private data class BatteryCardViews(
        val percent: TextView,
        val bar: ProgressBar,
        val subStatus: TextView
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences(AirPodsMonitorService.PREFS_NAME, Context.MODE_PRIVATE)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0D0D12"))
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(48, bars.top + 36, 48, bars.bottom + 40)
            insets
        }

        modelTitle = TextView(this).apply {
            text = "Vinay's AirPods 4"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }

        statusBadge = TextView(this).apply {
            text = "Starting background monitor..."
            textSize = 14f
            setTextColor(Color.parseColor("#9BA1A6"))
            setPadding(0, 8, 0, 32)
        }

        val cardsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 3f
        }

        val (lView, lRefs) = createBatteryCard("LEFT")
        val (rView, rRefs) = createBatteryCard("RIGHT")
        val (cView, cRefs) = createBatteryCard("CASE")
        leftCard = lRefs
        rightCard = rRefs
        caseCard = cRefs

        cardsRow.addView(lView)
        cardsRow.addView(rView)
        cardsRow.addView(cView)

        val smartCard = createSectionCard("SMART FEATURES")

        monitorSwitch = createSwitchRow("Background Battery Notification", true) { checked ->
            if (checked) {
                startMonitorIfPermitted()
            } else {
                stopService(Intent(this, AirPodsMonitorService::class.java))
                statusBadge.text = "Background monitor paused"
                statusBadge.setTextColor(Color.parseColor("#9BA1A6"))
            }
        }

        val autoPauseSwitch = createSwitchRow(
            "In-Ear Auto-Pause / Resume",
            prefs.getBoolean(AirPodsMonitorService.KEY_AUTO_PAUSE, true)
        ) { checked ->
            prefs.edit().putBoolean(AirPodsMonitorService.KEY_AUTO_PAUSE, checked).apply()
        }

        val lidPopupSwitch = createSwitchRow(
            "Lid-Open Pop-Up Alert",
            prefs.getBoolean(AirPodsMonitorService.KEY_LID_POPUP, true)
        ) { checked ->
            prefs.edit().putBoolean(AirPodsMonitorService.KEY_LID_POPUP, checked).apply()
        }

        smartCard.addView(monitorSwitch)
        smartCard.addView(autoPauseSwitch)
        smartCard.addView(lidPopupSwitch)

        val audioCard = createSectionCard("AUDIO & LOCATOR STUDIO")

        val findRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 2f
        }

        val findLeftBtn = Button(this).apply {
            text = "Find Left Bud"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(0, 0, 10, 0)
            }
            setOnClickListener {
                Toast.makeText(this@MainActivity, "Chiming LEFT bud...", Toast.LENGTH_SHORT).show()
                AudioTools.playLocatorChime(1.0f, 0.0f)
            }
        }

        val findRightBtn = Button(this).apply {
            text = "Find Right Bud"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(10, 0, 0, 0)
            }
            setOnClickListener {
                Toast.makeText(this@MainActivity, "Chiming RIGHT bud...", Toast.LENGTH_SHORT).show()
                AudioTools.playLocatorChime(0.0f, 1.0f)
            }
        }

        findRow.addView(findLeftBtn)
        findRow.addView(findRightBtn)

        spatialBtn = Button(this).apply {
            text = "Spatial Wide + Bass Boost: OFF"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 16, 0, 0) }
            setOnClickListener {
                spatialEnabled = !spatialEnabled
                text = AudioTools.setSpatialAndBass(spatialEnabled)
            }
        }

        val btSwitchBtn = Button(this).apply {
            text = "Quick Bluetooth Switcher (Mac ↔ Moto)"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 12, 0, 0) }
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            }
        }

        audioCard.addView(findRow)
        audioCard.addView(spatialBtn)
        audioCard.addView(btSwitchBtn)

        root.addView(modelTitle)
        root.addView(statusBadge)
        root.addView(cardsRow)
        root.addView(smartCard)
        root.addView(audioCard)

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun createSectionCard(header: String): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 28, 32, 28)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A1A24"))
                cornerRadius = 36f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 28, 0, 0) }
        }
        val title = TextView(this).apply {
            text = header
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#8E929B"))
            setPadding(0, 0, 0, 16)
        }
        box.addView(title)
        return box
    }

    private fun createSwitchRow(label: String, initial: Boolean, onChange: (Boolean) -> Unit): Switch {
        return Switch(this).apply {
            text = label
            isChecked = initial
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(0, 14, 0, 14)
            setOnCheckedChangeListener { _, isChecked -> onChange(isChecked) }
        }
    }

    private fun createBatteryCard(label: String): Pair<LinearLayout, BatteryCardViews> {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(24, 32, 24, 32)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A1A24"))
                cornerRadius = 36f
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(8, 0, 8, 0)
            }
        }

        val lbl = TextView(this).apply {
            text = label
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#8E929B"))
        }

        val pct = TextView(this).apply {
            text = "--%"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, 16, 0, 16)
        }

        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 16)
        }

        val sub = TextView(this).apply {
            text = "—"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#A0A4AD"))
            setPadding(0, 16, 0, 0)
        }

        card.addView(lbl)
        card.addView(pct)
        card.addView(bar)
        card.addView(sub)

        return card to BatteryCardViews(pct, bar, sub)
    }

    private fun updateUi(s: AirPodsState) {
        modelTitle.text = "Vinay's ${s.modelName}"
        statusBadge.text = "Live • RSSI ${s.rssi} dBm • Hits: ${AirPodsMonitorService.hitCount}"
        statusBadge.setTextColor(Color.parseColor("#4ADE80"))

        val leftLabel = buildString {
            append(if (s.leftInEar) "In Ear" else "Out")
            if (s.leftIsMic) append(" • Mic")
        }
        val rightLabel = buildString {
            append(if (s.rightInEar) "In Ear" else "Out")
            if (!s.leftIsMic) append(" • Mic")
        }

        bindCard(leftCard, s.leftBattery, s.leftCharging, leftLabel)
        bindCard(rightCard, s.rightBattery, s.rightCharging, rightLabel)
        bindCard(caseCard, s.caseBattery, s.caseCharging, if (s.caseCharging) "Charging" else "Standby")
    }

    private fun bindCard(c: BatteryCardViews, pct: Int, charging: Boolean, stateLabel: String) {
        if (pct < 0) {
            c.percent.text = "--"
            c.bar.progress = 0
            c.subStatus.text = "Not detected"
        } else {
            c.percent.text = if (charging) "⚡$pct%" else "$pct%"
            c.bar.progress = pct
            c.subStatus.text = if (charging) "Charging" else stateLabel
        }
    }

    override fun onResume() {
        super.onResume()
        AirPodsMonitorService.onStateUpdate = { updateUi(it) }
        AirPodsMonitorService.latestState?.let { updateUi(it) }
        if (monitorSwitch.isChecked) {
            startMonitorIfPermitted()
        }
    }

    override fun onPause() {
        super.onPause()
        AirPodsMonitorService.onStateUpdate = null
    }

    override fun onRequestPermissionsResult(req: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(req, perms, res)
        if (req == 301) {
            startMonitorIfPermitted()
        }
    }

    private fun startMonitorIfPermitted() {
        val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_SCAN)
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter {
            ActivityCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 301)
            return
        }

        if (!AirPodsMonitorService.isRunning) {
            val intent = Intent(this, AirPodsMonitorService::class.java)
            ContextCompat.startForegroundService(this, intent)
            statusBadge.text = "Background monitor active"
            statusBadge.setTextColor(Color.parseColor("#4ADE80"))
        }
    }
}
