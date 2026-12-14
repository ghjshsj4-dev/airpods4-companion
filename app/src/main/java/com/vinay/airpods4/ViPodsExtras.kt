package com.vinay.airpods4

import android.annotation.SuppressLint
import android.content.*
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.media.*
import android.net.Uri
import android.os.Build
import android.speech.tts.TextToSpeech
import java.util.*

object ViPodsExtras {
    private var tts: TextToSpeech? = null
    private var savedVolume = -1
    private var torchOn = false

    fun speakBattery(context: Context, s: AirPodsState?) {
        val msg = if (s == null) "ViPods are currently offline."
        else {
            val f = { p: Int -> if (p < 0) "unknown" else "$p percent" }
            "Left bud ${f(s.leftBattery)}, right bud ${f(s.rightBattery)}, case ${f(s.caseBattery)}."
        }
        tts?.shutdown()
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
                tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "vipods_bat")
            }
        }
    }

    fun shutdownTts() { tts?.shutdown(); tts = null }

    fun toggleWhisperMode(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return if (savedVolume >= 0) {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, savedVolume, 0)
            savedVolume = -1
            false
        } else {
            savedVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val low = (am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 0.15).toInt().coerceAtLeast(1)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, low, 0)
            true
        }
    }

    fun toggleFlashlight(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull() ?: return false
            torchOn = !torchOn
            cm.setTorchMode(id, torchOn)
            torchOn
        } catch (_: Exception) { false }
    }

    @SuppressLint("MissingPermission")
    fun saveLastGps(context: Context) {
        try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) ?: return
            context.getSharedPreferences(AirPodsMonitorService.PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString("last_gps", "${loc.latitude},${loc.longitude}")
                .putLong("last_gps_ms", System.currentTimeMillis()).apply()
        } catch (_: Exception) {}
    }

    fun getLastGps(context: Context): String? =
        context.getSharedPreferences(AirPodsMonitorService.PREFS_NAME, Context.MODE_PRIVATE).getString("last_gps", null)

    fun openMapsPin(context: Context): Boolean {
        val gps = getLastGps(context) ?: return false
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$gps?q=$gps(ViPods+Last+Seen)")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    fun getAudioRouteInfo(context: Context): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val bt = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }
        val mode = when (am.mode) { AudioManager.MODE_IN_COMMUNICATION -> "Call / Mic"; else -> "Media" }
        val active = if (am.isMusicActive) "Playing" else "Idle"
        val dev = bt?.productName?.toString() ?: "Phone Speaker"
        return "$dev  •  $mode  •  $active"
    }

    fun decode27Bytes(rawHex: String): String {
        val b = rawHex.split(" ").filter { it.isNotBlank() }
        if (b.size < 9) return "Waiting for 27-byte Apple Continuity frame..."
        return "Header: ${b[0]} ${b[1]} ${b[2]}  |  Model: ${b[3]}${b[4]}\n" +
               "Status(B5): ${b[5]}  |  Batt(B6): ${b[6]}  |  Case/Flags(B7): ${b[7]}  |  Lid(B8): ${b[8]}\n" +
               "Payload: ${b.drop(9).joinToString(" ")}"
    }

    fun shareSummary(context: Context, s: AirPodsState?) {
        val txt = if (s == null) "ViPods • Offline" else
            "ViPods (${s.modelName})\nLeft: ${s.leftBattery}% | Right: ${s.rightBattery}% | Case: ${s.caseBattery}%\nSignal: ${s.rssi} dBm\nRaw: ${s.rawHex}"
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, txt)
        context.startActivity(Intent.createChooser(i, "Share ViPods Telemetry"))
    }
}
