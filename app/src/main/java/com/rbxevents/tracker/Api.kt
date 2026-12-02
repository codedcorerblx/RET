package com.rbxevents.tracker

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

fun JSONArray.objs(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
fun JSONObject.str(k: String): String = if (isNull(k)) "" else optString(k, "")
fun JSONObject.strOrNull(k: String): String? = str(k).ifEmpty { null }

/** Thin typed wrapper over the Rust core. Every call runs on Dispatchers.IO. */
object Api {
    private suspend fun call(op: String, args: JSONObject = JSONObject()): JSONObject =
        withContext(Dispatchers.IO) {
            // Every request carries the session cookie (when logged in); Rust attaches it to all roblox.com calls.
            if (!args.has("cookie")) args.put("cookie", Repo.cookie() ?: "")
            val out = JSONObject(NativeBridge.call(op, args.toString()))
            if (!out.optBoolean("ok")) throw IOException(out.optString("error", "Unknown error"))
            out
        }

    suspend fun games(): List<Game> = call("games").getJSONArray("data").objs().map {
        Game(
            it.getLong("id"), it.str("name"), it.str("description"), it.optLong("placeId"),
            it.optLong("playing"), it.optLong("visits"), it.optLong("favorites"), it.strOrNull("thumb")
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

    suspend fun presence(cookie: String, ids: List<Long>, games: List<GameRef>): Map<Long, PresenceInfo> {
        val gs = JSONArray()
        games.forEach { gs.put(JSONObject().put("id", it.id).put("name", it.name).put("placeId", it.placeId)) }
        val args = JSONObject().put("cookie", cookie).put("userIds", JSONArray(ids)).put("games", gs)
        return call("presence", args).getJSONArray("data").objs().associate { o ->
            val ev = if (o.isNull("event")) null else o.getJSONObject("event").let {
                EventInfo(it.optLong("gameId"), it.str("name"), it.optLong("placeId"), it.strOrNull("jobId"))
            }
            o.getLong("userId") to PresenceInfo(o.getLong("userId"), o.optBoolean("online"), ev)
        }
    }

    suspend fun badges(universeId: Long, userId: Long?): List<Badge> {
        val args = JSONObject().put("universeId", universeId)
        if (userId != null) args.put("userId", userId)
        return call("badges", args).getJSONArray("data").objs().map {
            Badge(
                it.getLong("id"), it.str("name"), it.str("description"), it.strOrNull("icon"),
                it.optBoolean("awarded"), it.strOrNull("awardedDate"), it.optDouble("winRate", 0.0)
            )
        }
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
