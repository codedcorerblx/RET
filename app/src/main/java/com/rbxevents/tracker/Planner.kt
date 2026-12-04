package com.rbxevents.tracker

data class Pick(
    val game: Game, val score: Int, val reasons: List<String>,
    val joinPlaceId: Long, val joinJobId: String?, val starName: String?
)

/** Ranks event games by "worth playing right now": badges left, crowd, stars present, freshness. */
object Planner {
    fun rank(
        games: List<Game>, comp: Map<Long, Pair<Int, Int>>, pres: Map<Long, PresenceInfo>,
        people: List<Person>, newIds: Set<Long>, zero: Map<Long, Long>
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
        val reasons = buildList {
            left?.let { add("$it badges left") }
            if (g.playing > 0) add("${fmtCount(g.playing)} playing")
            if (here.size == 1) add("${here[0].displayName} is there") else if (here.size > 1) add("${here.size} stars there")
            if (g.id in newIds) add("new")
        }
        val star = here.firstOrNull()?.let { pres[it.id]?.event }
        Pick(g, score, reasons, star?.placeId ?: g.placeId, star?.jobId, here.firstOrNull()?.displayName)
    }.sortedByDescending { it.score }.take(5)
}
