package com.vinay.airpods4

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*

object LidPopupOverlay {

    private var currentView: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private val dismissRunnable = Runnable { dismissInternal() }
    private var appContext: Context? = null

    fun show(context: Context, state: AirPodsState) {
        if (!Settings.canDrawOverlays(context)) return
        appContext = context.applicationContext
        handler.post {
            dismissInternal()
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

            val container = FrameLayout(context).apply {
                setPadding(36, 0, 36, 64)
            }

            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(44, 40, 44, 36)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#F21C1C26"))
                    cornerRadius = 56f
                    setStroke(2, Color.parseColor("#38FFFFFF"))
                }
                elevation = 24f
                translationY = 500f
                alpha = 0f
            }

            val title = TextView(context).apply {
                text = "Vinay's ${state.modelName}"
                textSize = 20f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
            }

            val sub = TextView(context).apply {
                text = "Connected • Ready"
                textSize = 13f
                setTextColor(Color.parseColor("#4ADE80"))
                setPadding(0, 6, 0, 28)
            }

            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                weightSum = 3f
                layoutParams = LinearLayout.LayoutParams(-1, -2)
            }
            row.addView(makeCol(context, "LEFT", state.leftBattery, state.leftCharging))
            row.addView(makeCol(context, "RIGHT", state.rightBattery, state.rightCharging))
            row.addView(makeCol(context, "CASE", state.caseBattery, state.caseCharging))

            val closeBtn = Button(context).apply {
                text = "Done"
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#33FFFFFF"))
                    cornerRadius = 40f
                }
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 28, 0, 0) }
                setOnClickListener { dismissInternal() }
            }

            card.addView(title); card.addView(sub); card.addView(row); card.addView(closeBtn)
            container.addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.BOTTOM }

            try {
                wm.addView(container, params)
                currentView = container
                card.animate().translationY(0f).alpha(1f).setDuration(320L).start()
                handler.postDelayed(dismissRunnable, 6000L)
            } catch (_: Exception) {}
        }
    }

    private fun makeCol(ctx: Context, label: String, pct: Int, chg: Boolean) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(8, 0, 8, 0) }
        addView(TextView(ctx).apply { text = label; textSize = 11f; setTextColor(Color.parseColor("#9BA1A6")) })
        addView(TextView(ctx).apply {
            text = if (pct < 0) "--" else if (chg) "⚡$pct%" else "$pct%"
            textSize = 22f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE); setPadding(0, 8, 0, 8)
        })
        addView(ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progress = pct.coerceAtLeast(0); layoutParams = LinearLayout.LayoutParams(-1, 12)
        })
    }

    private fun dismissInternal() {
        handler.removeCallbacks(dismissRunnable)
        val v = currentView ?: return
        currentView = null
        try {
            val wm = appContext?.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            wm?.removeView(v)
        } catch (_: Exception) {}
    }
}
