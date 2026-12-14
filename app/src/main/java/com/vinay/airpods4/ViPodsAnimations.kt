package com.vinay.airpods4

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import kotlin.math.*

class AnimatedCaseHeroView(context: Context) : View(context) {
    private var openProgress = 0f
    private var floatPhase = 0f

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 4.5f; color = Color.parseColor("#F8FAFC")
    }
    private val fillDark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL; color = Color.parseColor("#14161D")
    }
    private val podFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL; color = Color.parseColor("#F8FAFC")
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL; color = Color.argb(30, 248, 250, 252)
    }

    private val openAnim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 850L; interpolator = DecelerateInterpolator()
        addUpdateListener { openProgress = it.animatedValue as Float; invalidate() }
    }
    private val floatAnim = ValueAnimator.ofFloat(0f, (2.0 * PI).toFloat()).apply {
        duration = 2400L; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { floatPhase = it.animatedValue as Float; invalidate() }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); openAnim.start(); floatAnim.start() }
    override fun onDetachedFromWindow() { openAnim.cancel(); floatAnim.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height * 0.62f
        val cw = min(width * 0.44f, 180f); val ch = cw * 0.72f
        val left = cx - cw / 2f; val right = cx + cw / 2f; val top = cy - ch / 2f; val bot = cy + ch / 2f

        // Ambient glow behind case
        canvas.drawCircle(cx, cy - 10f, cw * 0.72f, glowPaint)

        // Two AirPods levitating out as lid opens
        val lift = openProgress * (ch * 0.56f) + sin(floatPhase) * 5f * openProgress
        val podR = cw * 0.13f
        listOf(cx - cw * 0.2f, cx + cw * 0.2f).forEach { px ->
            val py = top + 6f - lift
            canvas.drawRoundRect(RectF(px - podR * 0.35f, py, px + podR * 0.35f, py + podR * 2.5f), 8f, 8f, podFill)
            canvas.drawCircle(px, py, podR, podFill)
        }

        // Case lower body
        val body = RectF(left, top + ch * 0.28f, right, bot)
        canvas.drawRoundRect(body, 28f, 28f, fillDark)
        canvas.drawRoundRect(body, 28f, 28f, strokePaint)
        // LED dot on case
        canvas.drawCircle(cx, top + ch * 0.56f, 5f, podFill)

        // Case hinged lid flipping open (perspective scaleY)
        val lidH = ch * 0.32f
        val lidScale = 1f - openProgress * 0.68f
        val lidTop = top + ch * 0.28f - lidH * lidScale - openProgress * 22f
        val lid = RectF(left + openProgress * 8f, lidTop, right - openProgress * 8f, top + ch * 0.28f)
        canvas.drawRoundRect(lid, 22f, 22f, fillDark)
        canvas.drawRoundRect(lid, 22f, 22f, strokePaint)
    }
}

class LiveWaveformView(context: Context) : View(context) {
    private var playing = false
    private var phase = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F8FAFC") }
    private val anim = ValueAnimator.ofFloat(0f, (2.0 * PI).toFloat()).apply {
        duration = 1100L; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; if (playing) invalidate() }
    }

    fun setPlaying(active: Boolean) {
        if (playing == active) return
        playing = active; invalidate()
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val bars = 14
        val gap = width.toFloat() / (bars * 2f)
        val midY = height / 2f
        paint.alpha = if (playing) 230 else 60
        for (i in 0 until bars) {
            val amp = if (playing) (0.25f + 0.75f * abs(sin(phase + i * 0.65f))).toFloat() else 0.14f
            val h = max(6f, height * 0.85f * amp)
            val x = gap * (i * 2 + 0.5f)
            canvas.drawRoundRect(RectF(x, midY - h / 2f, x + gap * 1.1f, midY + h / 2f), 6f, 6f, paint)
        }
    }
}

class RssiWaveGraphView(context: Context) : View(context) {
    private val samples = mutableListOf<Int>()
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4f; color = Color.parseColor("#F8FAFC") }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.argb(28, 248, 250, 252) }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1D202A"); strokeWidth = 2f }

    fun push(rssi: Int) {
        samples.add(rssi.coerceIn(-95, -30))
        if (samples.size > 32) samples.removeAt(0)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat(); val w = width.toFloat()
        canvas.drawLine(0f, h * 0.5f, w, h * 0.5f, gridPaint)
        if (samples.size < 2) return
        val path = Path(); val fill = Path()
        samples.forEachIndexed { i, v ->
            val x = w * (i.toFloat() / (samples.size - 1))
            val norm = ((v + 95f) / 65f).coerceIn(0.05f, 0.98f)
            val y = h * (1f - norm)
            if (i == 0) { path.moveTo(x, y); fill.moveTo(x, h); fill.lineTo(x, y) }
            else { path.lineTo(x, y); fill.lineTo(x, y) }
        }
        fill.lineTo(w, h); fill.close()
        canvas.drawPath(fill, fillPaint); canvas.drawPath(path, linePaint)
    }
}
