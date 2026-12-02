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
        val role = if (p.role == "ADMIN") "Admin" else if (p.role == "STAR") "Star" else "User"
        val n = Notification.Builder(ctx, CH_STARS)
            .setSmallIcon(R.drawable.ic_stat_star)
            .setContentTitle("$role ${p.displayName} joined an event")
            .setContentText(e.name)
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(null, "Join", joinIntent(ctx, p.id.toInt(), e.placeId, e.jobId)).build())
            .build()
        post(ctx, (100_000 + p.id % 100_000).toInt(), n)
    }

    fun serviceNotification(ctx: Context): Notification =
        Notification.Builder(ctx, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_star)
            .setContentTitle("Event Tracker is watching for events")
            .setContentIntent(openApp(ctx))
            .setOngoing(true)
            .build()
}
