package com.rbxevents.tracker

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.text.format.DateUtils
import com.rbxevents.tracker.ui.ACCENTS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Floating bubble drawn over other apps. Tap = expand the "who's in an event" panel,
 * drag = move (snaps to the nearest edge), long-press = hide for an hour.
 * Built with plain Views (no Compose) because a Service has no lifecycle owner for ComposeView.
 */
class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private val main = Handler(Looper.getMainLooper())
    private var bubble: FrameLayout? = null
    private var bubbleLp: WindowManager.LayoutParams? = null
    private var bubbleSize = 0
    private var countView: TextView? = null
    private var panel: LinearLayout? = null
    private var job: Job? = null
    private var hiddenUntil = 0L
    private var closedAt = 0L   // when the panel/menu was last dismissed
    private var downAt = 0L     // when the current touch on the bubble began
    private var inRoblox = true
    private var lastScan = 0L
    private var lastCount = 0
    private var builtSize = -1

    // radial menu + panel mode
    // One transparent window holds all four buttons; they animate as plain views (no per-frame WindowManager calls).
    private class Sat(val view: FrameLayout, val tx: Int, val ty: Int, val fromX: Float, val fromY: Float, val size: Int, val id: String)
    private var menuWin: FrameLayout? = null
    private var menuOpen = false
    private val sats = mutableListOf<Sat>()
    private var satBadge: TextView? = null
    private var pieActive = false   // long-press + drag onto a button + release
    private var hover = -1
    private var panelMode = "live" // live | badges | timeline
    private var badgeView: BadgeView? = null
    private val autoClose = Runnable { closeMenu() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Repo.init(this)
        val n = Notifier.overlayNotification(this)
        if (Build.VERSION.SDK_INT >= 34) startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(2, n)
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        if (bubble == null) { // idempotent: repeated start commands just keep the existing bubble
            wm = getSystemService(WINDOW_SERVICE) as WindowManager
            buildBubble()
            job = Repo.scope.launch(Dispatchers.Main) { observe() }
        }
        Repo.overlayRunning.value = true
        Repo.d("overlay", "bubble shown")
        return START_STICKY
    }

    // ---------- helpers ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun type() = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    private fun accent() = ACCENTS[Repo.settings.value.accent.coerceIn(0, ACCENTS.lastIndex)].second.toInt()
    private fun round(color: Int, radiusDp: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radiusDp).toFloat() }

    private fun tv(text: String, sp: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text; textSize = sp; setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun pill(text: String, bg: Int, onClick: () -> Unit) = TextView(this).apply {
        this.text = text; textSize = 12f; setTextColor(Color.WHITE)
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        background = round(bg, 8)
        setPadding(dp(12), dp(6), dp(12), dp(6))
        setOnClickListener { onClick() }
    }

    private fun liveList() = Repo.people.value.mapNotNull { p -> Repo.presence.value[p.id]?.event?.let { p to it } }

    // ---------- bubble ----------

    private fun buildBubble() {
        val s = Repo.settings.value
        builtSize = s.overlaySize
        bubbleSize = dp(when (s.overlaySize) { 0 -> 44; 2 -> 68; else -> 56 })
        val dm = resources.displayMetrics
        val lp = WindowManager.LayoutParams(
            bubbleSize, bubbleSize, type(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (Repo.store.overlayLeft) 0 else dm.widthPixels - bubbleSize
            y = Repo.store.overlayY.coerceIn(0, (dm.heightPixels - bubbleSize).coerceAtLeast(0))
        }
        val root = FrameLayout(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(accent()) }
            alpha = s.overlayOpacity / 100f
            elevation = dp(6).toFloat()
        }
        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_stat_star)
            setPadding(bubbleSize / 4, bubbleSize / 4, bubbleSize / 4, bubbleSize / 4)
        }
        root.addView(icon, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val badge = TextView(this).apply {
            textSize = 10f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFFE5484D.toInt()) }
            visibility = View.GONE
        }
        root.addView(badge, FrameLayout.LayoutParams(dp(18), dp(18), Gravity.TOP or Gravity.END))
        root.setOnTouchListener(touchListener(lp))
        wm.addView(root, lp)
        bubble = root; bubbleLp = lp; countView = badge
        onCount(liveList().size)
    }

    private fun touchListener(lp: WindowManager.LayoutParams) = View.OnTouchListener { _, e ->
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                downAt = System.currentTimeMillis(); dragDownX = e.rawX; dragDownY = e.rawY; startX = lp.x; startY = lp.y
                moved = false; longPressed = false
                main.postDelayed(longPress, if (Repo.settings.value.overlayRadial) 400 else 700)
                true
            }
            MotionEvent.ACTION_MOVE -> {
                if (pieActive) { updateHover(e.rawX, e.rawY); return@OnTouchListener true }
                val dx = e.rawX - dragDownX
                val dy = e.rawY - dragDownY
                if (!moved && (abs(dx) > dp(6) || abs(dy) > dp(6))) { moved = true; main.removeCallbacks(longPress); closePanel(); closeMenu() }
                if (moved) {
                    lp.x = (startX + dx).toInt()
                    lp.y = (startY + dy).toInt()
                    bubble?.let { runCatching { wm.updateViewLayout(it, lp) } }
                }
                true
            }
            MotionEvent.ACTION_UP -> {
                main.removeCallbacks(longPress)
                if (pieActive) finishPie()
                else if (!longPressed) { if (moved) snap(lp) else onBubbleTap() }
                true
            }
            MotionEvent.ACTION_CANCEL -> { main.removeCallbacks(longPress); if (pieActive) { pieActive = false; closeMenu() }; true }
            else -> false
        }
    }

    private var dragDownX = 0f
    private var dragDownY = 0f
    private var startX = 0
    private var startY = 0
    private var moved = false
    private var longPressed = false
    private val longPress = Runnable {
        longPressed = true
        if (Repo.settings.value.overlayRadial) { // pie gesture: menu opens now, drag onto a button, release to pick
            pieActive = true
            hover = -1
            if (!menuOpen) openMenu()
            main.removeCallbacks(autoClose)
            bubble?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        } else hideFor(60)
    }

    private fun snap(lp: WindowManager.LayoutParams) {
        val dm = resources.displayMetrics
        val toLeft = lp.x + bubbleSize / 2 < dm.widthPixels / 2
        val targetX = if (toLeft) 0 else dm.widthPixels - bubbleSize
        val y = lp.y.coerceIn(0, (dm.heightPixels - bubbleSize).coerceAtLeast(0))
        ValueAnimator.ofInt(lp.x, targetX).apply {
            duration = 180
            addUpdateListener {
                lp.x = it.animatedValue as Int
                lp.y = y
                bubble?.let { b -> runCatching { wm.updateViewLayout(b, lp) } }
            }
        }.start()
        Repo.store.overlayLeft = toLeft
        Repo.store.overlayY = y
    }

    private fun hideFor(minutes: Int) {
        hiddenUntil = System.currentTimeMillis() + minutes * 60_000L
        closePanel()
        closeMenu()
        bubble?.visibility = View.GONE
        Toast.makeText(this, "Bubble hidden for $minutes min", Toast.LENGTH_SHORT).show()
        Repo.d("overlay", "hidden for $minutes min")
    }

    private fun onCount(n: Int) {
        countView?.apply { text = n.toString(); visibility = if (n > 0) View.VISIBLE else View.GONE }
        satBadge?.apply { text = n.toString(); visibility = if (n > 0) View.VISIBLE else View.GONE }
        if (n > lastCount) { // pulse when someone new joins an event
            bubble?.animate()?.scaleX(1.3f)?.scaleY(1.3f)?.setDuration(150)?.withEndAction {
                bubble?.animate()?.scaleX(1f)?.scaleY(1f)?.setDuration(150)?.start()
            }?.start()
        }
        lastCount = n
    }

    // ---------- panel ----------

    private fun togglePanel() {
        if (panel != null) closePanel()
        else if (System.currentTimeMillis() - closedAt > 300) openPanel() // ignore the tap that just dismissed it
    }

    private fun openPanel() {
        val blp = bubbleLp ?: return
        val dm = resources.displayMetrics
        val width = dp(290)
        val ll = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(0xFF232527.toInt()); cornerRadius = dp(16).toFloat(); setStroke(dp(1), 0xFF3A3D40.toInt())
            }
            elevation = dp(10).toFloat()
            setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_OUTSIDE) { closePanel(); true } else false }
        }
        val onLeft = blp.x + bubbleSize / 2 < dm.widthPixels / 2
        val lp = WindowManager.LayoutParams(
            width, ViewGroup.LayoutParams.WRAP_CONTENT, type(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (onLeft) blp.x + bubbleSize + dp(8) else blp.x - width - dp(8)
            y = blp.y.coerceIn(dp(24), (dm.heightPixels - dp(380)).coerceAtLeast(dp(24)))
        }
        wm.addView(ll, lp)
        panel = ll
        rebuildPanel()
    }

    private fun closePanel() {
        panel?.let { runCatching { wm.removeView(it) } }
        if (panel != null) closedAt = System.currentTimeMillis()
        panel = null
    }

    private fun rebuildPanel() {
        val p = panel ?: return
        p.removeAllViews()
        val white = Color.WHITE
        val grey = 0xFFBDBEBE.toInt()

        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        head.addView(tv(when (panelMode) { "badges" -> "Badges"; "timeline" -> "Recent events"; else -> "Event Tracker" }, 15f, white, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(tv("✕", 16f, grey).apply { setOnClickListener { closePanel() }; setPadding(dp(8), 0, 0, 0) })
        p.addView(head)
        if (panelMode == "badges") { badgesBody(p, white, grey); addFooter(p); return }
        if (panelMode == "timeline") { timelineBody(p, white, grey); addFooter(p); return }

        val live = liveList()
        if (live.isEmpty()) {
            p.addView(tv(if (Repo.me.value == null) "Log in to see who's in an event" else "No stars or admins in events", 13f, grey).apply { setPadding(0, dp(10), 0, dp(4)) })
        } else {
            live.take(6).forEach { (person, ev) ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, 0) }
                val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                col.addView(tv(person.displayName, 14f, white, true))
                col.addView(tv(ev.name, 12f, 0xFF00B06F.toInt()).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
                row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(pill("Join", 0xFF00B06F.toInt()) { joinGame(this, ev.placeId, ev.jobId); closePanel() })
                p.addView(row)
            }
        }

        Repo.games.value.maxByOrNull { it.created }?.let { g ->
            p.addView(View(this).apply { setBackgroundColor(0xFF3A3D40.toInt()) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { topMargin = dp(10) })
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, 0) }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(tv("Newest game", 11f, grey))
            col.addView(tv(g.name, 13f, white, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(pill("Play", accent()) { joinGame(this, g.placeId); closePanel() })
            p.addView(row)
        }

        addFooter(p)
    }

    private fun addFooter(p: LinearLayout) {
        val foot = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(12), 0, 0) }
        foot.addView(pill("Open app", 0xFF3A3D40.toInt()) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); closePanel()
        })
        foot.addView(pill("Hide 1h", 0xFF3A3D40.toInt()) { hideFor(60) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(8) })
        foot.addView(pill("Turn off", 0xFF5A2A2E.toInt()) { Repo.updateSettings(Repo.settings.value.copy(overlayEnabled = false)) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(8) })
        p.addView(foot)
    }

    // ---------- radial menu ----------

    private fun onBubbleTap() {
        if (panel != null) { closePanel(); return }
        // Touching the bubble also counts as an "outside" touch for the menu/panel, which closes it on touch-down.
        // If it was dismissed by this very touch, the tap was the close - don't reopen it on touch-up.
        if (closedAt >= downAt - 150) return
        if (!Repo.settings.value.overlayRadial) { panelMode = "live"; openPanel(); return }
        if (menuOpen) closeMenu() else openMenu()
    }

    private fun openMenu() {
        val blp = bubbleLp ?: return
        val dm = resources.displayMetrics
        val satSize = (bubbleSize * 0.72f).toInt().coerceAtLeast(dp(34))
        val radius = bubbleSize / 2 + satSize / 2 + dp(10)
        val cx = blp.x + bubbleSize / 2
        val cy = blp.y + bubbleSize / 2
        val onLeft = cx < dm.widthPixels / 2
        // Fan away from the edge we're docked to; tilt the arc when we're near the top/bottom.
        val tilt = when { cy < radius + satSize -> 40.0; cy > dm.heightPixels - radius - satSize -> -40.0; else -> 0.0 }
        val slots = parseSlots(Repo.settings.value.overlaySlots).map { id -> OVERLAY_ACTIONS.firstOrNull { it.id == id } ?: OVERLAY_ACTIONS[0] }
        closePanel()

        // final screen position of every button
        val targets = listOf(-67.5, -22.5, 22.5, 67.5).map { deg ->
            val a = Math.toRadians(deg + tilt)
            val tx = (cx + (radius * cos(a)).toInt() * (if (onLeft) 1 else -1) - satSize / 2).coerceIn(0, dm.widthPixels - satSize)
            val ty = (cy + (radius * sin(a)).toInt() - satSize / 2).coerceIn(0, dm.heightPixels - satSize)
            tx to ty
        }
        // the window only needs to cover the bubble + buttons
        val pad = dp(6)
        val minX = (minOf(blp.x, targets.minOf { it.first }) - pad).coerceAtLeast(0)
        val minY = (minOf(blp.y, targets.minOf { it.second }) - pad).coerceAtLeast(0)
        val maxX = (maxOf(blp.x + bubbleSize, targets.maxOf { it.first + satSize }) + pad).coerceAtMost(dm.widthPixels)
        val maxY = (maxOf(blp.y + bubbleSize, targets.maxOf { it.second + satSize }) + pad).coerceAtMost(dm.heightPixels)

        val box = FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
        // A touch outside the box, or on empty space inside it (which includes the bubble itself), folds the menu away.
        box.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_OUTSIDE || e.action == MotionEvent.ACTION_DOWN) { closeMenu(); true } else false
        }
        targets.forEachIndexed { i, (tx, ty) ->
            val v = FrameLayout(this).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF2F3133.toInt()); setStroke(dp(2), accent()) }
                elevation = dp(6).toFloat()
                contentDescription = slots[i].label
                setOnClickListener { onSat(i) }
            }
            v.addView(TextView(this).apply { text = slots[i].glyph; textSize = if (satSize < dp(40)) 14f else 18f; gravity = Gravity.CENTER; setTextColor(Color.WHITE) },
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            if (slots[i].id == "live") {
                val b = TextView(this).apply {
                    textSize = 9f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFFE5484D.toInt()) }
                    val n = liveList().size; text = n.toString(); visibility = if (n > 0) View.VISIBLE else View.GONE
                }
                v.addView(b, FrameLayout.LayoutParams(dp(16), dp(16), Gravity.TOP or Gravity.END))
                satBadge = b
            }
            // start hidden on top of the bubble; the animation slides each button out to its slot
            val fromX = (cx - satSize / 2 - tx).toFloat()
            val fromY = (cy - satSize / 2 - ty).toFloat()
            v.translationX = fromX; v.translationY = fromY
            v.alpha = 0f; v.scaleX = 0.4f; v.scaleY = 0.4f
            box.addView(v, FrameLayout.LayoutParams(satSize, satSize).apply { leftMargin = tx - minX; topMargin = ty - minY })
            sats.add(Sat(v, tx, ty, fromX, fromY, satSize, slots[i].id))
        }
        val lp = WindowManager.LayoutParams(
            maxX - minX, maxY - minY, type(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = minX; y = minY }
        wm.addView(box, lp)
        menuWin = box
        menuOpen = true
        styleMute()
        bubble?.animate()?.rotation(36f)?.setDuration(180)?.start()
        sats.forEachIndexed { i, sat ->
            sat.view.animate().translationX(0f).translationY(0f).alpha(1f).scaleX(1f).scaleY(1f)
                .setStartDelay(i * 30L).setDuration(220).setInterpolator(OvershootInterpolator(1.2f)).start()
        }
        main.removeCallbacks(autoClose)
        main.postDelayed(autoClose, 6000)
    }

    private fun closeMenu(animate: Boolean = true) {
        if (!menuOpen) return
        menuOpen = false
        closedAt = System.currentTimeMillis()
        main.removeCallbacks(autoClose)
        val win = menuWin
        val list = sats.toList()
        sats.clear()
        satBadge = null
        menuWin = null
        pieActive = false
        bubble?.animate()?.rotation(0f)?.setDuration(150)?.start()
        if (win == null) return
        if (!animate) { runCatching { wm.removeView(win) }; return }
        list.forEach { s ->
            s.view.animate().cancel()
            s.view.animate().translationX(s.fromX).translationY(s.fromY).alpha(0f).scaleX(0.4f).scaleY(0.4f)
                .setStartDelay(0).setDuration(130).setInterpolator(AccelerateInterpolator()).start()
        }
        main.postDelayed({ runCatching { wm.removeView(win) } }, 170)
    }

    private fun styleMute() {
        val s = sats.firstOrNull { it.id == "mute" } ?: return
        (s.view.background as? GradientDrawable)?.setColor(if (Repo.muteAllActive()) 0xFF8A2A31.toInt() else 0xFF2F3133.toInt())
    }

    private fun onSat(i: Int) {
        main.removeCallbacks(autoClose)
        main.postDelayed(autoClose, 6000)
        sats.getOrNull(i)?.let { runAction(it.id) }
    }

    private fun updateHover(x: Float, y: Float) {
        val m = dp(10)
        val idx = sats.indexOfFirst { x >= it.tx - m && x <= it.tx + it.size + m && y >= it.ty - m && y <= it.ty + it.size + m }
        if (idx == hover) return
        sats.forEachIndexed { i, s ->
            val on = i == idx
            s.view.animate().scaleX(if (on) 1.3f else 1f).scaleY(if (on) 1.3f else 1f).setDuration(90).start()
            (s.view.background as? GradientDrawable)?.setStroke(dp(if (on) 3 else 2), if (on) Color.WHITE else accent())
        }
        if (idx >= 0) bubble?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        hover = idx
    }

    private fun finishPie() {
        val h = hover
        pieActive = false
        hover = -1
        val id = sats.getOrNull(h)?.id
        if (id != null) runAction(id)
        closeMenu()
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    private fun share(text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun runAction(id: String) {
        val newest = Repo.games.value.maxByOrNull { it.created }
        when (id) {
            "join_star" -> {
                // the star who joined an event most recently (falls back to whoever is live)
                val best = liveList().maxByOrNull { (p, _) -> Repo.history.value.lastOrNull { it.userId == p.id && it.kind == "event" }?.t ?: 0L }
                if (best == null) toast("No stars or admins in events right now")
                else { joinGame(this, best.second.placeId, best.second.jobId); closeMenu() }
            }
            "live" -> { closeMenu(); panelMode = "live"; openPanel() }
            "badges" -> { closeMenu(); panelMode = "badges"; openPanel(); loadBadges() }
            "timeline" -> { closeMenu(); panelMode = "timeline"; openPanel() }
            "mute" -> {
                val on = Repo.toggleMuteAll(60)
                toast(if (on) "All alerts muted for 1 hour" else "Alerts unmuted")
                styleMute()
            }
            "play_newest" -> if (newest == null) toast("No games loaded yet") else { joinGame(this, newest.placeId); closeMenu() }
            "share_newest" -> if (newest == null) toast("No games loaded yet") else {
                closeMenu(); share("${newest.name} https://www.roblox.com/games/${newest.placeId}")
            }
            "refresh" -> {
                toast("Refreshing…")
                Repo.scope.launch { Repo.refreshGames(); Repo.refreshPresence(force = true) }
                closeMenu()
            }
            "next_up" -> {
                val pick = Repo.picks().firstOrNull()
                if (pick == null) toast("Nothing to suggest yet")
                else { toast("Next up: ${pick.game.name}"); joinGame(this, pick.joinPlaceId, pick.joinJobId); closeMenu() }
            }
            "autojoin" -> {
                val on = !Repo.settings.value.autoJoin
                Repo.updateSettings(Repo.settings.value.copy(autoJoin = on))
                toast("Auto-join ${if (on) "ON" else "OFF"}")
            }
            "open_app" -> { closeMenu(); startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            "hide" -> hideFor(60)
        }
    }

    // ---------- badge checklist panel ----------

    /** The game you're in right now (from your own presence); falls back to the newest event game. */
    private fun loadBadges() {
        val me = Repo.me.value
        if (me == null) { badgeView = null; rebuildPanel(); return }
        val mine = Repo.presence.value[me.id]?.event
        val target: Triple<Long, String, String>? = if (mine != null) Triple(mine.gameId, mine.name, "")
        else Repo.games.value.maxByOrNull { it.created }?.let { Triple(it.id, it.name, "  (not in an event - showing newest)") }
        if (target == null) { badgeView = null; rebuildPanel(); return }
        val base = BadgeView(target.first, target.second, target.third, null, null)
        badgeView = base
        rebuildPanel()
        Repo.scope.launch(Dispatchers.Main) {
            badgeView = try { base.copy(list = Api.badges(target.first, me.id)) } catch (e: Exception) { base.copy(error = e.message ?: "failed") }
            if (panel != null && panelMode == "badges") rebuildPanel()
        }
    }

    private fun timelineBody(p: LinearLayout, white: Int, grey: Int) {
        val items = Repo.alerts.value.take(8)
        if (items.isEmpty()) p.addView(tv("Nothing yet - events will show up here", 13f, grey).apply { setPadding(0, dp(10), 0, dp(4)) })
        items.forEach { a ->
            val icon = when (a.kind) { "game" -> "🎮"; "star" -> "⭐"; "badge" -> "🏆"; else -> "•" }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, 0) }
            col.addView(tv("$icon ${a.title}", 13f, white, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            val ago = DateUtils.getRelativeTimeSpanString(a.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
            col.addView(tv("${a.text} · $ago", 11f, grey).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            p.addView(col)
        }
    }

    private fun badgesBody(p: LinearLayout, white: Int, grey: Int) {
        val bv = badgeView
        val pad = { t: TextView -> t.apply { setPadding(0, dp(10), 0, dp(4)) } }
        when {
            Repo.me.value == null -> p.addView(pad(tv("Log in to see your badges", 13f, grey)))
            bv == null -> p.addView(pad(tv("No event game found yet", 13f, grey)))
            bv.error != null -> p.addView(pad(tv("Couldn't load badges: ${bv.error}", 12f, 0xFFE5484D.toInt())))
            bv.list == null -> {
                p.addView(pad(tv("${bv.gameName}${bv.note}", 12f, grey)))
                p.addView(tv("Loading…", 13f, white))
            }
            else -> {
                val done = bv.list.count { it.awarded }
                p.addView(pad(tv("${bv.gameName}${bv.note}", 12f, grey)))
                p.addView(tv("$done / ${bv.list.size} earned", 14f, white, true))
                val wish = Repo.wishlist.value
                val remaining = bv.list.filter { !it.awarded }.sortedByDescending { it.id in wish }
                if (remaining.isEmpty()) p.addView(tv("All badges earned!", 13f, 0xFF00B06F.toInt()).apply { setPadding(0, dp(8), 0, 0) })
                remaining.take(8).forEach { b ->
                    p.addView(tv((if (b.id in wish) "★ " else "☐ ") + b.name, 13f, white).apply {
                        maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
                        setPadding(0, dp(7), 0, 0)
                        setOnClickListener { openUrl(this@OverlayService, "https://www.roblox.com/badges/${b.id}") }
                    })
                }
                if (remaining.size > 8) p.addView(tv("+${remaining.size - 8} more in the badge hub", 11f, grey).apply { setPadding(0, dp(6), 0, 0) })
            }
        }
    }

    // ---------- observation / visibility ----------

    private suspend fun observe() = coroutineScope {
        launch {
            combine(Repo.presence, Repo.people, Repo.games) { _, _, _ -> liveList().size }.collect { n ->
                onCount(n)
                if (panel != null) rebuildPanel()
            }
        }
        launch {
            Repo.settings.collect { s ->
                if (!s.overlayEnabled) { stopSelf(); return@collect }
                bubble?.alpha = s.overlayOpacity / 100f
                if (s.overlaySize != builtSize) { removeViews(); buildBubble() }
            }
        }
        launch { while (isActive) { tickVisibility(); delay(2000) } }
    }

    private suspend fun tickVisibility() {
        val s = Repo.settings.value
        val usage = hasUsageAccess(this)
        if (s.overlayOnlyRoblox && usage) withContext(Dispatchers.Default) { scanForeground() }
        val visible = System.currentTimeMillis() >= hiddenUntil && (!s.overlayOnlyRoblox || !usage || inRoblox)
        bubble?.visibility = if (visible) View.VISIBLE else View.GONE
        if (!visible) { closePanel(); closeMenu() }
        styleMute()
    }

    /** Tracks the foreground app from usage events (ignores the system shade so pulling it down doesn't hide the bubble). */
    @Suppress("DEPRECATION")
    private fun scanForeground() {
        val um = getSystemService(UsageStatsManager::class.java) ?: return
        val now = System.currentTimeMillis()
        val from = if (lastScan == 0L) now - 3_600_000L else lastScan - 1000
        val events = um.queryEvents(from, now)
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND && e.packageName != "com.android.systemui") {
                inRoblox = e.packageName.startsWith("com.roblox.client")
            }
        }
        lastScan = now
    }

    private fun removeViews() {
        closeMenu(animate = false)
        closePanel()
        bubble?.let { runCatching { wm.removeView(it) } }
        bubble = null
    }

    override fun onDestroy() {
        job?.cancel()
        main.removeCallbacks(longPress)
        removeViews()
        Repo.overlayRunning.value = false
        Repo.d("overlay", "bubble removed")
        super.onDestroy()
    }
}

private data class BadgeView(val gameId: Long, val gameName: String, val note: String, val list: List<Badge>?, val error: String?)
