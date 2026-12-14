package com.vinay.airpods4

enum class MediaAction { NONE, PAUSE, PLAY }

class PlayPauseEngine {
    private var lastCount: Int? = null
    private var pausedByUsAtMs: Long = 0L
    private var lastActionAtMs: Long = 0L
    private var pendingPauseTarget: Int? = null
    private var pendingPauseNanos: Long = 0L

    fun evaluate(
        inEarCount: Int,
        timestampNanos: Long,
        isMusicActive: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): MediaAction {
        val prev = lastCount
        if (prev == null) { lastCount = inEarCount; return MediaAction.NONE }
        if (nowMs - lastActionAtMs < 1000L) return MediaAction.NONE

        val wasPausedByUs = pausedByUsAtMs > 0L && (nowMs - pausedByUsAtMs) <= 300_000L

        val pPause = pendingPauseTarget
        if (pPause != null) {
            if (inEarCount <= pPause) {
                if (timestampNanos != pendingPauseNanos) {
                    lastCount = inEarCount; pendingPauseTarget = null
                    if (isMusicActive) {
                        pausedByUsAtMs = nowMs; lastActionAtMs = nowMs
                        return MediaAction.PAUSE
                    }
                }
                return MediaAction.NONE
            } else {
                pendingPauseTarget = null
            }
        }

        if (inEarCount == prev) return MediaAction.NONE

        if (inEarCount < prev) {
            if (isMusicActive) {
                pendingPauseTarget = inEarCount; pendingPauseNanos = timestampNanos
            } else {
                lastCount = inEarCount
            }
            return MediaAction.NONE
        }

        lastCount = inEarCount
        if (wasPausedByUs && !isMusicActive) {
            pausedByUsAtMs = 0L; lastActionAtMs = nowMs
            return MediaAction.PLAY
        }
        return MediaAction.NONE
    }
}
