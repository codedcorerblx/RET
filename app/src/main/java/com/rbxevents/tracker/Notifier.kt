package com.rbxevents.tracker

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

object Notifier {
    const val CH_GAMES = "new_games"
    const val CH_STARS = "stars"
    const val CH_SERVICE = "service"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CH_GAMES, "New event games", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CH_STARS, "Stars & admins in events", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CH_SERVICE, "Background monitor", NotificationManager.IMPORTANCE_MIN),
            )
        )
    }

    private fun openApp(ctx: Context) = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun joinIntent(ctx: Context, req: Int, placeId: Long, job: String?) = PendingIntent.getActivity(
        ctx, req, Intent(Intent.ACTION_VIEW, Uri.parse(joinUri(placeId, job))),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun canNotify(ctx: Context) =
        Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun post(ctx: Context, id: Int, n: Notification) {
        if (canNotify(ctx)) ctx.getSystemService(NotificationManager::class.java).notify(id, n)
    }

    fun newGame(ctx: Context, g: GameRef) {
        val n = Notification.Builder(ctx, CH_GAMES)
            .setSmallIcon(R.drawable.ic_stat_star)
            .setContentTitle("New event game!")
            .setContentText(g.name)
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(null, "Join", joinIntent(ctx, g.id.toInt(), g.placeId, null)).build())
            .build()
        post(ctx, g.id.hashCode(), n)
    }

    fun starJoined(ctx: Context, p: Person, e: EventInfo) {
        val role = if (p.role == "ADMIN") "Admin" else if (p.role == "STAR") "Star" else "Player"
        val nid = (100_000 + p.id % 100_000).toInt()
        val mute = PendingIntent.getBroadcast(
            ctx, nid + 1,
            Intent(ctx, ActionReceiver::class.java).setAction(ActionReceiver.MUTE).putExtra("id", p.id).putExtra("nid", nid),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = Notification.Builder(ctx, CH_STARS)
            .setSmallIcon(R.drawable.ic_stat_star)
            .setContentTitle("$role ${p.displayName} joined an event")
            .setContentText(e.name)
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(null, "Join", joinIntent(ctx, p.id.toInt(), e.placeId, e.jobId)).build())
            .addAction(Notification.Action.Builder(null, "Mute 1h", mute).build())
            .build()
        post(ctx, nid, n)
    }

    fun threshold(ctx: Context, g: Game) {
        val n = Notification.Builder(ctx, CH_GAMES)
            .setSmallIcon(R.drawable.ic_stat_star)
            .setContentTitle("${g.name} is getting busy")
            .setContentText("${g.playing} players right now")
            .setContentIntent(openApp(ctx)).setAutoCancel(true)
            .addAction(Notification.Action.Builder(null, "Join", joinIntent(ctx, (g.id % 90_000).toInt() + 5, g.placeId, null)).build())
            .build()
        post(ctx, (g.id % 90_000).toInt() + 9_000, n)
    }

    fun badge(ctx: Context, name: String, game: String) {
        val n = Notification.Builder(ctx, CH_GAMES)
            .setSmallIcon(R.drawable.ic_stat_star)
            .setContentTitle("Badge earned!")
            .setContentText("$name - $game")
            .setContentIntent(openApp(ctx)).setAutoCancel(true).build()
        post(ctx, name.hashCode(), n)
    }

    fun digest(ctx: Context, lines: List<String>) {
        val style = Notification.InboxStyle()
        lines.takeLast(6).forEach { style.addLine(it) }
        val n = Notification.Builder(ctx, CH_GAMES)
            .setSmallIcon(R.drawable.ic_stat_star)
            .setContentTitle("${lines.size} event updates")
            .setContentText(lines.last())
            .setStyle(style)
            .setContentIntent(openApp(ctx)).setAutoCancel(true).build()
        post(ctx, 7001, n)
    }

    fun test(ctx: Context) {
        val n = Notification.Builder(ctx, CH_STARS)
            .setSmallIcon(R.drawable.ic_stat_star)
            .setContentTitle("Test notification")
            .setContentText("If you can read this, notifications work.")
            .setContentIntent(openApp(ctx)).setAutoCancel(true).build()
        post(ctx, 7002, n)
    }

    fun overlayNotification(ctx: Context): Notification =
        Notification.Builder(ctx, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_star)
            .setContentTitle("Floating bubble is on")
            .setContentIntent(openApp(ctx))
            .setOngoing(true)
            .build()

    fun serviceNotification(ctx: Context): Notification =
        Notification.Builder(ctx, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_star)
            .setContentTitle("Event Tracker is watching for events")
            .setContentIntent(openApp(ctx))
            .setOngoing(true)
            .build()
}
