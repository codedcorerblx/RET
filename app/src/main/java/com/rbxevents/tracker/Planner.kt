package com.rbxevents.tracker

data class Pick(
    val game: Game, val score: Int, val reasons: List<String>,
    val joinPlaceId: Long, val joinJobId: String?, val starName: String?
)

/** Ranks event games by "worth playing right now": badges left, crowd, stars present, freshness. */
object Planner {
    fun rank(
        games: List<Game>, comp: Map<Long, Pair<Int, Int>>, pres: Map<Long, PresenceInfo>,
        people: List<Person>, newIds: Set<Long>, events: Map<Long, List<GameEvent>>
    ): List<Pick> = games.mapNotNull { g ->
        val c = comp[g.id]
        val left = c?.let { it.second - it.first }
        if (left == 0) return@mapNotNull null // already 100%
        val here = people.filter { pres[it.id]?.event?.gameId == g.id }
        if (isEnded(g) && here.isEmpty()) return@mapNotNull null // quiet game and nobody you follow is in it
        var score = minOf(left ?: 5, 10) * 3
        score += minOf((g.playing / 50).toInt(), 10)
        score += minOf(here.size * 8, 24)
        if (g.id in newIds) score += 6
        if (g.playing == 0L && here.isEmpty()) score -= 15
        val now = System.currentTimeMillis()
        val evs = events[g.id].orEmpty().filter { it.state(now) != 2 }
        val live = evs.firstOrNull { it.state(now) == 0 && !it.isUpdate() }
        val soon = evs.firstOrNull { it.state(now) == 1 && !it.isUpdate() && it.startMs - now < 2 * 3600_000L }
        val update = evs.any { it.state(now) == 0 && it.isUpdate() }
        if (live != null) score += 12 else if (soon != null) score += 6
        if (update) score += 3
        val reasons = buildList {
            left?.let { add("$it badges left") }
            if (g.playing > 0) add("${fmtCount(g.playing)} playing")
            if (here.size == 1) add("${here[0].displayName} is there") else if (here.size > 1) add("${here.size} stars there")
            if (live != null) add("event live") else if (soon != null) add("event in ${spanLabel(soon.startMs - now)}")
            if (update) add("update live")
            if (g.id in newIds) add("new")
        }
        val star = here.firstOrNull()?.let { pres[it.id]?.event }
        Pick(g, score, reasons, star?.placeId ?: g.placeId, star?.jobId, here.firstOrNull()?.displayName)
    }.sortedByDescending { it.score }.take(5)
}
