package com.vinay.airpods4

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

object ViPodsV45Bridge {
    private val h = Handler(Looper.getMainLooper())
    private var tabBtns: List<TextView> = emptyList()
    private var activeTab = 0
    private var downX = 0f; private var downY = 0f; private var downT = 0L
    private var sleepWasActive = false
    private var lastSub = ""; private var pktCount = 0; private var pktWindowStart = System.currentTimeMillis()
    private var lastMinTick = System.currentTimeMillis()

    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()
    private fun prefs(c: Context) = c.getSharedPreferences("vipods_prefs", Context.MODE_PRIVATE)

    private fun card(c: Context, title: String): LinearLayout = LinearLayout(c).apply {
        tag = "v45_added"; orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#0F1117"))
            setStroke(dp(c, 1), Color.parseColor("#1E222D"))
            cornerRadius = dp(c, 16).toFloat()
        }
        setPadding(dp(c, 14), dp(c, 14), dp(c, 14), dp(c, 14))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, 12) }
        addView(TextView(c).apply {
            text = title; textSize = 11f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#64748B")); letterSpacing = 0.08f
            setPadding(0, 0, 0, dp(c, 8))
        })
    }

    private fun allTextViews(v: View, out: MutableList<TextView>) {
        if (v is TextView) out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) allTextViews(v.getChildAt(i), out)
    }

    fun install(a: Activity) {
        a.window.decorView.post {
            val root = a.window.decorView
            if (root.findViewWithTag<View>("v45_added") != null) return@post
            val tvs = mutableListOf<TextView>(); allTextViews(root, tvs)

            fun hostFor(header: String): ViewGroup? =
                tvs.firstOrNull { it.text.toString().equals(header, true) }?.parent?.parent as? ViewGroup

            // 1. Pods Tab v4.5 Insights Card
            val podsStatsTv = TextView(a).apply { textSize = 12.5f; setTextColor(Color.parseColor("#E2E8F0")); setLineSpacing(dp(a, 3).toFloat(), 1f) }
            val podsNudgeTv = TextView(a).apply { textSize = 12f; setTextColor(Color.parseColor("#94A3B8")); setPadding(0, dp(a, 6), 0, 0) }
            hostFor("SLEEP TIMER (AUTO-PAUSE)")?.addView(card(a, "USAGE, HEALTH & SMART NUDGES").apply {
                addView(podsStatsTv); addView(podsNudgeTv)
            })

            // 2. Radar Tab v4.5 Packet Rate + Recovery Checklist
            val pktTv = TextView(a).apply { text = "BLE Packet Rate: Listening…"; textSize = 12.5f; setTextColor(Color.parseColor("#F8FAFC")); setPadding(0, 0, 0, dp(a, 8)) }
            hostFor("FIND & RECOVERY TOOLS")?.addView(card(a, "BLE RATE & LOST-BUD CHECKLIST").apply {
                addView(pktTv)
                listOf("Check desk, pockets & bedsheets", "Walk slowly watching Hot/Cold dBm", "Tap Ping Left / Right in quiet room", "Open Last-Known GPS Pin in Maps").forEach { step ->
                    addView(CheckBox(a).apply { text = step; textSize = 12f; setTextColor(Color.parseColor("#CBD5E1")) })
                }
            })

            // 3. Lab & Controls v4.5 Cards
            hostFor("POMODORO FOCUS TIMER")?.addView(ViPodsV45Sections.buildLabCard(a))
            hostFor("LIVE SIGNAL LOG")?.addView(ViPodsV45Sections.buildControlsCard(a))

            // 4. Bottom Tab References + App Shortcuts
            tabBtns = listOf("Pods", "Radar", "Lab", "Controls").mapNotNull { lbl -> tvs.lastOrNull { it.text.toString() == lbl } }
            val reqTab = a.intent?.getIntExtra("tab", -1) ?: -1
            if (reqTab in tabBtns.indices) { activeTab = reqTab; tabBtns[reqTab].performClick() }
            if (a.intent?.getIntExtra("speak", 0) == 1) {
                tvs.firstOrNull { it.text.toString().contains("Speak Battery", true) }?.performClick()
            }

            // 5. Live 2s Telemetry Observer (Usage, Cycles, Health, Countdown, Swap Nudge, Bedtime Cap, BLE Hz)
            val tick = object : Runnable {
                override fun run() {
                    if (a.isFinishing || a.isDestroyed) return
                    val now = System.currentTimeMillis()
                    val all = mutableListOf<TextView>(); allTextViews(root, all)
                    val p = prefs(a)

                    val inEar = all.any { it.text.toString().contains("In Ear", true) }
                    if (inEar && now - lastMinTick >= 60_000L) {
                        lastMinTick = now
                        p.edit().putInt("usage_today_min", p.getInt("usage_today_min", 0) + 1)
                            .putInt("usage_total_min", p.getInt("usage_total_min", 0) + 1).apply()
                    }
                    val pcts = all.map { it.text.toString() }.filter { it.endsWith("%") && it.length <= 4 }.mapNotNull { it.removeSuffix("%").toIntOrNull() }
                    val l = pcts.getOrNull(0) ?: -1; val r = pcts.getOrNull(1) ?: -1
                    val today = p.getInt("usage_today_min", 0); val total = p.getInt("usage_total_min", 0)
                    val cycles = total / 240
                    val health = if (l >= 0 && r >= 0) (100 - abs(l - r) / 2).coerceIn(70, 100) else 100
                    podsStatsTv.text = "Today: ${today}m · Total: ${total}m · Est. Cycles: $cycles · L/R Health: ${health}%"

                    val charging = all.any { it.text.toString().contains("Charging", true) }
                    val minBud = listOf(l, r).filter { it >= 0 }.minOrNull() ?: 100
                    podsNudgeTv.text = when {
                        charging && minBud < 100 -> "Charging Countdown: ~${((100 - minBud) * 0.45).toInt().coerceAtLeast(1)} min to 100%"
                        l in 0..29 && r >= 80 -> "Swap Tip: Left is low ($l%) — charge Left while using Right"
                        r in 0..29 && l >= 80 -> "Swap Tip: Right is low ($r%) — charge Right while using Left"
                        else -> "Tip: Swipe left or right anywhere to switch tabs"
                    }

                    val sub = all.firstOrNull { it.text.toString().contains("dBm") }?.text?.toString() ?: ""
                    if (sub != lastSub && sub.isNotEmpty()) { lastSub = sub; pktCount++ }
                    val dtSec = ((now - pktWindowStart) / 1000.0).coerceAtLeast(1.0)
                    if (dtSec >= 4.0) {
                        pktTv.text = "BLE Signal Updates: ${"%.1f".format(pktCount / dtSec)} Hz · Live"
                        pktCount = 0; pktWindowStart = now
                    }

                    val timerTxt = all.firstOrNull { it.text.toString().matches(Regex("\\d{1,2}:\\d{2}.*")) }?.text?.toString()
                    val sleepNow = timerTxt != null
                    if (sleepNow && !sleepWasActive && p.getBoolean("bedtime_vol_cap", true)) {
                        val am = a.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                        val cap = (am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 0.40).toInt().coerceAtLeast(1)
                        if (am.getStreamVolume(AudioManager.STREAM_MUSIC) > cap) {
                            am.setStreamVolume(AudioManager.STREAM_MUSIC, cap, 0)
                            Toast.makeText(a, "Bedtime Cap: Volume set to 40%", Toast.LENGTH_SHORT).show()
                        }
                    }
                    sleepWasActive = sleepNow
                    h.postDelayed(this, 2000L)
                }
            }
            h.postDelayed(tick, 1200L)
        }
    }

    fun onTouch(ev: MotionEvent) {
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> { downX = ev.rawX; downY = ev.rawY; downT = System.currentTimeMillis() }
            MotionEvent.ACTION_UP -> {
                val dx = ev.rawX - downX; val dy = ev.rawY - downY
                if (tabBtns.size == 4 && System.currentTimeMillis() - downT < 450 && abs(dx) > 150 && abs(dx) > abs(dy) * 1.8f) {
                    val cur = tabBtns.indexOfFirst { (it.currentTextColor and 0xFF) < 0x80 }.let { if (it >= 0) it else activeTab }
                    val next = if (dx < 0) (cur + 1).coerceAtMost(3) else (cur - 1).coerceAtLeast(0)
                    if (next != cur) { activeTab = next; tabBtns[next].performClick() }
                }
            }
        }
    }
}
