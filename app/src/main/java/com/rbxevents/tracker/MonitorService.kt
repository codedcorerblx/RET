package com.rbxevents.tracker

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service: WorkManager can't run more often than every 15 min, but the user wants
 * checks as frequent as every 30 s, so we run two independent loops here.
 */
class MonitorService : Service() {
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Repo.init(this)
        val n = Notifier.serviceNotification(this)
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
        job?.cancel()
        job = Repo.scope.launch { monitor() }
        return START_STICKY
    }

    private suspend fun monitor() = coroutineScope {
        launch {
            while (isActive) {
                val s = Repo.settings.value
                if (s.notifyNewGames) runCatching { Repo.checkNewGames() }
                delay(s.gamesInterval.coerceAtLeast(MIN_INTERVAL) * 1000L)
            }
        }
        launch {
            while (isActive) {
                val s = Repo.settings.value
                if (s.notifyStars) runCatching { Repo.refreshPresence() }
                delay(s.presenceInterval.coerceAtLeast(MIN_INTERVAL) * 1000L)
            }
        }
    }

    override fun onDestroy() {
        job?.cancel()
        super.onDestroy()
    }
}
