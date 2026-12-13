package com.vinay.airpods4

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import androidx.core.app.NotificationCompat

class AirPodsMonitorService : Service() {

    companion object {
        const val CHANNEL_ID = "airpods4_live_status"
        const val POPUP_CHANNEL_ID = "airpods4_lid_popup"
        const val NOTIF_ID = 1001
        const val POPUP_NOTIF_ID = 1002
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

    // In-ear detection state (debounced by 2 readings)
    private var lastConfirmedInEar: Boolean? = null
    private var pendingInEar: Boolean? = null
    private var pendingInEarCount = 0
    private var pausedByUs = false

    // Lid-open popup cooldown
    private var lastPopupTimeMs = 0L
    private var wasCaseVisible = false

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handleResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            for (r in results) handleResult(r)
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
            handler.postDelayed(this, 500L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isRunning = true
        val notif = buildStatusNotification(latestState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        startBleScan()
        return START_STICKY
    }

    override fun onDestroy() {
        stopBleScan()
        isRunning = false
        super.onDestroy()
    }

    private fun handleResult(result: ScanResult) {
        val appleData = result.scanRecord
            ?.getManufacturerSpecificData(AirPodsBleParser.APPLE_COMPANY_ID) ?: return
        val parsed = AirPodsBleParser.parse(appleData, result.rssi) ?: return

        if (parsed.caseBattery >= 0) {
            lastKnownCaseBattery = parsed.caseBattery
        }
        val state = if (parsed.caseBattery < 0 && lastKnownCaseBattery >= 0) {
            parsed.copy(caseBattery = lastKnownCaseBattery)
        } else {
            parsed
        }

        hitCount++
        latestState = state

        handleInEarAutoPause(state)
        handleLidOpenPopup(parsed)
        updateStatusNotification(state)
        handler.post { onStateUpdate?.invoke(state) }
    }

    private fun handleInEarAutoPause(state: AirPodsState) {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_AUTO_PAUSE, true)) return

        val anyInEar = state.leftInEar || state.rightInEar
        if (anyInEar == pendingInEar) {
            pendingInEarCount++
        } else {
            pendingInEar = anyInEar
            pendingInEarCount = 1
        }

        if (pendingInEarCount >= 2 && lastConfirmedInEar != anyInEar) {
            val prev = lastConfirmedInEar
            lastConfirmedInEar = anyInEar
            if (prev == null) return

            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (prev && !anyInEar) {
                if (am.isMusicActive) {
                    sendMediaKey(am, KeyEvent.KEYCODE_MEDIA_PAUSE)
                    pausedByUs = true
                }
            } else if (!prev && anyInEar) {
                if (pausedByUs && !am.isMusicActive) {
                    sendMediaKey(am, KeyEvent.KEYCODE_MEDIA_PLAY)
                    pausedByUs = false
                }
            }
        }
    }

    private fun sendMediaKey(am: AudioManager, keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    private fun handleLidOpenPopup(rawState: AirPodsState) {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_LID_POPUP, true)) return

        val caseVisibleNow = rawState.caseBattery >= 0 && rawState.rssi >= -68
        val now = System.currentTimeMillis()
        if (caseVisibleNow && !wasCaseVisible && (now - lastPopupTimeMs > 20_000L)) {
            lastPopupTimeMs = now
            showLidPopupNotification(rawState)
        }
        wasCaseVisible = caseVisibleNow
    }

    private fun createChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val statusChannel = NotificationChannel(
            CHANNEL_ID,
            "AirPods 4 Live Battery",
            NotificationManager.IMPORTANCE_LOW
        ).apply { setShowBadge(false) }

        val popupChannel = NotificationChannel(
            POPUP_CHANNEL_ID,
            "AirPods 4 Lid-Open Pop-Up",
            NotificationManager.IMPORTANCE_HIGH
        )
        nm.createNotificationChannel(statusChannel)
        nm.createNotificationChannel(popupChannel)
    }

    private fun buildStatusNotification(s: AirPodsState?): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val title = if (s == null) "AirPods 4 Companion" else "Vinay's ${s.modelName}"
        val text = if (s == null) {
            "Listening for AirPods 4..."
        } else {
            val l = if (s.leftBattery >= 0) "${if (s.leftCharging) "⚡" else ""}${s.leftBattery}%" else "--"
            val r = if (s.rightBattery >= 0) "${if (s.rightCharging) "⚡" else ""}${s.rightBattery}%" else "--"
            val c = if (s.caseBattery >= 0) "${if (s.caseCharging) "⚡" else ""}${s.caseBattery}%" else "--"
            "L: $l  •  R: $r  •  Case: $c"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_headset)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .build()
    }

    private fun updateStatusNotification(s: AirPodsState) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildStatusNotification(s))
    }

    private fun showLidPopupNotification(s: AirPodsState) {
        val openIntent = PendingIntent.getActivity(
            this, 1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val l = if (s.leftBattery >= 0) "${s.leftBattery}%" else "--"
        val r = if (s.rightBattery >= 0) "${s.rightBattery}%" else "--"
        val c = if (s.caseBattery >= 0) "${s.caseBattery}%" else "--"

        val popup = NotificationCompat.Builder(this, POPUP_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_headset)
            .setContentTitle("Vinay's ${s.modelName} Ready")
            .setContentText("Left $l  •  Right $r  •  Case $c")
            .setAutoCancel(true)
            .setTimeoutAfter(6000L)
            .setContentIntent(openIntent)
            .build()

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(POPUP_NOTIF_ID, popup)
    }

    @SuppressLint("MissingPermission")
    private fun startBleScan() {
        val bm = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = bm.adapter ?: return
        val scanner = adapter.bluetoothLeScanner ?: return
        if (isScanning) return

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
        handler.postDelayed(flushRunnable, 500L)
    }

    @SuppressLint("MissingPermission")
    private fun stopBleScan() {
        if (!isScanning) return
        isScanning = false
        handler.removeCallbacks(flushRunnable)
        val bm = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        try {
            bm.adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {}
    }
}
