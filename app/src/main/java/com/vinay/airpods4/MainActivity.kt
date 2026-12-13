package com.vinay.airpods4

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var logView: TextView
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val logBuilder = StringBuilder()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            HiddenApiBypass.addHiddenApiExemptions("L")
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#121212"))
        }

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(40, bars.top + 32, 40, bars.bottom + 32)
            insets
        }

        val title = TextView(this).apply {
            text = "AirPods 4 Hardware Probe"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, 24)
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 24)
        }

        val runBtn = Button(this).apply {
            text = "Run Full Probe"
            setOnClickListener { startProbe() }
        }

        val copyBtn = Button(this).apply {
            text = "Copy Log"
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("ProbeLog", logBuilder.toString()))
                Toast.makeText(this@MainActivity, "Log copied!", Toast.LENGTH_SHORT).show()
            }
        }

        btnRow.addView(runBtn)
        btnRow.addView(copyBtn)

        logView = TextView(this).apply {
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#E0E0E0"))
            text = "1. Connect your AirPods 4\n2. Open the case lid nearby\n3. Tap 'Run Full Probe'"
        }

        val scroll = ScrollView(this).apply {
            addView(logView)
        }

        root.addView(title)
        root.addView(btnRow)
        root.addView(scroll)
        setContentView(root)
    }

    private fun log(msg: String) {
        mainHandler.post {
            logBuilder.append(msg).append("\n")
            logView.text = logBuilder.toString()
        }
    }

    private fun hasPermissions(): Boolean {
        val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_SCAN)
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        val missing = perms.filter {
            ActivityCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 101)
            return false
        }
        return true
    }

    override fun onRequestPermissionsResult(req: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(req, perms, res)
        if (req == 101 && res.all { it == PackageManager.PERMISSION_GRANTED }) {
            startProbe()
        } else {
            log("ERROR: Bluetooth & Location permissions are required.")
        }
    }

    private fun startProbe() {
        if (!hasPermissions()) return
        logBuilder.clear()
        log("=== AirPods 4 Hardware Probe ===")
        log("Device: ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")

        probeSpatializer()
        probeBle()
        probeL2cap()
    }

    private fun probeSpatializer() {
        log("\n--- [3] Spatial Audio / Dolby ---")
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2) {
            val sp = am.spatializer
            log("Spatializer Available: ${sp.isAvailable}")
            log("Spatializer Enabled: ${sp.isEnabled}")
            log("Immersive Level: ${sp.immersiveAudioLevel}")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                log("OS HeadTracker Available: ${sp.isHeadTrackerAvailable}")
            }
        }
        val dolbyPkgs = listOf("com.dolby.daxappui", "com.motorola.dolby.dolbyui")
        val found = dolbyPkgs.filter {
            try { packageManager.getPackageInfo(it, 0); true } catch (_: Exception) { false }
        }
        log("Dolby Packages: ${if (found.isEmpty()) "None detected" else found.joinToString()}")
    }

    @SuppressLint("MissingPermission")
    private fun probeBle() {
        log("\n--- [1] Tier 1: BLE Broadcast (5s scan) ---")
        val bm = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val scanner = bm.adapter?.bluetoothLeScanner
        if (scanner == null) {
            log("BLE FAIL: Bluetooth is OFF or scanner unavailable.")
            return
        }

        var foundApple = false
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val data = result.scanRecord?.getManufacturerSpecificData(0x004C) ?: return
                if (data.size >= 27 && data[0] == 0x07.toByte() && data[1] == 0x19.toByte()) {
                    if (!foundApple) {
                        foundApple = true
                        val hex = data.joinToString(" ") { "%02X".format(it) }
                        val modelId = "%02X%02X".format(data[3], data[4])
                        val flip = (data[5].toInt() and 0x20) != 0
                        val b6 = data[6].toInt() and 0xFF
                        val b7 = data[7].toInt() and 0xFF
                        val leftRaw = if (flip) (b6 and 0x0F) else ((b6 shr 4) and 0x0F)
                        val rightRaw = if (flip) ((b6 shr 4) and 0x0F) else (b6 and 0x0F)
                        val caseRaw = b7 and 0x0F
                        val fmt = { v: Int -> when { v == 15 -> "N/A"; v >= 10 -> "100%"; else -> "${v * 10 + 5}%" } }
                        log("BLE PASS! RSSI=${result.rssi} Model=0x$modelId")
                        log("Decoded -> L:${fmt(leftRaw)} R:${fmt(rightRaw)} Case:${fmt(caseRaw)}")
                        log("Raw Hex: $hex")
                    }
                }
            }
        }

        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, callback)
        mainHandler.postDelayed({
            try { scanner.stopScan(callback) } catch (_: Exception) {}
            if (!foundApple) log("BLE: No AirPods packet seen in 5s (open lid or move closer).")
        }, 5000)
    }

    @SuppressLint("MissingPermission")
    private fun probeL2cap() {
        executor.execute {
            log("\n--- [2] Tier 2: Rootless L2CAP (PSM 0x1001) ---")
            val bm = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
            val bonded = bm.adapter?.bondedDevices ?: emptySet()
            log("Paired devices: ${bonded.joinToString { it.name ?: it.address }}")

            val airpods = bonded.firstOrNull {
                val n = it.name ?: ""
                n.contains("AirPods", ignoreCase = true) || n.contains("Pod", ignoreCase = true)
            }
            if (airpods == null) {
                log("L2CAP SKIP: No paired device with 'AirPods' in its name found.")
                return@execute
            }

            log("Target: ${airpods.name} (${airpods.address})")
            val methods = listOf("createL2capSocket", "createInsecureL2capSocket")
            for (methodName in methods) {
                var socket: BluetoothSocket? = null
                try {
                    log("Trying $methodName(0x1001)...")
                    val m = BluetoothDevice::class.java.getMethod(methodName, Int::class.javaPrimitiveType)
                    socket = m.invoke(airpods, 0x1001) as BluetoothSocket
                    socket.connect()
                    log("SOCKET CONNECTED via $methodName!")

                    val handshake = byteArrayOf(
                        0x00, 0x00, 0x04, 0x00, 0x01, 0x00, 0x02, 0x00,
                        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
                    )
                    socket.outputStream.write(handshake)
                    socket.outputStream.flush()
                    log("Sent AAP handshake, waiting 2s for reply...")

                    val sRef = socket
                    mainHandler.postDelayed({ try { sRef.close() } catch (_: Exception) {} }, 2500)

                    val buf = ByteArray(512)
                    val n = socket.inputStream.read(buf)
                    if (n > 0) {
                        val resp = buf.copyOf(n).joinToString(" ") { "%02X".format(it) }
                        log("L2CAP PASS! Received $n bytes:")
                        log(resp)
                        return@execute
                    } else {
                        log("Connected, but 0 bytes received.")
                    }
                } catch (e: Exception) {
                    val cause = e.cause ?: e
                    log("$methodName failed: ${cause.javaClass.simpleName}: ${cause.message}")
                } finally {
                    try { socket?.close() } catch (_: Exception) {}
                }
            }
            log("L2CAP RESULT: Blocked on this OS build (Tier 1 BLE mode will be used).")
        }
    }
}
