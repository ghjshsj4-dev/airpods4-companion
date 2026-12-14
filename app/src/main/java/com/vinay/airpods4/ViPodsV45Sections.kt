package com.vinay.airpods4

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

object ViPodsV45Sections {
    @Volatile private var latencyRunning = false
    @Volatile private var sweepRunning = false
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()
    private fun prefs(c: Context) = c.getSharedPreferences("vipods_prefs", Context.MODE_PRIVATE)

    private fun card(c: Context, title: String): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#0F1117"))
            setStroke(dp(c, 1), Color.parseColor("#1E222D"))
            cornerRadius = dp(c, 16).toFloat()
        }
        setPadding(dp(c, 14), dp(c, 14), dp(c, 14), dp(c, 14))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, 12) }
        addView(TextView(c).apply {
            text = title; textSize = 11f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#64748B")); letterSpacing = 0.08f
            setPadding(0, 0, 0, dp(c, 10))
        })
    }

    private fun btn(c: Context, label: String, active: Boolean = false, onClick: () -> Unit) = TextView(c).apply {
        text = label; textSize = 12.5f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        setTextColor(Color.parseColor(if (active) "#050507" else "#F8FAFC"))
        background = GradientDrawable().apply {
            setColor(Color.parseColor(if (active) "#F8FAFC" else "#161922"))
            setStroke(dp(c, 1), Color.parseColor(if (active) "#F8FAFC" else "#252A38"))
            cornerRadius = dp(c, 10).toFloat()
        }
        setPadding(dp(c, 10), dp(c, 10), dp(c, 10), dp(c, 10))
        setOnClickListener { onClick() }
    }

    private fun row(c: Context, vararg views: View): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, 8) }
        views.forEachIndexed { i, v ->
            addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (i > 0) leftMargin = dp(c, 6)
            })
        }
    }

    fun buildLabCard(c: Context): LinearLayout = card(c, "LATENCY, BURN-IN & SHORTCUTS").apply {
        val flashDot = View(c).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#1E222D")) }
            layoutParams = LinearLayout.LayoutParams(dp(c, 22), dp(c, 22)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(c, 8) }
        }
        addView(flashDot)
        lateinit var latBtn: TextView
        latBtn = btn(c, "Start Latency Click-Flash") {
            latencyRunning = !latencyRunning
            latBtn.text = if (latencyRunning) "Stop Latency Test" else "Start Latency Click-Flash"
            if (latencyRunning) runLatencyLoop(flashDot)
        }
        lateinit var sweepBtn: TextView
        sweepBtn = btn(c, "Burn-In Sweep (30Hz–15kHz)") {
            if (sweepRunning) { sweepRunning = false; sweepBtn.text = "Burn-In Sweep (30Hz–15kHz)"; return@btn }
            sweepRunning = true; sweepBtn.text = "Sweeping… Tap to Stop"
            playBurnInSweep { mainHandler.post { sweepBtn.text = "Burn-In Sweep (30Hz–15kHz)" } }
        }
        addView(row(c, latBtn))
        addView(row(c, sweepBtn))
        addView(row(c,
            btn(c, "Study / DND") {
                val i = Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { c.startActivity(i) }.onFailure { c.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            },
            btn(c, "Audio Output") {
                c.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        ))
    }

    fun buildControlsCard(c: Context): LinearLayout = card(c, "PRO PREFERENCES & DIAGNOSTICS").apply {
        val p = prefs(c)
        addView(TextView(c).apply { text = "Lid Pop-Up Auto-Dismiss"; textSize = 12f; setTextColor(Color.parseColor("#94A3B8")); setPadding(0, 0, 0, dp(c, 6)) })
        val durRow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, 10) } }
        fun renderDur() {
            durRow.removeAllViews()
            val cur = p.getInt("popup_duration_sec", 5)
            listOf(3 to "3s", 5 to "5s", 8 to "8s", 0 to "Manual").forEachIndexed { idx, (sec, lbl) ->
                durRow.addView(btn(c, lbl, cur == sec) { p.edit().putInt("popup_duration_sec", sec).apply(); renderDur() },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { if (idx > 0) leftMargin = dp(c, 6) })
            }
        }
        renderDur(); addView(durRow)

        addView(TextView(c).apply { text = "Low-Battery Alert Threshold"; textSize = 12f; setTextColor(Color.parseColor("#94A3B8")); setPadding(0, 0, 0, dp(c, 6)) })
        val lowRow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, 10) } }
        fun renderLow() {
            lowRow.removeAllViews()
            val cur = p.getInt("low_batt_threshold", 20)
            listOf(10, 20, 30).forEachIndexed { idx, pct ->
                lowRow.addView(btn(c, "$pct%", cur == pct) { p.edit().putInt("low_batt_threshold", pct).apply(); renderLow() },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { if (idx > 0) leftMargin = dp(c, 6) })
            }
        }
        renderLow(); addView(lowRow)

        addView(LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(c, 2), 0, dp(c, 10))
            addView(TextView(c).apply { text = "Bedtime Volume Cap (40% on Sleep Timer)"; textSize = 13f; setTextColor(Color.parseColor("#F8FAFC")) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(Switch(c).apply {
                isChecked = p.getBoolean("bedtime_vol_cap", true)
                setOnCheckedChangeListener { _, on -> p.edit().putBoolean("bedtime_vol_cap", on).apply() }
            })
        })
        addView(row(c,
            btn(c, "Audio Sink Inspector") { showAudioSinksDialog(c) },
            btn(c, "Export Settings JSON") { exportSettings(c) }
        ))
    }

    private fun runLatencyLoop(dot: View) {
        Thread {
            while (latencyRunning) {
                mainHandler.post { (dot.background as? GradientDrawable)?.setColor(Color.parseColor("#F8FAFC")) }
                playTone(1000.0, 45)
                Thread.sleep(90)
                mainHandler.post { (dot.background as? GradientDrawable)?.setColor(Color.parseColor("#1E222D")) }
                Thread.sleep(910)
            }
        }.start()
    }

    private fun playTone(hz: Double, ms: Int) = runCatching {
        val sr = 44100; val n = (sr * ms) / 1000; val buf = ShortArray(n)
        for (i in 0 until n) buf[i] = (sin(2.0 * PI * hz * i / sr) * 24000).toInt().toShort()
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(n * 2).build()
        t.write(buf, 0, n); t.play(); Thread.sleep(ms.toLong() + 20); t.stop(); t.release()
    }

    private fun playBurnInSweep(onDone: () -> Unit) {
        Thread {
            runCatching {
                val sr = 44100; val sec = 8; val n = sr * sec; val buf = ShortArray(n)
                var phase = 0.0
                for (i in 0 until n) {
                    val f = 30.0 * (15000.0 / 30.0).pow(i.toDouble() / n)
                    phase += 2.0 * PI * f / sr
                    buf[i] = (sin(phase) * 16000).toInt().toShort()
                }
                val t = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(n * 2).build()
                t.write(buf, 0, n); t.play()
                val start = System.currentTimeMillis()
                while (sweepRunning && System.currentTimeMillis() - start < sec * 1000L) Thread.sleep(100)
                t.stop(); t.release()
            }
            sweepRunning = false; onDone()
        }.start()
    }

    private fun showAudioSinksDialog(c: Context) {
        val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val lines = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).joinToString("\n\n") { d ->
            val kind = when (d.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO"
                AudioDeviceInfo.TYPE_BLE_HEADSET -> "BLE Audio"
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone Speaker"
                else -> "Output #${d.type}"
            }
            val rates = if (d.sampleRates.isEmpty()) "Dynamic" else d.sampleRates.joinToString(", ") { "${it / 1000}kHz" }
            "${d.productName} ($kind)\nRates: $rates"
        }
        AlertDialog.Builder(c, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Audio Sinks & Sample Rates")
            .setMessage(lines.ifBlank { "No active audio outputs found." })
            .setPositiveButton("Close", null).show()
    }

    private fun exportSettings(c: Context) {
        val map = prefs(c).all
        val json = buildString {
            append("{\n")
            map.entries.forEachIndexed { i, (k, v) ->
                val vStr = if (v is Number || v is Boolean) "$v" else "\"${v.toString().replace("\"", "\\\"")}\""
                append("  \"$k\": $vStr${if (i < map.size - 1) "," else ""}\n")
            }
            append("}")
        }
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, "ViPods Settings Backup"); putExtra(Intent.EXTRA_TEXT, json)
        }
        runCatching { c.startActivity(Intent.createChooser(share, "Export ViPods Settings JSON")) }
            .onFailure { Toast.makeText(c, "Backup ready (${map.size} keys)", Toast.LENGTH_SHORT).show() }
    }
}
