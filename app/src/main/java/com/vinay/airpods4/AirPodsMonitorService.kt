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
import java.text.SimpleDateFormat
import java.util.*

class AirPodsMonitorService : Service() {
    companion object {
        const val CHANNEL_ID = "airpods4_live_status"
        const val ALERT_CHANNEL_ID = "airpods4_battery_alerts"
        const val NOTIF_ID = 1001
        const val FULL_ALERT_ID = 1003
        const val LOW_CASE_ALERT_ID = 1004
        const val PREFS_NAME = "airpods4_prefs"
        const val KEY_AUTO_PAUSE = "auto_pause_enabled"
        const val KEY_LID_POPUP = "lid_popup_enabled"
        const val KEY_CHARGE_ALERTS = "charge_alerts_enabled"
        @Volatile var isRunning = false
        @Volatile var latestState: AirPodsState? = null
        @Volatile var hitCount = 0
        @Volatile var lastKnownCaseBattery = -1
        val debugLog = ArrayDeque<String>()
        var onStateUpdate: ((AirPodsState?) -> Unit)? = null
    }

    private val handler = Handler(Looper.getMainLooper())
    private val playPauseEngine = PlayPauseEngine()
    private var isScanning = false
    private var lastPacketMs = 0L
    private var scanStartedMs = 0L
    private var lastPopupMs = 0L
    private var wasLidOpen = false
    private var notifiedFull = false
    private var notifiedLowCase = false
    private var lastUiSignature = ""
    private var lastUiUpdateMs = 0L
    private var lastLoggedStatus = ""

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
            handler.postDelayed(this, 250L)
        }
    }

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            val now = System.currentTimeMillis()
            if (latestState != null && now - lastPacketMs > 15_000L) {
                latestState = null; lastUiSignature = ""; lastLoggedStatus = ""
                (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_ID, buildNotif(null))
                AirPodsWidgetProvider.updateAll(this@AirPodsMonitorService, AirPodsState("AirPods 4", "1920", -1, -1, -1, false, false, false, false, false, false, 0, ""))
                handler.post { onStateUpdate?.invoke(null) }
            }
            val stale = isScanning && (now - lastPacketMs > 15_000L) && (now - scanStartedMs > 15_000L)
            val aged = isScanning && (now - scanStartedMs > 12 * 60_000L)
            if (stale || aged) {
                stopBleScan()
                handler.postDelayed({ if (isRunning) startBleScan() }, 300L)
            }
            handler.postDelayed(this, 5_000L)
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "ViPods Live Battery", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        nm.createNotificationChannel(NotificationChannel(ALERT_CHANNEL_ID, "ViPods Charge Alerts", NotificationManager.IMPORTANCE_DEFAULT))
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        isRunning = true
        val n = buildNotif(latestState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        else startForeground(NOTIF_ID, n)
        startBleScan()
        handler.removeCallbacks(watchdogRunnable)
        handler.postDelayed(watchdogRunnable, 5_000L)
        return START_STICKY
    }

    override fun onDestroy() { handler.removeCallbacks(watchdogRunnable); stopBleScan(); isRunning = false; super.onDestroy() }

    private fun handleResult(r: ScanResult) {
        if (r.rssi < -85) return
        val data = r.scanRecord?.getManufacturerSpecificData(AirPodsBleParser.APPLE_COMPANY_ID) ?: return
        val parsed = AirPodsBleParser.parse(data, r.rssi) ?: return
        if (parsed.modelHex != "1920") return

        if (parsed.caseBattery >= 0) lastKnownCaseBattery = parsed.caseBattery
        val state = if (parsed.caseBattery < 0 && lastKnownCaseBattery >= 0) parsed.copy(caseBattery = lastKnownCaseBattery) else parsed
        lastPacketMs = System.currentTimeMillis(); hitCount++; latestState = state

        handleInEar(state, r.timestampNanos)
        handleLidPopup(parsed)
        handleBatteryAlerts(state)

        val sig = "${state.leftBattery}:${state.rightBattery}:${state.caseBattery}:${state.leftCharging}:${state.rightCharging}:${state.caseCharging}"
        if (sig != lastUiSignature || lastPacketMs - lastUiUpdateMs >= 5000L) {
            lastUiSignature = sig; lastUiUpdateMs = lastPacketMs
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_ID, buildNotif(state))
            AirPodsWidgetProvider.updateAll(this, state)
        }
        handler.post { onStateUpdate?.invoke(state) }
    }

    private fun handleInEar(s: AirPodsState, timestampNanos: Long) {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val autoOn = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getBoolean(KEY_AUTO_PAUSE, true)
        val act = if (autoOn) playPauseEngine.evaluate(s.inEarCount, timestampNanos, am.isMusicActive) else MediaAction.NONE
        val b5 = s.rawHex.split(" ").getOrNull(5) ?: "??"
        val key = "$b5:${s.leftInEar}:${s.rightInEar}:$act"
        if (key != lastLoggedStatus) {
            lastLoggedStatus = key
            val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            val line = "$ts B5=$b5 L:${if (s.leftInEar) "IN" else "OUT"} R:${if (s.rightInEar) "IN" else "OUT"} [${if (act == MediaAction.NONE) (if (am.isMusicActive) "PLAYING" else "IDLE") else act.name}]"
            synchronized(debugLog) { debugLog.addFirst(line); while (debugLog.size > 6) debugLog.removeLast() }
        }
        when (act) {
            MediaAction.PAUSE -> sendKey(am, KeyEvent.KEYCODE_MEDIA_PAUSE)
            MediaAction.PLAY -> {
                sendKey(am, KeyEvent.KEYCODE_MEDIA_PLAY)
                handler.postDelayed({ if (!am.isMusicActive) sendKey(am, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }, 500L)
            }
            MediaAction.NONE -> {}
        }
    }

    private fun sendKey(am: AudioManager, code: Int) {
        val t = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        handler.postDelayed({
            am.dispatchMediaKeyEvent(KeyEvent(t + 200L, t + 200L, KeyEvent.ACTION_UP, code, 0))
        }, 100L)
    }

    private fun handleLidPopup(raw: AirPodsState) {
        if (!getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getBoolean(KEY_LID_POPUP, true)) return
        val lidOpenNow = raw.caseLidOpen && raw.rssi >= -70
        val now = System.currentTimeMillis()
        if (lidOpenNow && !wasLidOpen && (now - lastPopupMs > 12_000L)) {
            lastPopupMs = now
            if (Settings.canDrawOverlays(this)) LidPopupOverlay.show(this, raw)
        }
        wasLidOpen = lidOpenNow
    }

    private fun handleBatteryAlerts(s: AirPodsState) {
        if (!getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getBoolean(KEY_CHARGE_ALERTS, true)) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val bothFull = s.leftBattery == 100 && s.rightBattery == 100 && (s.leftCharging || s.rightCharging)
        if (bothFull && !notifiedFull) {
            notifiedFull = true
            nm.notify(FULL_ALERT_ID, NotificationCompat.Builder(this, ALERT_CHANNEL_ID).setSmallIcon(android.R.drawable.stat_sys_headset).setContentTitle("ViPods • Fully Charged").setContentText("Both earbuds are at 100%.").setAutoCancel(true).build())
        } else if (s.leftBattery in 0..90 || s.rightBattery in 0..90) { notifiedFull = false }
        val lowCase = s.caseBattery in 1..20 && !s.caseCharging && (s.leftCharging || s.rightCharging)
        if (lowCase && !notifiedLowCase) {
            notifiedLowCase = true
            nm.notify(LOW_CASE_ALERT_ID, NotificationCompat.Builder(this, ALERT_CHANNEL_ID).setSmallIcon(android.R.drawable.stat_sys_headset).setContentTitle("ViPods • Low Case Battery").setContentText("Case is down to ${s.caseBattery}%.").setAutoCancel(true).build())
        } else if (s.caseBattery > 25 || s.caseCharging) { notifiedLowCase = false }
    }

    private fun buildNotif(s: AirPodsState?): Notification {
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val txt = if (s == null) "OFFLINE // Disconnected" else {
            val f = { p: Int, c: Boolean -> if (p < 0) "--" else "${if (c) "⚡" else ""}$p%" }
            "L: ${f(s.leftBattery, s.leftCharging)}  •  R: ${f(s.rightBattery, s.rightCharging)}  •  Case: ${f(s.caseBattery, s.caseCharging)}"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID).setSmallIcon(android.R.drawable.stat_sys_headset).setContentTitle(if (s == null) "ViPods" else "ViPods • ${s.modelName}").setContentText(txt).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(pi).build()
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
        val settings = ScanSettings.Builder().setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES).setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE).setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT).setReportDelay(if (adapter.isOffloadedScanBatchingSupported) 250L else 0L).build()
        scanner.startScan(filters, settings, scanCallback)
        isScanning = true; scanStartedMs = System.currentTimeMillis()
        handler.postDelayed(flushRunnable, 250L)
    }

    @SuppressLint("MissingPermission")
    private fun stopBleScan() {
        if (!isScanning) return; isScanning = false; handler.removeCallbacks(flushRunnable)
        try { (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.bluetoothLeScanner?.stopScan(scanCallback) } catch (_: Exception) {}
    }
}
