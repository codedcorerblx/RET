package com.rbxevents.tracker

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Handles notification buttons that don't need the UI (e.g. "Mute 1h"). */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Repo.init(ctx)
        if (intent.action == MUTE) {
            Repo.tempMute(intent.getLongExtra("id", 0), 60)
            ctx.getSystemService(NotificationManager::class.java).cancel(intent.getIntExtra("nid", 0))
        }
    }

    companion object { const val MUTE = "com.rbxevents.tracker.MUTE_1H" }
}
