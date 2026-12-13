package com.vinay.airpods4

enum class MediaAction { NONE, PAUSE, PLAY }

class PlayPauseEngine {
    private var lastCount: Int? = null
    private var pausedByUsAtMs: Long = 0L
    private var lastActionAtMs: Long = 0L

    fun evaluate(
        inEarCount: Int,
        timestampNanos: Long,
        isMusicActive: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): MediaAction {
        val prev = lastCount
        if (prev == null) {
            lastCount = inEarCount
            return MediaAction.NONE
        }

        // Ignore brief sensor/audio-buffer settle window right after we trigger pause/play
        if (nowMs - lastActionAtMs < 1000L) return MediaAction.NONE

        if (inEarCount == prev) return MediaAction.NONE

        val wasPausedByUs = pausedByUsAtMs > 0L && (nowMs - pausedByUsAtMs) <= 300_000L

        // Bud removed (2->1, 2->0, or 1->0)
        if (inEarCount < prev) {
            lastCount = inEarCount
            if (isMusicActive) {
                pausedByUsAtMs = nowMs
                lastActionAtMs = nowMs
                return MediaAction.PAUSE
            }
            return MediaAction.NONE
        }

        // Bud re-inserted (0->1, 0->2, or 1->2)
        lastCount = inEarCount
        if (wasPausedByUs && !isMusicActive) {
            pausedByUsAtMs = 0L
            lastActionAtMs = nowMs
            return MediaAction.PLAY
        }
        return MediaAction.NONE
    }
}
