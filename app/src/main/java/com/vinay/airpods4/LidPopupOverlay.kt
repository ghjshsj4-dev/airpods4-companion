package com.vinay.airpods4

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.widget.*

object LidPopupOverlay {
    private var activeView: View? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var dismissTask: Runnable? = null

    fun show(context: Context, state: AirPodsState) {
        mainHandler.post {
            dismiss(context)
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val hex = context.getSharedPreferences(AirPodsMonitorService.PREFS_NAME, Context.MODE_PRIVATE)
                .getString("ui_accent_hex", "#00FF66") ?: "#00FF66"
            val accent = Color.parseColor(hex)
            val stroke = Color.argb(110, Color.red(accent), Color.green(accent), Color.blue(accent))
            val btnBg = Color.argb(32, Color.red(accent), Color.green(accent), Color.blue(accent))
            val muted = Color.parseColor("#64748B")

            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(48, 40, 48, 40)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#0B1015"))
                    cornerRadius = 52f
                    setStroke(3, stroke)
                }
                translationY = 600f
                alpha = 0f
            }

            // Header with ViPods logo
            val hdr = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val logo = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(84, 84).apply { marginEnd = 20 }
                background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 20f; setStroke(2, accent) }
                addView(ImageView(context).apply { setImageResource(R.drawable.ic_launcher_foreground); setPadding(4, 4, 4, 4) })
            }
            val tCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            tCol.addView(TextView(context).apply {
                text = "ViPods"; textSize = 20f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(accent)
            })
            val charges = if (state.caseBattery >= 0) " • ~${"%.1f".format(state.caseBattery / 20.0)} charges left" else ""
            tCol.addView(TextView(context).apply {
                text = "${state.modelName}$charges"; textSize = 12f; typeface = Typeface.MONOSPACE; setTextColor(muted)
            })
            hdr.addView(logo); hdr.addView(tCol)
            card.addView(hdr)

            // Battery row
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 28; bottomMargin = 24 }
            }
            fun col(lbl: String, pct: Int, chg: Boolean) = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = 8; marginEnd = 8 }
                addView(TextView(context).apply { text = lbl; textSize = 11f; typeface = Typeface.MONOSPACE; setTextColor(muted) })
                addView(TextView(context).apply {
                    text = if (pct < 0) "--%" else if (chg) "⚡$pct%" else "$pct%"
                    textSize = 22f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(if (pct < 0) muted else accent)
                    setPadding(0, 8, 0, 8)
                })
                addView(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100; progress = pct.coerceAtLeast(0); progressTintList = ColorStateList.valueOf(accent)
                    layoutParams = LinearLayout.LayoutParams(-1, 10)
                })
            }
            row.addView(col("LEFT", state.leftBattery, state.leftCharging))
            row.addView(col("RIGHT", state.rightBattery, state.rightCharging))
            row.addView(col("CASE", state.caseBattery, state.caseCharging))
            card.addView(row)

            // Done button
            card.addView(TextView(context).apply {
                text = "DONE"; textSize = 12f; gravity = Gravity.CENTER; setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                setTextColor(accent); setPadding(0, 22, 0, 22)
                background = GradientDrawable().apply { setColor(btnBg); cornerRadius = 24f; setStroke(2, stroke) }
                setOnClickListener { animateDismiss(context) }
            })

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.BOTTOM; y = 72 }

            try {
                wm.addView(card, params)
                activeView = card
                card.animate().translationY(0f).alpha(1f).setDuration(300L).setInterpolator(DecelerateInterpolator()).start()
                dismissTask = Runnable { animateDismiss(context) }
                mainHandler.postDelayed(dismissTask!!, 6500L)
            } catch (_: Exception) {}
        }
    }

    private fun animateDismiss(context: Context) {
        val v = activeView ?: return
        dismissTask?.let { mainHandler.removeCallbacks(it) }; dismissTask = null
        v.animate().translationY(600f).alpha(0f).setDuration(220L).withEndAction { dismiss(context) }.start()
    }

    fun dismiss(context: Context) {
        dismissTask?.let { mainHandler.removeCallbacks(it) }; dismissTask = null
        val v = activeView ?: return; activeView = null
        try { (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v) } catch (_: Exception) {}
    }
}
