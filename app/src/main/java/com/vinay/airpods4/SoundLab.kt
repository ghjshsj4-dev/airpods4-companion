package com.vinay.airpods4

import android.media.*
import java.util.Random
import kotlin.concurrent.thread
import kotlin.math.*

object SoundLab {
    @Volatile private var running = false
    @Volatile private var activeMode = ""
    @Volatile private var activeTrack: AudioTrack? = null

    fun currentMode(): String = if (running) activeMode else ""

    fun stop() {
        running = false
        activeMode = ""
        try { activeTrack?.stop(); activeTrack?.release() } catch (_: Exception) {}
        activeTrack = null
    }

    fun toggleAmbient(mode: String): Boolean {
        if (running && activeMode == mode) { stop(); return false }
        stop()
        running = true; activeMode = mode
        thread {
            val sr = 22050
            val bufSize = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(bufSize).setTransferMode(AudioTrack.MODE_STREAM).build()
            activeTrack = track
            val rng = Random()
            val pcm = ShortArray(1024 * 2)
            var brown = 0.0; var b0 = 0.0; var b1 = 0.0; var b2 = 0.0; var phaseL = 0.0; var phaseR = 0.0
            try {
                track.play()
                while (running) {
                    for (i in 0 until 1024) {
                        val w = rng.nextDouble() * 2.0 - 1.0
                        var l = 0.0; var r = 0.0
                        when (mode) {
                            "WHITE" -> { l = w * 0.25; r = l }
                            "PINK" -> {
                                b0 = 0.997 * b0 + w * 0.029; b1 = 0.985 * b1 + w * 0.032; b2 = 0.950 * b2 + w * 0.048
                                l = (b0 + b1 + b2 + w * 0.018) * 0.55; r = l
                            }
                            "BROWN" -> {
                                brown = (brown + 0.02 * w) / 1.02
                                l = (brown * 3.2).coerceIn(-0.9, 0.9); r = l
                            }
                            "FOCUS40" -> {
                                phaseL += 2.0 * PI * 200.0 / sr; phaseR += 2.0 * PI * 240.0 / sr
                                l = sin(phaseL) * 0.35; r = sin(phaseR) * 0.35
                            }
                        }
                        pcm[i * 2] = (l * 24000).toInt().coerceIn(-32000, 32000).toShort()
                        pcm[i * 2 + 1] = (r * 24000).toInt().coerceIn(-32000, 32000).toShort()
                    }
                    track.write(pcm, 0, pcm.size)
                }
            } catch (_: Exception) {}
            finally { try { track.stop(); track.release() } catch (_: Exception) {} }
        }
        return true
    }

    fun startEscalatingAlarm(): Boolean {
        if (running && activeMode == "ALARM") { stop(); return false }
        stop(); running = true; activeMode = "ALARM"
        thread {
            val sr = 22050
            val buf = ShortArray(sr * 2)
            var step = 0
            while (running && step < 12) {
                val gain = ((step + 1) / 12.0).coerceIn(0.15, 1.0)
                for (i in 0 until sr) {
                    val t = i.toDouble() / sr
                    val beep = if ((t * 4).toInt() % 2 == 0) 1.0 else 0.0
                    val v = (sin(2.0 * PI * 2600.0 * t) * 30000.0 * gain * beep).toInt().toShort()
                    buf[i * 2] = v; buf[i * 2 + 1] = v
                }
                playShortPcm(sr, buf)
                step++
            }
            if (activeMode == "ALARM") stop()
        }
        return true
    }

    fun playFreqBurst(freqHz: Double, ms: Int = 850) = thread {
        val sr = 44100; val n = (sr * ms) / 1000; val pcm = ShortArray(n * 2)
        for (i in 0 until n) {
            val fade = min(1.0, min(i / 400.0, (n - i) / 400.0))
            val v = (sin(2.0 * PI * freqHz * i / sr) * 26000.0 * fade).toInt().toShort()
            pcm[i * 2] = v; pcm[i * 2 + 1] = v
        }
        playShortPcm(sr, pcm)
    }

    private fun playShortPcm(sr: Int, pcm: ShortArray) {
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setBufferSizeInBytes(pcm.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
        try { track.write(pcm, 0, pcm.size); track.play(); Thread.sleep((pcm.size / 2L * 1000L) / sr + 40L) }
        catch (_: Exception) {}
        finally { try { track.stop(); track.release() } catch (_: Exception) {} }
    }
}
