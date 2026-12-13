package com.vinay.airpods4

import android.annotation.SuppressLint
import android.app.*
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.content.*
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.*
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.app.NotificationCompat

class AirPodsMonitorService : Service() {
    companion object {
        const val CHANNEL_ID = "airpods4_live_status"
        const val NOTIF_ID = 1001
        const val PREFS_NAME = "airpods4_prefs"
        const val KEY_AUTO_PAUSE = "auto_pause_enabled"
        const val KEY_LID_POPUP = "lid_popup_enabled"
        @Volatile var isRunning = false
        @Volatile var latestState: AirPodsState? = null
        @Volatile var hitCount = 0
        @Volatile var lastKnownCaseBattery = -1
        var onStateUpdate: ((AirPodsState) -> Unit)? = null
    }

    private val handler = Handler(Looper.getMainLooper())
    private var isScanning = false
    private var lastInEarCount: Int? = null
    private var pendingCount: Int? = null
    private var pendingTicks = 0
    private var pausedByUs = false
    private var lastPopupMs = 0L
    private var wasCaseVisible = false

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(t: Int, r: ScanResult) = handleResult(r)
        override fun onBatchScanResults(rs: MutableList<ScanResult>) { rs.forEach { handleResult(it) } }
    }

    private val flushRunnable = object : Runnable {
        @SuppressLint("MissingPermission")
        override fun run() {
            if (!isScanning) return
            val bm = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
            try { bm.adapter?.bluetoothLeScanner?.flushPendingScanResults(scanCallback) } catch (_: Exception) {}
            handler.postDelayed(this, 500L)
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "AirPods 4 Live Battery", NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) }
        )
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        isRunning = true
        val n = buildNotif(latestState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else startForeground(NOTIF_ID, n)
        startBleScan()
        return START_STICKY
    }

    override fun onDestroy() { stopBleScan(); isRunning = false; super.onDestroy() }

    private fun handleResult(r: ScanResult) {
        val data = r.scanRecord?.getManufacturerSpecificData(AirPodsBleParser.APPLE_COMPANY_ID) ?: return
        val parsed = AirPodsBleParser.parse(data, r.rssi) ?: return
        if (parsed.caseBattery >= 0) lastKnownCaseBattery = parsed.caseBattery
        val state = if (parsed.caseBattery < 0 && lastKnownCaseBattery >= 0) parsed.copy(caseBattery = lastKnownCaseBattery) else parsed
        hitCount++; latestState = state
        handleInEar(state)
        handleLidPopup(parsed)
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_ID, buildNotif(state))
        handler.post { onStateUpdate?.invoke(state) }
    }

    private fun handleInEar(s: AirPodsState) {
        if (!getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getBoolean(KEY_AUTO_PAUSE, true)) return
        val count = (if (s.leftInEar) 1 else 0) + (if (s.rightInEar) 1 else 0)
        if (count == pendingCount) pendingTicks++ else { pendingCount = count; pendingTicks = 1 }
        if (pendingTicks >= 2 && lastInEarCount != count) {
            val prev = lastInEarCount
            lastInEarCount = count
            if (prev == null) return
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (count < prev && am.isMusicActive) {
                sendKey(am, KeyEvent.KEYCODE_MEDIA_PAUSE); pausedByUs = true
            } else if (count > prev && pausedByUs && !am.isMusicActive) {
                sendKey(am, KeyEvent.KEYCODE_MEDIA_PLAY); pausedByUs = false
            }
        }
    }

    private fun sendKey(am: AudioManager, code: Int) {
        val t = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
    }

    private fun handleLidPopup(raw: AirPodsState) {
        if (!getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getBoolean(KEY_LID_POPUP, true)) return
        val visible = raw.caseBattery >= 0 && raw.rssi >= -68
        val now = System.currentTimeMillis()
        if (visible && !wasCaseVisible && (now - lastPopupMs > 15_000L)) {
            lastPopupMs = now
            if (Settings.canDrawOverlays(this)) LidPopupOverlay.show(this, raw)
        }
        wasCaseVisible = visible
    }

    private fun buildNotif(s: AirPodsState?): Notification {
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val txt = if (s == null) "Listening for AirPods 4..." else {
            val f = { p: Int, c: Boolean -> if (p < 0) "--" else "${if (c) "⚡" else ""}$p%" }
            "L: ${f(s.leftBattery, s.leftCharging)}  •  R: ${f(s.rightBattery, s.rightCharging)}  •  Case: ${f(s.caseBattery, s.caseCharging)}"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_headset)
            .setContentTitle(if (s == null) "AirPods 4 Companion" else "Vinay's ${s.modelName}")
            .setContentText(txt).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(pi).build()
    }

    @SuppressLint("MissingPermission")
    private fun startBleScan() {
        val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter ?: return
        val scanner = adapter.bluetoothLeScanner ?: return
        if (isScanning) return
        val mfg = ByteArray(AirPodsBleParser.MESSAGE_LENGTH).apply { this[0] = 0x07; this[1] = 25 }
        val mask = ByteArray(AirPodsBleParser.MESSAGE_LENGTH).apply { this[0] = 1; this[1] = 1 }
        val filter = ScanFilter.Builder().setManufacturerData(AirPodsBleParser.APPLE_COMPANY_ID, mfg, mask).build()
        val filters = if (adapter.isOffloadedFilteringSupported) listOf(filter) else emptyList()
        val delayMs = if (adapter.isOffloadedScanBatchingSupported) 500L else 0L
        val settings = ScanSettings.Builder()
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
            .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
            .setReportDelay(delayMs).build()
        scanner.startScan(filters, settings, scanCallback)
        isScanning = true
        handler.postDelayed(flushRunnable, 500L)
    }

    @SuppressLint("MissingPermission")
    private fun stopBleScan() {
        if (!isScanning) return; isScanning = false; handler.removeCallbacks(flushRunnable)
        try { (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.bluetoothLeScanner?.stopScan(scanCallback) } catch (_: Exception) {}
    }
}
