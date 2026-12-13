package com.vinay.airpods4

enum class MediaAction { NONE, PAUSE, PLAY }

class PlayPauseEngine {
    private var stableCount: Int? = null
    private var pausedByUsAtMs: Long = 0L

    private var pendingPauseTarget: Int? = null
    private var pendingPauseFirstNanos: Long = 0L
    private var pendingPauseHits: Int = 0

    private var pendingPlayTarget: Int? = null
    private var pendingPlayFirstNanos: Long = 0L

    fun evaluate(
        inEarCount: Int,
        timestampNanos: Long,
        isMusicActive: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): MediaAction {
        val prev = stableCount
        if (prev == null) {
            stableCount = inEarCount
            return MediaAction.NONE
        }

        val wasPausedByUs = pausedByUsAtMs > 0L && (nowMs - pausedByUsAtMs) <= 300_000L

        // 1. Check pending PAUSE confirmation (2 distinct packets confirming removal)
        val pPause = pendingPauseTarget
        if (pPause != null) {
            if (inEarCount <= pPause) {
                if (timestampNanos != pendingPauseFirstNanos) {
                    pendingPauseHits++
                    pendingPauseFirstNanos = timestampNanos
                }
                if (pendingPauseHits >= 2) {
                    stableCount = inEarCount
                    pendingPauseTarget = null
                    pendingPauseHits = 0
                    if (isMusicActive) {
                        pausedByUsAtMs = nowMs
                        return MediaAction.PAUSE
                    }
                }
                return MediaAction.NONE
            } else {
                pendingPauseTarget = null
                pendingPauseHits = 0
            }
        }

        // 2. Check pending PLAY confirmation (1 extra distinct packet confirming re-insertion)
        val pPlay = pendingPlayTarget
        if (pPlay != null) {
            if (inEarCount >= pPlay) {
                if (timestampNanos != pendingPlayFirstNanos) {
                    stableCount = inEarCount
                    pendingPlayTarget = null
                    if (wasPausedByUs && !isMusicActive) {
                        pausedByUsAtMs = 0L
                        return MediaAction.PLAY
                    }
                }
                return MediaAction.NONE
            } else {
                pendingPlayTarget = null
            }
        }

        // 3. New removal detected (2->1, 2->0, or 1->0)
        if (inEarCount < prev) {
            if (isMusicActive) {
                pendingPauseTarget = inEarCount
                pendingPauseFirstNanos = timestampNanos
                pendingPauseHits = 1
            } else {
                stableCount = inEarCount
            }
            return MediaAction.NONE
        }

        // 4. New insertion detected (0->1, 0->2, or 1->2)
        if (inEarCount > prev) {
            if (wasPausedByUs && !isMusicActive) {
                pendingPlayTarget = inEarCount
                pendingPlayFirstNanos = timestampNanos
            } else {
                stableCount = inEarCount
            }
        }
        return MediaAction.NONE
    }
}
