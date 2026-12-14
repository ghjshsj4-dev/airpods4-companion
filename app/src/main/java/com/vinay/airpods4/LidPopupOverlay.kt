package com.vinay.airpods4

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.view.*
import android.view.animation.OvershootInterpolator
import android.widget.*

object LidPopupOverlay {
    private var activeView: View? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var dismissTask: Runnable? = null

    fun show(context: Context, state: AirPodsState) {
        mainHandler.post {
            dismiss(context)
            val prefs = context.getSharedPreferences(AirPodsMonitorService.PREFS_NAME, Context.MODE_PRIVATE)
            val style = prefs.getString("popup_style", "3D_CARD") ?: "3D_CARD"
            val nick = prefs.getString("device_nickname", "ViPods")?.ifBlank { "ViPods" } ?: "ViPods"
            val durMs = prefs.getLong("popup_duration_ms", 6500L)
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

            val view = if (style == "DYNAMIC_ISLAND") buildIsland(context, state, nick) else buildCard(context, state, nick, style == "3D_CARD")
            val isTop = style == "DYNAMIC_ISLAND"
            val params = WindowManager.LayoutParams(
                if (isTop) WindowManager.LayoutParams.WRAP_CONTENT else WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = if (isTop) (Gravity.TOP or Gravity.CENTER_HORIZONTAL) else Gravity.BOTTOM
                y = if (isTop) 44 else 72
            }

            try {
                wm.addView(view, params)
                activeView = view
                if (isTop) {
                    view.scaleX = 0.5f; view.scaleY = 0.5f; view.alpha = 0f
                    view.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(320L).setInterpolator(OvershootInterpolator(1.2f)).start()
                } else {
                    view.translationY = 650f; view.alpha = 0f
                    view.animate().translationY(0f).alpha(1f).setDuration(380L).setInterpolator(OvershootInterpolator(1.05f)).start()
                }
                dismissTask = Runnable { animateDismiss(context, isTop) }
                if (durMs > 0L) mainHandler.postDelayed(dismissTask!!, durMs)
            } catch (_: Exception) {}
        }
    }

    private fun buildIsland(context: Context, s: AirPodsState, nick: String): View {
        val white = Color.parseColor("#F8FAFC")
        val f = { p: Int -> if (p < 0) "--" else "$p%" }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(36, 22, 36, 22)
            background = GradientDrawable().apply { setColor(Color.BLACK); cornerRadius = 80f; setStroke(2, Color.parseColor("#303440")) }
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_launcher_foreground); layoutParams = LinearLayout.LayoutParams(52, 52).apply { marginEnd = 16 } })
            addView(TextView(context).apply {
                text = "$nick  •  L ${f(s.leftBattery)}  R ${f(s.rightBattery)}  C ${f(s.caseBattery)}"
                textSize = 13f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(white)
            })
            setOnClickListener { animateDismiss(context, true) }
        }
    }

    private fun buildCard(context: Context, s: AirPodsState, nick: String, show3d: Boolean): View {
        val white = Color.parseColor("#F8FAFC"); val stroke = Color.parseColor("#2A2C35"); val muted = Color.parseColor("#7A8091")
        var startY = 0f
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; setPadding(46, 36, 46, 36)
            background = GradientDrawable().apply { setColor(Color.parseColor("#0D0E12")); cornerRadius = 56f; setStroke(3, stroke) }
            setOnTouchListener { v, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { startY = e.rawY; true }
                    MotionEvent.ACTION_MOVE -> { val dy = (e.rawY - startY).coerceAtLeast(0f); v.translationY = dy; true }
                    MotionEvent.ACTION_UP -> { if (v.translationY > 120f) animateDismiss(context, false) else v.animate().translationY(0f).setDuration(180L).start(); true }
                    else -> false
                }
            }

            // Drag handle pill
            addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(96, 10).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = 20 }
                background = GradientDrawable().apply { setColor(Color.parseColor("#3A3D4A")); cornerRadius = 10f }
            })

            val hdr = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            hdr.addView(TextView(context).apply { text = nick; textSize = 20f; setTypeface(Typeface.SANS_SERIF, Typeface.BOLD); setTextColor(white); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            val chg = if (s.caseBattery >= 0) "~${"%.1f".format(s.caseBattery / 20.0)} charges left" else s.modelName
            hdr.addView(TextView(context).apply { text = chg; textSize = 11f; typeface = Typeface.MONOSPACE; setTextColor(muted) })
            addView(hdr)

            if (show3d) addView(AnimatedCaseHeroView(context).apply { layoutParams = LinearLayout.LayoutParams(-1, 240).apply { topMargin = 8 } })

            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 16; bottomMargin = 20 } }
            fun col(lbl: String, iconRes: Int, pct: Int, c: Boolean) = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = 8; marginEnd = 8 }
                addView(ImageView(context).apply { setImageResource(iconRes); layoutParams = LinearLayout.LayoutParams(48, 48) })
                addView(TextView(context).apply { text = lbl; textSize = 10f; setTextColor(muted); setPadding(0, 4, 0, 2) })
                addView(TextView(context).apply {
                    text = if (pct < 0) "--%" else if (c) "⚡$pct%" else "$pct%"
                    textSize = 19f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(if (pct < 0) muted else white)
                })
                addView(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100; progress = pct.coerceAtLeast(0); progressTintList = ColorStateList.valueOf(white)
                    layoutParams = LinearLayout.LayoutParams(-1, 8).apply { topMargin = 6 }
                })
            }
            row.addView(col("LEFT", R.drawable.ic_pod_left, s.leftBattery, s.leftCharging))
            row.addView(col("RIGHT", R.drawable.ic_pod_right, s.rightBattery, s.rightCharging))
            row.addView(col("CASE", R.drawable.ic_pod_case, s.caseBattery, s.caseCharging))
            addView(row)

            addView(TextView(context).apply {
                text = "Done"; textSize = 13f; gravity = Gravity.CENTER; setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                setTextColor(Color.BLACK); setPadding(0, 22, 0, 22)
                background = GradientDrawable().apply { setColor(white); cornerRadius = 26f }
                setOnClickListener { animateDismiss(context, false) }
            })
        }
    }

    private fun animateDismiss(context: Context, isTop: Boolean) {
        val v = activeView ?: return
        dismissTask?.let { mainHandler.removeCallbacks(it) }; dismissTask = null
        val anim = if (isTop) v.animate().scaleX(0.5f).scaleY(0.5f).alpha(0f) else v.animate().translationY(650f).alpha(0f)
        anim.setDuration(220L).withEndAction { dismiss(context) }.start()
    }

    fun dismiss(context: Context) {
        dismissTask?.let { mainHandler.removeCallbacks(it) }; dismissTask = null
        val v = activeView ?: return; activeView = null
        try { (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v) } catch (_: Exception) {}
    }
}
