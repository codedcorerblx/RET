package com.rbxevents.tracker

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick Settings tile: one tap turns all background alerts on/off. */
class MonitorTile : TileService() {
    override fun onStartListening() = refresh()

    override fun onClick() {
        Repo.init(this)
        val s = Repo.settings.value
        val on = s.notifyNewGames || s.notifyStars
        Repo.updateSettings(s.copy(notifyNewGames = !on, notifyStars = !on))
        refresh()
    }

    private fun refresh() {
        Repo.init(this)
        val s = Repo.settings.value
        qsTile?.apply {
            state = if (s.notifyNewGames || s.notifyStars) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "Event alerts"
            updateTile()
        }
    }
}
