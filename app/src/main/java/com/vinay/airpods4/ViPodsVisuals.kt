package com.vinay.airpods4

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import kotlin.math.*

class RadialBatteryView(context: Context) : View(context) {
    private var sweepPct = 0f
    private var activeGlow = false
    private var isLow = false
    private var isOffline = true
    private var anim: ValueAnimator? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = Color.parseColor("#22242E")
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = Color.parseColor("#F8FAFC")
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.argb(42, 248, 250, 252)
    }

    fun setBattery(pct: Int, glow: Boolean) {
        isOffline = pct < 0
        isLow = pct in 0..20
        activeGlow = glow && !isOffline
        val target = pct.coerceIn(0, 100).toFloat()
        anim?.cancel()
        anim = ValueAnimator.ofFloat(sweepPct, target).apply {
            duration = 420L; interpolator = DecelerateInterpolator()
            addUpdateListener { sweepPct = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val size = min(width, height).toFloat()
        val sw = size * 0.085f
        val pad = sw * 1.4f
        val rect = RectF(pad, pad, size - pad, size - pad)
        trackPaint.strokeWidth = sw
        arcPaint.strokeWidth = sw
        arcPaint.color = when {
            isOffline -> Color.parseColor("#2A2C35")
            isLow -> Color.parseColor("#F87171")
            activeGlow -> Color.parseColor("#FFFFFF")
            else -> Color.parseColor("#A1A8B8")
        }
        if (activeGlow) {
            glowPaint.strokeWidth = sw * 1.9f
            canvas.drawArc(rect, 135f, 270f * (sweepPct / 100f), false, glowPaint)
        }
        canvas.drawArc(rect, 135f, 270f, false, trackPaint)
        if (!isOffline && sweepPct > 0f) {
            canvas.drawArc(rect, 135f, 270f * (sweepPct / 100f), false, arcPaint)
        }
    }
}

class SonarRadarView(context: Context) : View(context) {
    private var phase = 0f
    private var strength = 0f // 0..1
    private var online = false

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2f; color = Color.parseColor("#222530")
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 3f; color = Color.parseColor("#F8FAFC")
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL; color = Color.parseColor("#F8FAFC")
    }
    private val sweepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL; color = Color.argb(26, 248, 250, 252)
    }

    private val pulse = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2200L; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    fun updateSignal(rssi: Int?) {
        if (rssi == null) { online = false; strength = 0f; invalidate(); return }
        online = true
        strength = ((rssi + 90f) / 55f).coerceIn(0.08f, 1f)
        val targetDur = (2400L - (strength * 1400L).toLong()).coerceIn(900L, 2400L)
        if (abs(pulse.duration - targetDur) > 250L) pulse.duration = targetDur
        invalidate()
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (!pulse.isStarted) pulse.start() }
    override fun onDetachedFromWindow() { pulse.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val maxR = min(cx, cy) - 16f
        // Crosshairs & static rings
        canvas.drawLine(cx - maxR, cy, cx + maxR, cy, gridPaint)
        canvas.drawLine(cx, cy - maxR, cx, cy + maxR, gridPaint)
        for (i in 1..3) canvas.drawCircle(cx, cy, maxR * (i / 3f), gridPaint)

        // Rotating radar sweep sector
        val sweepAngle = phase * 360f
        canvas.drawArc(RectF(cx - maxR, cy - maxR, cx + maxR, cy + maxR), sweepAngle, 48f, true, sweepPaint)

        // 3 expanding monochrome pulse rings
        for (i in 0..2) {
            val p = (phase + i / 3f) % 1f
            val r = maxR * p
            ringPaint.alpha = ((1f - p) * (if (online) 210 else 65)).toInt()
            canvas.drawCircle(cx, cy, r, ringPaint)
        }

        // Center dot + proximity blip
        dotPaint.alpha = if (online) 255 else 90
        canvas.drawCircle(cx, cy, 10f, dotPaint)
        if (online) {
            val distR = maxR * (1f - strength * 0.82f)
            val bx = cx + distR * cos(Math.toRadians(-45.0)).toFloat()
            val by = cy + distR * sin(Math.toRadians(-45.0)).toFloat()
            ringPaint.alpha = 180; canvas.drawCircle(bx, by, 18f, ringPaint)
            canvas.drawCircle(bx, by, 8f, dotPaint)
        }
    }
}

class BatterySparklineView(context: Context) : View(context) {
    private val leftPts = mutableListOf<Int>()
    private val rightPts = mutableListOf<Int>()
    private val casePts = mutableListOf<Int>()

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E2028"); strokeWidth = 2f }
    private val lPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4.5f; color = Color.parseColor("#FFFFFF") }
    private val rPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3.5f; color = Color.parseColor("#94A3B8"); pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f) }
    private val cPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f; color = Color.parseColor("#475569") }
    private val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#64748B"); textSize = 24f; typeface = Typeface.MONOSPACE }

    fun pushSample(l: Int, r: Int, c: Int) {
        if (l < 0 || r < 0) return
        val safeC = if (c >= 0) c else (casePts.lastOrNull() ?: 0)
        if (leftPts.lastOrNull() == l && rightPts.lastOrNull() == r && casePts.lastOrNull() == c && leftPts.size > 1) return
        leftPts.add(l.coerceIn(0, 100)); rightPts.add(r.coerceIn(0, 100)); casePts.add(safeC.coerceIn(0, 100))
        if (leftPts.size > 30) { leftPts.removeAt(0); rightPts.removeAt(0); casePts.removeAt(0) }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val padL = 66f; val padR = 16f; val padT = 18f; val padB = 22f
        val w = width - padL - padR; val h = height - padT - padB
        listOf(100, 50, 0).forEach { v ->
            val y = padT + h * (1f - v / 100f)
            canvas.drawLine(padL, y, width - padR, y, gridPaint)
            canvas.drawText("$v%", 4f, y + 8f, txtPaint)
        }
        fun drawSeries(pts: List<Int>, paint: Paint) {
            if (pts.size < 2) return
            val path = Path()
            pts.forEachIndexed { i, v ->
                val x = padL + w * (i.toFloat() / (pts.size - 1).coerceAtLeast(1))
                val y = padT + h * (1f - v / 100f)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, paint)
        }
        drawSeries(casePts, cPaint); drawSeries(rightPts, rPaint); drawSeries(leftPts, lPaint)
    }
}
