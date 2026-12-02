package com.rbxevents.tracker

data class Game(
    val id: Long, val name: String, val description: String, val placeId: Long,
    val playing: Long, val visits: Long, val favorites: Long, val thumb: String?
)
data class GameRef(val id: Long, val name: String, val placeId: Long)
data class Person(val id: Long, val name: String, val displayName: String, val role: String, val pinned: Boolean = false, val muted: Boolean = false)
data class EventInfo(val gameId: Long, val name: String, val placeId: Long, val jobId: String?)
data class PresenceInfo(val userId: Long, val online: Boolean, val event: EventInfo?)
data class Badge(
    val id: Long, val name: String, val description: String, val icon: String?,
    val awarded: Boolean, val awardedDate: String?, val winRate: Double
)
data class Me(val id: Long, val name: String, val displayName: String, val avatar: String?)
data class Member(val id: Long, val name: String, val displayName: String, val role: String, val avatar: String?)
data class AlertEntry(val time: Long, val title: String, val text: String)
data class AppSettings(
    val notifyNewGames: Boolean = true,
    val notifyStars: Boolean = true,
    val gamesInterval: Int = 60,
    val presenceInterval: Int = 30,
    val quietEnabled: Boolean = false,
    val quietStart: Int = 23,
    val quietEnd: Int = 7,
)

const val MIN_INTERVAL = 30
