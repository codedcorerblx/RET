package com.rbxevents.tracker

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Shows "Joining <who> in 3… [Cancel]" over whatever is on screen, then launches Roblox.
 * The "Display over other apps" permission is also what lets us start Roblox from the background.
 */
object AutoJoin {
    private val main = Handler(Looper.getMainLooper())
    private var view: View? = null
    private var wm: WindowManager? = null
    private var tick: Runnable? = null

    fun request(ctx: Context, label: String, placeId: Long, jobId: String?, seconds: Int) {
        main.post { show(ctx.applicationContext, label, placeId, jobId, seconds.coerceIn(1, 10)) }
    }

    private fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    private fun show(ctx: Context, label: String, placeId: Long, jobId: String?, seconds: Int) {
        dismiss()
        val w = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        wm = w
        val title = TextView(ctx).apply { textSize = 15f; setTextColor(Color.WHITE); setTypeface(typeface, Typeface.BOLD) }
        val sub = TextView(ctx).apply { text = label; textSize = 12f; setTextColor(0xFFBDBEBE.toInt()); maxLines = 2 }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; addView(title); addView(sub) }
        val cancel = TextView(ctx).apply {
            text = "Cancel"; textSize = 13f; setTextColor(Color.WHITE); setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply { setColor(0xFFE5484D.toInt()); cornerRadius = dp(ctx, 10).toFloat() }
            setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10))
            setOnClickListener { dismiss(); Repo.d("autojoin", "cancelled: $label") }
        }
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 12), dp(ctx, 12))
            background = GradientDrawable().apply {
                setColor(0xFF232527.toInt()); cornerRadius = dp(ctx, 16).toFloat(); setStroke(dp(ctx, 2), 0xFF00B06F.toInt())
            }
            elevation = dp(ctx, 10).toFloat()
            addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(cancel)
        }
        val lp = WindowManager.LayoutParams(
            dp(ctx, 320), ViewGroup.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = dp(ctx, 56) }
        w.addView(row, lp)
        view = row
        var left = seconds
        title.text = "Joining in $left…"
        val r = object : Runnable {
            override fun run() {
                left--
                if (left <= 0) {
                    joinGame(ctx, placeId, jobId)
                    Repo.d("autojoin", "launched Roblox: $label")
                    dismiss()
                } else {
                    title.text = "Joining in $left…"
                    main.postDelayed(this, 1000)
                }
            }
        }
        tick = r
        main.postDelayed(r, 1000)
    }

    private fun dismiss() {
        tick?.let { main.removeCallbacks(it) }
        tick = null
        view?.let { v -> runCatching { wm?.removeView(v) } }
        view = null
    }
}
