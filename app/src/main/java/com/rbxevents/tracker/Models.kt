package com.rbxevents.tracker

data class Game(
    val id: Long, val name: String, val description: String, val placeId: Long,
    val playing: Long, val visits: Long, val favorites: Long, val thumb: String?, val created: String = "",
    val source: String = "event" // "event" = official event group, "live" = Live on Roblox group
)
data class GameRef(val id: Long, val name: String, val placeId: Long)
data class Person(
    val id: Long, val name: String, val displayName: String, val role: String,
    val pinned: Boolean = false, val muted: Boolean = false, val autoJoin: Boolean = false
)
data class EventInfo(val gameId: Long, val name: String, val placeId: Long, val jobId: String?)
data class PresenceInfo(val userId: Long, val online: Boolean, val event: EventInfo?)
data class Badge(
    val id: Long, val name: String, val description: String, val icon: String?,
    val awarded: Boolean, val awardedDate: String?, val winRate: Double
)
data class RecentBadge(val id: Long, val name: String, val universeId: Long, val universeName: String)
data class Me(val id: Long, val name: String, val displayName: String, val avatar: String?)
data class Member(val id: Long, val name: String, val displayName: String, val role: String, val avatar: String?)
data class AlertEntry(val time: Long, val title: String, val text: String, val kind: String = "info") // kind: game | star | badge | info
data class UpdateInfo(val code: Int, val name: String, val apkUrl: String?, val pageUrl: String)
data class HistEntry(val userId: Long, val t: Long, val kind: String, val text: String) // kind: online | event
data class HubEntry(val gameId: Long, val badge: Badge)
data class HubState(val loading: Boolean = false, val entries: List<HubEntry> = emptyList(), val at: Long = 0, val error: String? = null)
data class LogLine(val t: Long, val tag: String, val msg: String)

data class AppSettings(
    val notifyNewGames: Boolean = true,
    val notifyStars: Boolean = true,
    val gamesInterval: Int = if (BuildConfig.LITE) 120 else 60,
    val presenceInterval: Int = if (BuildConfig.LITE) 60 else 30,
    val quietEnabled: Boolean = false,
    val quietStart: Int = 23,
    val quietEnd: Int = 7,
    val notifyBadges: Boolean = true,
    val digestMinutes: Int = 0,      // 0 = send immediately
    val smartPolling: Boolean = true,
    val themeMode: Int = 0,          // 0 dark, 1 light, 2 system
    val accent: Int = 0,
    val overlayEnabled: Boolean = false,
    val overlaySize: Int = 1,        // 0 small, 1 medium, 2 large
    val overlayOpacity: Int = 90,    // percent
    val overlayOnlyRoblox: Boolean = false,
    val loadImages: Boolean = !BuildConfig.LITE,   // Lite only: images are off until you opt in
    val updateChannel: Int = 0,                    // 0 stable, 1 beta
    // Autopilot
    val autoJoin: Boolean = false,           // master switch
    val autoJoinDelay: Int = 3,              // countdown seconds (cancellable)
    val autoJoinCooldownMin: Int = 5,
    val autoJoinNewGames: Boolean = false,   // also auto-play brand-new event games
    val autoJoinSkipIfBusy: Boolean = true,  // don't yank me out of an event I'm already in
    val hotWatchSeconds: Int = 0,            // 0 = off; else poll auto-join people this often (>= 10)
    val overlaySlots: String = DEFAULT_SLOTS,
    val overlayRadial: Boolean = true,   // tap opens the 4-button radial menu (off = straight to the panel)
)

/** Hard floor for any polling interval. Below RECOMMENDED_INTERVAL the UI shows a yellow warning. */
const val MIN_INTERVAL = 5
const val RECOMMENDED_INTERVAL = 30
/** Hot watch keeps its own, stricter floor. */
const val HOT_MIN_INTERVAL = 1
const val ENDED_BELOW_PLAYERS = 1000
const val NEW_GAME_GRACE_MS = 2L * 3600 * 1000

/** A scheduled in-game event from Roblox's virtual-events API. */
data class GameEvent(
    val id: String, val gameId: Long, val title: String, val desc: String,
    val startMs: Long, val endMs: Long, val host: String,
    val subtitle: String = "", val category: String = "", val thumb: String? = null
) {
    /** 0 = live now, 1 = upcoming, 2 = ended */
    fun state(now: Long = System.currentTimeMillis()) = when { now < startMs -> 1; now > endMs -> 2; else -> 0 }
}

/** "5m", "3h", "2d" for a positive millisecond span. */
fun spanLabel(ms: Long): String {
    val m = ms / 60_000
    return when { m < 1 -> "<1m"; m < 60 -> "${m}m"; m < 48 * 60 -> "${m / 60}h"; else -> "${m / 1440}d" }
}

/** Update announcements ("newContent") run for days or weeks, so they're labelled differently from timed events. */
fun GameEvent.isUpdate() = category == "newContent"

fun GameEvent.kindLabel(): String = when (category) {
    "" -> ""
    "newContent" -> "UPDATE"
    else -> category.replace(Regex("([a-z])([A-Z])"), "$1 $2").uppercase()
}
