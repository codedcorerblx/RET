package com.rbxevents.tracker

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

fun JSONArray.objs(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
fun JSONObject.str(k: String): String = if (isNull(k)) "" else optString(k, "")
fun JSONObject.strOrNull(k: String): String? = str(k).ifEmpty { null }

/** Thin typed wrapper over the Rust core. Every call runs on Dispatchers.IO and is logged for the Debug tab. */
object Api {
    private suspend fun call(op: String, args: JSONObject = JSONObject(), quiet: Boolean = false): JSONObject =
        withContext(Dispatchers.IO) {
            if (Repo.rateLimited()) throw IOException("Roblox is busy - waiting ${Repo.rateLimitSeconds()}s before retrying")
            // Every request carries the session cookie (when logged in); Rust attaches it to all roblox.com calls.
            if (!args.has("cookie")) args.put("cookie", Repo.cookie() ?: "")
            args.put("images", !BuildConfig.LITE || Repo.settings.value.loadImages)
            val t0 = System.currentTimeMillis()
            val out = JSONObject(NativeBridge.call(op, args.toString()))
            val ms = System.currentTimeMillis() - t0
            if (!out.optBoolean("ok")) {
                val e = out.optString("error", "Unknown error")
                Repo.d("api", "$op FAILED in ${ms}ms: $e")
                if (e.contains("429")) Repo.noteRateLimit()
                throw IOException(e)
            }
            Repo.noteOk()
            if (!quiet) Repo.d("api", "$op ok in ${ms}ms")
            out
        }

    suspend fun games(): List<Game> = call("games").getJSONArray("data").objs().map {
        Game(
            it.getLong("id"), it.str("name"), it.str("description"), it.optLong("placeId"),
            it.optLong("playing"), it.optLong("visits"), it.optLong("favorites"), it.strOrNull("thumb"), it.str("created"),
            it.str("source").ifEmpty { "event" }
        )
    }

    /** @return (all games, new games not in [known]) */
    suspend fun checkNew(known: Set<Long>): Pair<List<GameRef>, List<GameRef>> {
        val r = call("checkNew", JSONObject().put("known", JSONArray(known.toList()))).getJSONObject("data")
        fun refs(k: String) = r.getJSONArray(k).objs().map { GameRef(it.getLong("id"), it.str("name"), it.optLong("placeId")) }
        return refs("all") to refs("new")
    }

    private fun me(o: JSONObject) = Me(o.getLong("id"), o.str("name"), o.str("displayName"), o.strOrNull("avatar"))

    suspend fun userInfo(cookie: String): Me =
        me(call("userInfo", JSONObject().put("cookie", cookie)).getJSONObject("data"))

    suspend fun presence(cookie: String, ids: List<Long>, games: List<GameRef>, quiet: Boolean = false): Map<Long, PresenceInfo> {
        val gs = JSONArray()
        games.forEach { gs.put(JSONObject().put("id", it.id).put("name", it.name).put("placeId", it.placeId)) }
        val args = JSONObject().put("cookie", cookie).put("userIds", JSONArray(ids)).put("games", gs)
        return call("presence", args, quiet).getJSONArray("data").objs().associate { o ->
            val ev = if (o.isNull("event")) null else o.getJSONObject("event").let {
                EventInfo(it.optLong("gameId"), it.str("name"), it.optLong("placeId"), it.strOrNull("jobId"))
            }
            o.getLong("userId") to PresenceInfo(o.getLong("userId"), o.optBoolean("online"), ev)
        }
    }

    private fun badge(it: JSONObject) = Badge(
        it.getLong("id"), it.str("name"), it.str("description"), it.strOrNull("icon"),
        it.optBoolean("awarded"), it.strOrNull("awardedDate"), it.optDouble("winRate", 0.0)
    )

    suspend fun badges(universeId: Long, userId: Long?): List<Badge> {
        val args = JSONObject().put("universeId", universeId)
        if (userId != null) args.put("userId", userId)
        return call("badges", args).getJSONArray("data").objs().map(::badge)
    }

    /** Badge lists + ownership for many games (no icons, to keep it light). */
    suspend fun badgeHub(userId: Long, universes: List<Long>): Map<Long, List<Badge>> {
        val args = JSONObject().put("userId", userId).put("universes", JSONArray(universes))
        return call("badgeHub", args).getJSONArray("data").objs()
            .associate { it.getLong("universeId") to it.getJSONArray("badges").objs().map(::badge) }
    }

    suspend fun recentBadges(userId: Long): List<RecentBadge> =
        call("recentBadges", JSONObject().put("userId", userId)).getJSONArray("data").objs()
            .map { RecentBadge(it.getLong("id"), it.str("name"), it.optLong("universeId"), it.str("universeName")) }

    suspend fun media(universeId: Long): List<String> {
        val a = call("media", JSONObject().put("universeId", universeId)).getJSONArray("data")
        return (0 until a.length()).map { a.getString(it) }
    }

    /** @return "players/max" or null when the server isn't in the public list. */
    suspend fun serverInfo(placeId: Long, jobId: String): String? {
        val d = call("serverInfo", JSONObject().put("placeId", placeId).put("jobId", jobId)).getJSONObject("data")
        return if (d.optBoolean("found")) "${d.optInt("playing")}/${d.optInt("maxPlayers")} players" else null
    }

    private fun parseTime(s: String): Long = runCatching { java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrDefault(0L)

    /** Scheduled events per universe. Universes whose request failed are simply absent from the result. */
    suspend fun events(universes: List<Long>): Map<Long, List<GameEvent>> =
        call("events", JSONObject().put("universes", JSONArray(universes)), quiet = true).getJSONArray("data").objs().associate { o ->
            val u = o.getLong("universeId")
            // the API lists every event a game ever had - keep only current, upcoming and the last day's
            val keep = System.currentTimeMillis() - 24 * 3600_000L
            u to o.getJSONArray("events").objs().map {
                GameEvent(
                    it.str("id"), u, it.str("title"), it.str("desc").take(280), parseTime(it.str("start")), parseTime(it.str("end")),
                    it.str("host"), it.str("subtitle"), it.str("category"), it.strOrNull("thumb")
                )
            }.filter { it.endMs > keep }
        }

    suspend fun favorites(cookie: String, userId: Long): Set<Long> {
        val arr = call("favorites", JSONObject().put("cookie", cookie).put("userId", userId)).getJSONArray("data")
        return (0 until arr.length()).map { arr.getLong(it) }.toSet()
    }

    suspend fun setFavorite(cookie: String, universeId: Long, fav: Boolean) {
        call("setFavorite", JSONObject().put("cookie", cookie).put("universeId", universeId).put("favorite", fav))
    }

    suspend fun headshots(ids: List<Long>): Map<Long, String> {
        val o = call("headshots", JSONObject().put("ids", JSONArray(ids))).getJSONObject("data")
        return o.keys().asSequence().associate { it.toLong() to o.getString(it) }
    }

    suspend fun members(groupId: Long, cursor: String?): Pair<List<Member>, String?> {
        val d = call("members", JSONObject().put("groupId", groupId).put("cursor", cursor ?: "")).getJSONObject("data")
        return d.getJSONArray("users").objs().map(::member) to d.strOrNull("next")
    }

    suspend fun lookup(query: String): Member =
        member(call("lookup", JSONObject().put("query", query)).getJSONObject("data"))

    private fun member(o: JSONObject) =
        Member(o.getLong("id"), o.str("name"), o.str("displayName"), o.str("role"), o.strOrNull("avatar"))
}
