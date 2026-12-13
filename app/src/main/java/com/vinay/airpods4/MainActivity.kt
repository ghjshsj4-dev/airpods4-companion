package com.vinay.airpods4

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : AppCompatActivity() {

    private lateinit var statusBadge: TextView
    private lateinit var modelTitle: TextView
    private lateinit var leftCard: BatteryCardViews
    private lateinit var rightCard: BatteryCardViews
    private lateinit var caseCard: BatteryCardViews
    private lateinit var debugText: TextView
    private lateinit var spatialBtn: Button

    private val mainHandler = Handler(Looper.getMainLooper())
    private var isScanning = false
    private var hitCount = 0
    private var spatialEnabled = false

    private data class BatteryCardViews(
        val percent: TextView,
        val bar: ProgressBar,
        val subStatus: TextView
    )

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handleResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            for (r in results) handleResult(r)
        }

        override fun onScanFailed(errorCode: Int) {
            runOnUiThread {
                statusBadge.text = "Scan error: $errorCode"
                statusBadge.setTextColor(Color.parseColor("#F87171"))
            }
        }
    }

    private val flushRunnable = object : Runnable {
        @SuppressLint("MissingPermission")
        override fun run() {
            if (!isScanning) return
            val bm = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
            try {
                bm.adapter?.bluetoothLeScanner?.flushPendingScanResults(scanCallback)
            } catch (_: Exception) {}
            mainHandler.postDelayed(this, 500L)
        }
    }

    private fun handleResult(result: ScanResult) {
        val appleData = result.scanRecord
            ?.getManufacturerSpecificData(AirPodsBleParser.APPLE_COMPANY_ID) ?: return
        val state = AirPodsBleParser.parse(appleData, result.rssi) ?: return
        hitCount++
        runOnUiThread { updateUi(state) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0D0D12"))
        }

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(48, bars.top + 40, 48, bars.bottom + 40)
            insets
        }

        modelTitle = TextView(this).apply {
            text = "AirPods 4 Companion"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }

        statusBadge = TextView(this).apply {
            text = "Scanning with CAPod 27-byte filter..."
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

        val toolsHeader = TextView(this).apply {
            text = "AUDIO & LOCATOR TOOLS"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#8E929B"))
            setPadding(0, 48, 0, 16)
        }

        val findRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 2f
        }

        val findLeftBtn = Button(this).apply {
            text = "Find Left Bud"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(0, 0, 12, 0)
            }
            setOnClickListener {
                Toast.makeText(this@MainActivity, "Chiming LEFT bud...", Toast.LENGTH_SHORT).show()
                AudioTools.playLocatorChime(1.0f, 0.0f)
            }
        }

        val findRightBtn = Button(this).apply {
            text = "Find Right Bud"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(12, 0, 0, 0)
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
            ).apply { setMargins(0, 20, 0, 0) }
            setOnClickListener {
                spatialEnabled = !spatialEnabled
                text = AudioTools.setSpatialAndBass(spatialEnabled)
            }
        }

        debugText = TextView(this).apply {
            text = "Waiting for AirPods 4 (0x1920)..."
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#8B949E"))
            setPadding(0, 36, 0, 0)
        }

        root.addView(modelTitle)
        root.addView(statusBadge)
        root.addView(cardsRow)
        root.addView(toolsHeader)
        root.addView(findRow)
        root.addView(spatialBtn)
        root.addView(debugText)
        setContentView(root)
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
                setMargins(10, 0, 10, 0)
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
        statusBadge.text = "Live • RSSI ${s.rssi} dBm • Hits: $hitCount"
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

        debugText.text = "Model: 0x${s.modelHex}\nRaw: ${s.rawHex}"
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
        startBleScan()
    }

    override fun onPause() {
        super.onPause()
        stopBleScan()
    }

    override fun onDestroy() {
        super.onDestroy()
        AudioTools.release()
    }

    override fun onRequestPermissionsResult(req: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(req, perms, res)
        if (req == 201 && res.all { it == PackageManager.PERMISSION_GRANTED }) {
            startBleScan()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startBleScan() {
        val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_SCAN)
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        val missing = perms.filter {
            ActivityCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 201)
            return
        }

        val bm = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = bm.adapter ?: return
        val scanner = adapter.bluetoothLeScanner ?: return

        if (!isScanning) {
            val mfgData = ByteArray(AirPodsBleParser.MESSAGE_LENGTH).apply {
                this[0] = 0x07.toByte()
                this[1] = 25.toByte()
            }
            val mfgMask = ByteArray(AirPodsBleParser.MESSAGE_LENGTH).apply {
                this[0] = 1
                this[1] = 1
            }
            val filter = ScanFilter.Builder()
                .setManufacturerData(AirPodsBleParser.APPLE_COMPANY_ID, mfgData, mfgMask)
                .build()

            val filterList = if (adapter.isOffloadedFilteringSupported) listOf(filter) else emptyList()
            val reportDelayMs = if (adapter.isOffloadedScanBatchingSupported) 500L else 0L

            val settings = ScanSettings.Builder()
                .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
                .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
                .setReportDelay(reportDelayMs)
                .build()

            scanner.startScan(filterList, settings, scanCallback)
            isScanning = true
            mainHandler.postDelayed(flushRunnable, 500L)
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopBleScan() {
        if (!isScanning) return
        isScanning = false
        mainHandler.removeCallbacks(flushRunnable)
        val bm = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        try {
            bm.adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {}
    }
}
