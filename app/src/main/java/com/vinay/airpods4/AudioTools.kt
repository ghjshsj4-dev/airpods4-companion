package com.vinay.airpods4

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import kotlin.math.PI
import kotlin.math.sin

object AudioTools {

    enum class Preset(val label: String, val gains: IntArray, val loudnessMb: Int) {
        OFF("EQ Preset: OFF (Flat)", intArrayOf(0, 0, 0, 0, 0), 0),
        AIRPODS_BASS("EQ Preset: AirPods 4 Bass Boost", intArrayOf(700, 400, 0, 250, 400), 250),
        SPATIAL_WIDE("EQ Preset: Wide & Crisp", intArrayOf(400, 100, -150, 450, 750), 300),
        VOCAL_CLEAR("EQ Preset: Vocal / Podcast", intArrayOf(-200, 100, 600, 500, 200), 200)
    }

    private var eq: Equalizer? = null
    private var loudness: LoudnessEnhancer? = null
    private var currentPreset = Preset.OFF

    fun playLocatorChime(leftVolume: Float, rightVolume: Float) {
        Thread {
            val sampleRate = 44100
            val durationSec = 1.6
            val numSamples = (sampleRate * durationSec).toInt()
            val samples = ShortArray(numSamples)
            for (i in 0 until numSamples) {
                val t = i.toDouble() / sampleRate
                val pulse = if (((t * 4).toInt() % 2) == 0) 1.0 else 0.0
                val wave = sin(2.0 * PI * 2400.0 * t) * pulse
                samples[i] = (wave * Short.MAX_VALUE * 0.85).toInt().toShort()
            }
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(samples.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            try {
                track.write(samples, 0, samples.size)
                track.setStereoVolume(leftVolume, rightVolume)
                track.play()
                Thread.sleep((durationSec * 1000).toLong() + 150)
            } catch (_: Exception) {
            } finally {
                try { track.stop() } catch (_: Exception) {}
                try { track.release() } catch (_: Exception) {}
            }
        }.start()
    }

    fun nextPreset(): String {
        val values = Preset.values()
        currentPreset = values[(currentPreset.ordinal + 1) % values.size]
        return applyPreset(currentPreset)
    }

    private fun applyPreset(preset: Preset): String {
        var appliedAny = false
        try {
            if (eq == null) eq = Equalizer(0, 0)
            eq?.let { e ->
                val bands = e.numberOfBands.toInt()
                val range = e.bandLevelRange
                for (b in 0 until bands) {
                    val target = preset.gains[b.coerceAtMost(preset.gains.lastIndex)]
                    val clamped = target.coerceIn(range[0].toInt(), range[1].toInt()).toShort()
                    e.setBandLevel(b.toShort(), clamped)
                }
                e.setEnabled(preset != Preset.OFF)
                appliedAny = true
            }
        } catch (_: Exception) {}

        try {
            if (loudness == null) loudness = LoudnessEnhancer(0)
            loudness?.let { l ->
                l.setTargetGain(preset.loudnessMb)
                l.setEnabled(preset != Preset.OFF)
                appliedAny = true
            }
        } catch (_: Exception) {}

        return if (appliedAny) preset.label else "Use Dolby Atmos button below"
    }

    fun release() {
        try { eq?.release() } catch (_: Exception) {}
        try { loudness?.release() } catch (_: Exception) {}
        eq = null
        loudness = null
    }
}
