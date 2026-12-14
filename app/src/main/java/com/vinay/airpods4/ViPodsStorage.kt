package com.vinay.airpods4

import android.content.Context
import android.media.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread
import kotlin.math.*

object ViPodsStorage {
    private const val PREFS = "vipods_history"

    fun recordMinuteAndBattery(ctx: Context, l: Int, r: Int, c: Int) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val lastMinMs = p.getLong("last_min_ms", 0L)
        val now = System.currentTimeMillis()
        val ed = p.edit()
        if (now - lastMinMs >= 60_000L) {
            val todayMins = p.getInt("mins_$day", 0) + 1
            ed.putInt("mins_$day", todayMins).putLong("last_min_ms", now)
            ed.putInt("total_mins", p.getInt("total_mins", 0) + 1)
        }
        if (l >= 0 && r >= 0) {
            val prevL = p.getInt("prev_l", l)
            if (l < prevL) ed.putInt("drain_units", p.getInt("drain_units", 0) + (prevL - l))
            ed.putInt("prev_l", l)
            val gapSum = p.getInt("gap_sum", 0) + abs(l - r)
            val gapCnt = p.getInt("gap_cnt", 0) + 1
            ed.putInt("gap_sum", gapSum).putInt("gap_cnt", gapCnt)
            val hist = (p.getString("bat_hist", "") ?: "").split(";").filter { it.isNotBlank() }.toMutableList()
            val entry = "$l,$r,${c.coerceAtLeast(0)}"
            if (hist.lastOrNull() != entry) {
                hist.add(entry)
                while (hist.size > 30) hist.removeAt(0)
                ed.putString("bat_hist", hist.joinToString(";"))
            }
        }
        ed.apply()
    }

    fun loadHistory(ctx: Context): List<Triple<Int, Int, Int>> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("bat_hist", "") ?: return emptyList()
        return raw.split(";").mapNotNull {
            val parts = it.split(",")
            if (parts.size == 3) Triple(parts[0].toIntOrNull() ?: 0, parts[1].toIntOrNull() ?: 0, parts[2].toIntOrNull() ?: 0) else null
        }
    }

    fun getUsageSummary(ctx: Context): String {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val todayM = p.getInt("mins_$day", 0)
        val totalM = p.getInt("total_mins", 0)
        val cycles = p.getInt("drain_units", 0) / 100.0
        val avgGap = p.getInt("gap_sum", 0) / p.getInt("gap_cnt", 1).coerceAtLeast(1)
        val health = when { avgGap <= 8 -> "Excellent"; avgGap <= 15 -> "Good"; else -> "Check L/R" }
        return "Today: ${todayM}m • Total: ${totalM}m • Cycles: ${"%.1f".format(cycles)} • Health: $health"
    }

    fun getAudioSinksReport(ctx: Context): String {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val devs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return devs.take(4).joinToString("\n") { d ->
            val rates = d.sampleRates.takeIf { it.isNotEmpty() }?.maxOrNull()?.let { "${it / 1000}kHz" } ?: "Auto"
            "• ${d.productName} (Type ${d.type}, $rates)"
        }.ifEmpty { "No output sinks found" }
    }

    fun exportSettingsJson(ctx: Context): String {
        val p = ctx.getSharedPreferences(AirPodsMonitorService.PREFS_NAME, Context.MODE_PRIVATE)
        return p.all.entries.joinToString(",\n", "{\n", "\n}") { (k, v) -> "  \"$k\": \"$v\"" }
    }

    fun playBurnInSweep() = thread {
        val sr = 44100; val dur = 5; val n = sr * dur; val pcm = ShortArray(n * 2)
        var phase = 0.0
        for (i in 0 until n) {
            val frac = i.toDouble() / n
            val freq = 30.0 * 500.0.pow(frac) // 30 Hz -> 15 kHz log sweep
            phase += 2.0 * PI * freq / sr
            val fade = min(1.0, min(i / 800.0, (n - i) / 800.0))
            val v = (sin(phase) * 18000.0 * fade).toInt().toShort()
            pcm[i * 2] = v; pcm[i * 2 + 1] = v
        }
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setBufferSizeInBytes(pcm.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
        try { track.write(pcm, 0, pcm.size); track.play(); Thread.sleep(dur * 1000L + 100L) }
        catch (_: Exception) {}
        finally { try { track.stop(); track.release() } catch (_: Exception) {} }
    }
}
