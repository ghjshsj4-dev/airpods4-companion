package com.vinay.airpods4

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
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

    private var isScanning = false
    private var totalBleCount = 0
    private val nearbyDevices = LinkedHashMap<String, String>()

    private data class BatteryCardViews(
        val percent: TextView,
        val bar: ProgressBar,
        val subStatus: TextView
    )

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            totalBleCount++
            val record = result.scanRecord
            val appleData = record?.getManufacturerSpecificData(AirPodsBleParser.APPLE_COMPANY_ID)
            if (appleData != null) {
                val state = AirPodsBleParser.parse(appleData, result.rssi)
                if (state != null) {
                    runOnUiThread { updateUi(state) }
                }
            }

            if (result.rssi >= -72) {
                val mfg = record?.manufacturerSpecificData
                val mfgStr = if (mfg != null && mfg.size() > 0) {
                    val id = mfg.keyAt(0)
                    val bytes = mfg.valueAt(0)
                    "ID=0x%04X len=%d [%s]".format(
                        id, bytes.size, bytes.take(12).joinToString(" ") { "%02X".format(it) }
                    )
                } else {
                    "NoMfgData"
                }
                val name = result.device?.name ?: record?.deviceName ?: "Unnamed"
                val addr = result.device?.address ?: "?"
                nearbyDevices[addr] = "${result.rssi}dBm | $name | $mfgStr"
                runOnUiThread { updateDebug() }
            } else if (totalBleCount % 10 == 0) {
                runOnUiThread { updateDebug() }
            }
        }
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
            text = "Hold open AirPods 4 case right next to phone..."
            textSize = 14f
            setTextColor(Color.parseColor("#9BA1A6"))
            setPadding(0, 8, 0, 36)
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

        debugText = TextView(this).apply {
            text = "Scanning (Legacy + BLE 5 Extended)..."
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#8B949E"))
            setPadding(0, 40, 0, 0)
        }

        root.addView(modelTitle)
        root.addView(statusBadge)
        root.addView(cardsRow)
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
            textSize = 12f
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
        statusBadge.text = "Live Signal • RSSI ${s.rssi} dBm"
        statusBadge.setTextColor(Color.parseColor("#4ADE80"))

        bindCard(leftCard, s.leftBattery, s.leftCharging, if (s.leftInEar) "In Ear" else "Out")
        bindCard(rightCard, s.rightBattery, s.rightCharging, if (s.rightInEar) "In Ear" else "Out")
        bindCard(caseCard, s.caseBattery, s.caseCharging, if (s.caseCharging) "Charging" else "Standby")
    }

    private fun updateDebug() {
        val lines = StringBuilder()
        lines.append("Total BLE: $totalBleCount | Close devices (>=-72dBm): ${nearbyDevices.size}\n\n")
        for ((_, v) in nearbyDevices.entries.take(8)) {
            lines.append("$v\n\n")
        }
        debugText.text = lines.toString()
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

    @SuppressLint("MissingPermission")
    private fun startBleScan() {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val missing = perms.filter {
            ActivityCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 201)
            return
        }

        val bm = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val scanner = bm.adapter?.bluetoothLeScanner ?: return
        if (!isScanning) {
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setLegacy(false)
                .setPhy(ScanSettings.PHY_LE_ALL_SUPPORTED)
                .build()
            scanner.startScan(null, settings, scanCallback)
            isScanning = true
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopBleScan() {
        if (!isScanning) return
        val bm = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        try {
            bm.adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {}
        isScanning = false
    }
}
