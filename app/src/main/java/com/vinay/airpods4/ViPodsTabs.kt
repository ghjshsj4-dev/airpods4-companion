package com.vinay.airpods4

import android.app.Activity
import android.content.*
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import androidx.core.content.ContextCompat

object ViPodsTabs {
    private val bgCard = Color.parseColor("#0E1015")
    private val stroke = Color.parseColor("#262933")
    private val white = Color.parseColor("#F8FAFC")
    private val muted = Color.parseColor("#7A8091")

    fun sec(ctx: Context, h: String) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; setPadding(28, 22, 28, 22)
        background = GradientDrawable().apply { setColor(bgCard); cornerRadius = 26f; setStroke(2, stroke) }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 16 }
        addView(TextView(ctx).apply { text = h; textSize = 11f; letterSpacing = 0.08f; setTypeface(Typeface.SANS_SERIF, Typeface.BOLD); setTextColor(muted); setPadding(0, 0, 0, 12) })
    }

    fun btn(ctx: Context, label: String, onClick: () -> Unit) = TextView(ctx).apply {
        text = label; textSize = 12f; gravity = Gravity.CENTER; setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
        setTextColor(white); setPadding(14, 22, 14, 22)
        background = GradientDrawable().apply { setColor(Color.parseColor("#181A22")); cornerRadius = 18f; setStroke(2, stroke) }
        setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            animate().scaleX(0.96f).scaleY(0.96f).setDuration(65L).withEndAction { animate().scaleX(1f).scaleY(1f).setDuration(100L).start() }.start()
            onClick()
        }
    }

    fun sw(ctx: Context, label: String, init: Boolean, cb: (Boolean) -> Unit) = Switch(ctx).apply {
        text = label; isChecked = init; textSize = 14f; setTextColor(white); setPadding(0, 8, 0, 8)
        thumbTintList = ColorStateList.valueOf(white); trackTintList = ColorStateList.valueOf(stroke)
        setOnCheckedChangeListener { v, c -> v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); cb(c) }
    }

    fun buildLabTab(act: Activity, onPomodoro: (Int, TextView) -> Unit): ScrollView {
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(34, 8, 34, 34) }

        // 1. Offline Focus Soundscapes
        val amb = sec(act, "FOCUS SOUNDSCAPES (OFFLINE)")
        val ambStatus = TextView(act).apply { text = "Idle • Tap to start"; textSize = 12f; typeface = Typeface.MONOSPACE; setTextColor(muted); setPadding(0, 0, 0, 10) }
        amb.addView(ambStatus)
        val r1 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("BROWN" to "Brown", "WHITE" to "White", "PINK" to "Pink", "FOCUS40" to "40Hz").forEachIndexed { idx, (k, l) ->
            r1.addView(btn(act, l) {
                val on = SoundLab.toggleAmbient(k)
                ambStatus.text = if (on) "Playing: $l Noise (tap again to stop)" else "Idle • Stopped"
                ambStatus.setTextColor(if (on) white else muted)
            }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { if (idx < 3) marginEnd = 8 } })
        }
        amb.addView(r1)

        // 2. Hearing Frequency & Sub-Bass Lab
        val freq = sec(act, "HEARING & SUB-BASS LAB")
        val fLbl = TextView(act).apply { text = "Frequency: 440 Hz"; textSize = 12f; typeface = Typeface.MONOSPACE; setTextColor(white); setPadding(0, 0, 0, 8) }
        val fBar = SeekBar(act).apply {
            max = 16000; progress = 440; progressTintList = ColorStateList.valueOf(white); thumbTintList = ColorStateList.valueOf(white)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { fLbl.text = "Frequency: ${p.coerceAtLeast(20)} Hz" }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        freq.addView(fLbl); freq.addView(fBar)
        freq.addView(btn(act, "Play Frequency Burst") { SoundLab.playFreqBurst(fBar.progress.coerceAtLeast(20).toDouble()) }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 } })
        val subRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 } }
        listOf(40, 60, 80, 100).forEachIndexed { i, hz ->
            subRow.addView(btn(act, "${hz}Hz") { SoundLab.playFreqBurst(hz.toDouble(), 700) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { if (i < 3) marginEnd = 8 } })
        }
        freq.addView(subRow)

        // 3. Acoustic Care & Quick Utilities
        val care = sec(act, "ACOUSTIC CARE & VOICE")
        val cRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        cRow.addView(btn(act, "Water Eject 165Hz") { AudioTools.playWaterEject(); Toast.makeText(act, "165 Hz pulse (6s)", Toast.LENGTH_SHORT).show() }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = 8 } })
        cRow.addView(btn(act, "Stereo L/R Check") { AudioTools.playStereoCheck(); Toast.makeText(act, "Left → Right → Both", Toast.LENGTH_SHORT).show() }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        care.addView(cRow)
        val uRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 } }
        uRow.addView(btn(act, "Speak Battery") { ViPodsExtras.speakBattery(act, AirPodsMonitorService.latestState) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = 8 } })
        uRow.addView(btn(act, "Whisper 15%") {
            val w = ViPodsExtras.toggleWhisperMode(act)
            Toast.makeText(act, if (w) "Whisper Mode ON (15%)" else "Volume Restored", Toast.LENGTH_SHORT).show()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        care.addView(uRow)

        // 4. Pomodoro Focus Timer
        val pomo = sec(act, "POMODORO FOCUS TIMER")
        val pStatus = TextView(act).apply { text = "Ready (25m Focus / 5m Break)"; textSize = 12f; gravity = Gravity.CENTER; typeface = Typeface.MONOSPACE; setTextColor(white); setPadding(0, 0, 0, 10) }
        val pRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        pRow.addView(btn(act, "25m Focus") { onPomodoro(25, pStatus) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = 8 } })
        pRow.addView(btn(act, "5m Break") { onPomodoro(5, pStatus) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = 8 } })
        pRow.addView(btn(act, "Stop") { onPomodoro(0, pStatus) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 0.8f) })
        pomo.addView(pStatus); pomo.addView(pRow)

        col.addView(amb); col.addView(freq); col.addView(care); col.addView(pomo)
        return ScrollView(act).apply { addView(col) }
    }

    fun buildControlsTab(act: Activity, onRecreate: () -> Unit): Triple<ScrollView, TextView, TextView> {
        val prefs = act.getSharedPreferences(AirPodsMonitorService.PREFS_NAME, Context.MODE_PRIVATE)
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(34, 8, 34, 34) }

        val smart = sec(act, "SMART FEATURES")
        smart.addView(sw(act, "Background Monitor & Widget", true) { on ->
            val i = Intent(act, AirPodsMonitorService::class.java)
            if (on) ContextCompat.startForegroundService(act, i) else act.stopService(i)
        })
        smart.addView(sw(act, "In-Ear Auto-Pause & Resume", prefs.getBoolean(AirPodsMonitorService.KEY_AUTO_PAUSE, true)) { prefs.edit().putBoolean(AirPodsMonitorService.KEY_AUTO_PAUSE, it).apply() })
        smart.addView(sw(act, "Animated Lid-Open Pop-Up", prefs.getBoolean(AirPodsMonitorService.KEY_LID_POPUP, true)) { on ->
            prefs.edit().putBoolean(AirPodsMonitorService.KEY_LID_POPUP, on).apply()
            if (on && !Settings.canDrawOverlays(act)) act.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${act.packageName}")))
        })
        smart.addView(sw(act, "Charge & Low-Case Alerts", prefs.getBoolean(AirPodsMonitorService.KEY_CHARGE_ALERTS, true)) { prefs.edit().putBoolean(AirPodsMonitorService.KEY_CHARGE_ALERTS, it).apply() })
        smart.addView(sw(act, "True #000000 AMOLED Black", prefs.getBoolean("amoled_black", false)) { prefs.edit().putBoolean("amoled_black", it).apply(); onRecreate() })

        // Pop-up Style & Nickname
        val pop = sec(act, "POP-UP STYLE & IDENTITY")
        val pRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("3D_CARD" to "3D Case", "DYNAMIC_ISLAND" to "Top Pill", "MINIMAL" to "Minimal").forEachIndexed { idx, (k, l) ->
            pRow.addView(btn(act, l) {
                prefs.edit().putString("popup_style", k).apply()
                if (!Settings.canDrawOverlays(act)) act.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${act.packageName}")))
                else LidPopupOverlay.show(act, AirPodsMonitorService.latestState ?: AirPodsState("AirPods 4", "1920", 90, 90, 60, false, false, false, true, true, true, -48, ""))
            }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { if (idx < 2) marginEnd = 8 } })
        }
        pop.addView(pRow)
        pop.addView(btn(act, "Rename Device (${prefs.getString("device_nickname", "ViPods")})") {
            val ed = EditText(act).apply { setText(prefs.getString("device_nickname", "ViPods")) }
            android.app.AlertDialog.Builder(act).setTitle("Device Nickname").setView(ed)
                .setPositiveButton("Save") { _, _ -> prefs.edit().putString("device_nickname", ed.text.toString().trim().ifBlank { "ViPods" }).apply(); onRecreate() }
                .setNegativeButton("Cancel", null).show()
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 } })

        // Audio, Switcher & Gestures
        val sys = sec(act, "SYSTEM & GESTURES")
        sys.addView(btn(act, "Dolby Atmos / Spatial Audio") {
            try { act.startActivity(Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).putExtra(AudioEffect.EXTRA_PACKAGE_NAME, act.packageName).putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)) }
            catch (_: Exception) { act.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }
        })
        sys.addView(btn(act, "Switch Device (Mac ↔ Moto)") { act.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 } })
        sys.addView(btn(act, "Share Telemetry Summary") { ViPodsExtras.shareSummary(act, AirPodsMonitorService.latestState) }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 } })
        sys.addView(TextView(act).apply {
            text = "Stem Gestures:  1× Play/Pause  •  2× Next  •  3× Prev  •  Hold Assistant"
            textSize = 11f; typeface = Typeface.MONOSPACE; setTextColor(muted); setPadding(4, 14, 4, 0)
        })

        // 27-Byte Decoder & Signal Log
        val hexCard = sec(act, "27-BYTE BLE FRAME DECODER")
        val hexView = TextView(act).apply { text = "Waiting for frame..."; textSize = 10f; typeface = Typeface.MONOSPACE; setTextColor(white) }
        hexCard.addView(hexView)
        val logCard = sec(act, "LIVE SIGNAL LOG")
        val logView = TextView(act).apply { text = "Waiting..."; textSize = 10f; typeface = Typeface.MONOSPACE; setTextColor(muted) }
        logCard.addView(logView)

        col.addView(smart); col.addView(pop); col.addView(sys); col.addView(hexCard); col.addView(logCard)
        return Triple(ScrollView(act).apply { addView(col) }, hexView, logView)
    }
}
