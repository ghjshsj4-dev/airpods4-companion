package com.vinay.airpods4

import android.media.*
import kotlin.concurrent.thread
import kotlin.math.*

object AudioTools {
    fun playLocatorChime(leftVol: Float, rightVol: Float) = thread {
        playTone(freqHz = 2400.0, durationMs = 2400, leftVol = leftVol, rightVol = rightVol, pulseHz = 4.0)
    }

    fun playWaterEject() = thread {
        playTone(freqHz = 165.0, durationMs = 6000, leftVol = 1f, rightVol = 1f, pulseHz = 2.5)
    }

    fun playStereoCheck() = thread {
        playTone(440.0, 900, 1f, 0f, 0.0)
        Thread.sleep(180)
        playTone(554.37, 900, 0f, 1f, 0.0)
        Thread.sleep(180)
        playTone(659.25, 1000, 1f, 1f, 0.0)
    }

    private fun playTone(freqHz: Double, durationMs: Int, leftVol: Float, rightVol: Float, pulseHz: Double) {
        val sr = 44100
        val count = (sr * durationMs) / 1000
        val pcm = ShortArray(count * 2)
        for (i in 0 until count) {
            val t = i.toDouble() / sr
            val fade = min(1.0, min(i / 600.0, (count - i) / 600.0))
            val mod = if (pulseHz > 0.0) 0.5 + 0.5 * sin(2.0 * PI * pulseHz * t) else 1.0
            val s = sin(2.0 * PI * freqHz * t) * 28000.0 * fade * mod
            pcm[i * 2] = (s * leftVol).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            pcm[i * 2 + 1] = (s * rightVol).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setBufferSizeInBytes(pcm.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        try {
            track.write(pcm, 0, pcm.size)
            track.play()
            Thread.sleep(durationMs.toLong() + 80L)
        } catch (_: Exception) {
        } finally {
            try { track.stop(); track.release() } catch (_: Exception) {}
        }
    }
}
