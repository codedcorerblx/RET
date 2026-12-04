package com.rbxevents.tracker

/** Everything a radial-menu button can do. The user picks 4 of these in Settings. */
data class OverlayAction(val id: String, val glyph: String, val label: String)

val OVERLAY_ACTIONS = listOf(
    OverlayAction("join_star", "▶", "Join latest star"),
    OverlayAction("live", "👥", "Live now (panel)"),
    OverlayAction("badges", "🏆", "Badge checklist"),
    OverlayAction("mute", "🔕", "Mute alerts 1h"),
    OverlayAction("play_newest", "🎮", "Play newest game"),
    OverlayAction("timeline", "🕘", "Recent events"),
    OverlayAction("share_newest", "📤", "Share newest game"),
    OverlayAction("refresh", "🔄", "Refresh now"),
    OverlayAction("next_up", "🧭", "Join next up"),
    OverlayAction("autojoin", "⚡", "Toggle auto-join"),
    OverlayAction("open_app", "📱", "Open the app"),
    OverlayAction("hide", "🙈", "Hide bubble 1h"),
)

const val DEFAULT_SLOTS = "join_star,live,badges,mute"

/** Always returns exactly 4 valid action ids. */
fun parseSlots(s: String): List<String> {
    val valid = OVERLAY_ACTIONS.map { it.id }.toSet()
    val l = s.split(",").filter { it in valid }.toMutableList()
    val def = DEFAULT_SLOTS.split(",")
    var i = 0
    while (l.size < 4) l.add(def[i++ % def.size])
    return l.take(4)
}
