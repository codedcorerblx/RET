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
 * checks as frequent as every 30 s, so we run independent loops here. With smart polling each
 * loop slows down while nothing changes and snaps back to the user's interval on any change.
 */
class MonitorService : Service() {
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Repo.init(this)
        val n = Notifier.serviceNotification(this)
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
        Repo.serviceRunning.value = true
        Repo.d("service", "monitor started")
        job?.cancel()
        job = Repo.scope.launch { monitor() }
        return START_STICKY
    }

    private suspend fun monitor() = coroutineScope {
        // new games
        launch {
            var idle = 0
            while (isActive) {
                val s = Repo.settings.value
                var changed = false
                if (s.notifyNewGames) changed = runCatching { Repo.checkNewGames() }.getOrDefault(false)
                idle = if (changed) 0 else idle + 1
                delay(Repo.smartDelay("games", s.gamesInterval, idle, 4))
            }
        }
        // presence (stars/admins + watched games)
        launch {
            var idle = 0
            while (isActive) {
                val s = Repo.settings.value
                var changed = false
                if (s.notifyStars || Repo.watch.value.values.any { it.second }) {
                    changed = runCatching { Repo.refreshPresence() }.getOrDefault(false)
                }
                idle = if (changed) 0 else idle + 1
                delay(Repo.smartDelay("presence", s.presenceInterval, idle, 3))
            }
        }
        // game stats (player counts for watches, ended-game detection, widget, offline cache)
        launch {
            delay(60_000)
            while (isActive) {
                runCatching { Repo.refreshGames() }
                delay(5 * 60_000L)
            }
        }
        // scheduled in-game events (one slow request per game; the Repo caches for 15 min)
        launch {
            delay(45_000)
            while (isActive) {
                runCatching { Repo.refreshEvents(batch = if (BuildConfig.LITE) 4 else 10) }
                delay(60_000)
            }
        }
        // badges earned
        launch {
            delay(30_000)
            while (isActive) {
                if (Repo.settings.value.notifyBadges && Repo.cookie() != null) runCatching { Repo.checkBadges() }
                delay(5 * 60_000L)
            }
        }
        // hot watch: fast presence polling for the few people flagged for auto-join
        launch {
            while (isActive) {
                val s = Repo.settings.value
                if (s.autoJoin && s.hotWatchSeconds >= HOT_MIN_INTERVAL) {
                    runCatching { Repo.refreshHot() }
                    delay(s.hotWatchSeconds * 1000L)
                } else {
                    Repo.hotStatus.value = if (!s.autoJoin) "off (auto-join switch is off)" else "off (pick an interval in Settings > Autopilot)"
                    delay(15_000)
                }
            }
        }
        // digest flush
        launch {
            while (isActive) {
                val m = Repo.settings.value.digestMinutes
                if (m > 0) { delay(m * 60_000L); Repo.flushDigest() } else delay(30_000)
            }
        }
    }

    override fun onDestroy() {
        job?.cancel()
        Repo.serviceRunning.value = false
        Repo.d("service", "monitor stopped")
        super.onDestroy()
    }
}
