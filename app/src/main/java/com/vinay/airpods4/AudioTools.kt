package com.vinay.airpods4

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.audiofx.BassBoost
import android.media.audiofx.Virtualizer
import kotlin.math.PI
import kotlin.math.sin

object AudioTools {

    private var virtualizer: Virtualizer? = null
    private var bassBoost: BassBoost? = null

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

    fun setSpatialAndBass(enabled: Boolean): String {
        return try {
            if (virtualizer == null) virtualizer = Virtualizer(0, 0)
            if (bassBoost == null) bassBoost = BassBoost(0, 0)

            virtualizer?.apply {
                if (strengthSupported) setStrength(if (enabled) 850.toShort() else 0.toShort())
                this.enabled = enabled
            }
            bassBoost?.apply {
                if (strengthSupported) setStrength(if (enabled) 550.toShort() else 0.toShort())
                this.enabled = enabled
            }
            if (enabled) "Spatial Wide + Bass Boost: ON" else "Spatial Wide + Bass Boost: OFF"
        } catch (e: Exception) {
            "Audio FX unavailable: ${e.message}"
        }
    }

    fun release() {
        try { virtualizer?.release() } catch (_: Exception) {}
        try { bassBoost?.release() } catch (_: Exception) {}
        virtualizer = null
        bassBoost = null
    }
}
