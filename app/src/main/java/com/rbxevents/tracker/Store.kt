package com.rbxevents.tracker

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Plain preferences (nothing secret here; the cookie lives in [CookieVault]). */
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("rbx_events", Context.MODE_PRIVATE)

    fun settings() = AppSettings(
        notifyNewGames = p.getBoolean("nng", true), notifyStars = p.getBoolean("nst", true),
        gamesInterval = p.getInt("gi", 60).coerceAtLeast(MIN_INTERVAL),
        presenceInterval = p.getInt("pi", 30).coerceAtLeast(MIN_INTERVAL),
        quietEnabled = p.getBoolean("qe", false),
        quietStart = p.getInt("qs", 23).coerceIn(0, 23), quietEnd = p.getInt("qend", 7).coerceIn(0, 23)
    )

    fun save(s: AppSettings) {
        p.edit().putBoolean("nng", s.notifyNewGames).putBoolean("nst", s.notifyStars)
            .putInt("gi", s.gamesInterval).putInt("pi", s.presenceInterval)
            .putBoolean("qe", s.quietEnabled).putInt("qs", s.quietStart).putInt("qend", s.quietEnd).apply()
    }

    var seeded: Boolean
        get() = p.getBoolean("seeded", false)
        set(v) { p.edit().putBoolean("seeded", v).apply() }

    var knownGames: Set<Long>
        get() = p.getString("known", "")!!.split(",").mapNotNull { it.toLongOrNull() }.toSet()
        set(v) { p.edit().putString("known", v.joinToString(",")).apply() }

    /** Games discovered after the first run; shown with a NEW tag until opened. */
    var newIds: Set<Long>
        get() = p.getString("newids", "")!!.split(",").mapNotNull { it.toLongOrNull() }.toSet()
        set(v) { p.edit().putString("newids", v.joinToString(",")).apply() }

    /** Everything except the cached profile. The session cookie is never part of a backup. */
    fun exportJson(): JSONObject {
        val o = JSONObject()
        p.all.forEach { (k, v) -> if (k != "me" && v != null) o.put(k, v) }
        return JSONObject().put("v", 1).put("prefs", o)
    }

    fun importJson(j: JSONObject) {
        val o = j.getJSONObject("prefs")
        val e = p.edit()
        o.keys().forEach { k ->
            if (k == "me") return@forEach
            when (val v = o.get(k)) {
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                is String -> e.putString(k, v)
            }
        }
        e.apply()
    }

    var cachedGames: List<GameRef>
        get() = runCatching {
            JSONArray(p.getString("cached", "[]")).objs().map { GameRef(it.getLong("id"), it.str("name"), it.optLong("p")) }
        }.getOrDefault(emptyList())
        set(v) {
            val a = JSONArray(); v.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("p", it.placeId)) }
            p.edit().putString("cached", a.toString()).apply()
        }

    var people: List<Person>
        get() {
            val raw = p.getString("people", null) ?: return DEFAULT_PEOPLE
            return runCatching {
                JSONArray(raw).objs().map {
                    Person(it.getLong("id"), it.str("n"), it.str("d"), it.str("r"), it.optBoolean("pin"), it.optBoolean("m"))
                }
            }.getOrDefault(DEFAULT_PEOPLE)
        }
        set(v) {
            val a = JSONArray()
            v.forEach { a.put(JSONObject().put("id", it.id).put("n", it.name).put("d", it.displayName).put("r", it.role).put("pin", it.pinned).put("m", it.muted)) }
            p.edit().putString("people", a.toString()).apply()
        }

    var alerts: List<AlertEntry>
        get() = runCatching {
            JSONArray(p.getString("alerts", "[]")).objs().map { AlertEntry(it.getLong("t"), it.str("a"), it.str("b")) }
        }.getOrDefault(emptyList())
        set(v) {
            val a = JSONArray(); v.forEach { a.put(JSONObject().put("t", it.time).put("a", it.title).put("b", it.text)) }
            p.edit().putString("alerts", a.toString()).apply()
        }

    var me: Me?
        get() = p.getString("me", null)?.let { s ->
            runCatching {
                val o = JSONObject(s); Me(o.getLong("id"), o.str("n"), o.str("d"), o.strOrNull("a"))
            }.getOrNull()
        }
        set(v) {
            p.edit().apply {
                if (v == null) remove("me")
                else putString("me", JSONObject().put("id", v.id).put("n", v.name).put("d", v.displayName).put("a", v.avatar ?: "").toString())
            }.apply()
        }

    /** Seconds the logged-in user has been seen inside event games, keyed by game name. */
    var playByGame: Map<String, Long>
        get() = runCatching {
            val o = JSONObject(p.getString("play", "{}")); o.keys().asSequence().associateWith { o.getLong(it) }
        }.getOrDefault(emptyMap())
        set(v) { p.edit().putString("play", JSONObject(v).toString()).apply() }

    companion object {
        val DEFAULT_PEOPLE: List<Person> = listOf(
            Person(1230109044, "Dogbon62", "Dogbon62", "STAR"),
            Person(3374465592, "kirbyyums", "kirbyyums", "STAR"),
            Person(431900130, "WeirdBlox", "WeirdBlox", "STAR"),
            Person(1269720882, "Robetuzs", "Robetuzs", "STAR"),
            Person(2672900117, "WaffleTrades", "WaffleTrades", "STAR"),
            Person(824795944, "soyyyBee", "soyyyBee", "STAR"),
            Person(106220454, "CookieCutter", "CookieCutter", "STAR"),
            Person(1700385830, "CleanseyFamily", "CleanseyFamily", "STAR"),
            Person(159606072, "HelloItsVG", "HelloItsVG", "STAR"),
            Person(9668532691, "CosmicWavelengths", "CosmicWavelengths", "ADMIN"),
            Person(11974639243, "MrDobby1000", "MrDobby1000", "ADMIN"),
            Person(11895781043, "robloxgametrekker", "robloxgametrekker", "ADMIN"),
            Person(11895769777, "scallionpancakke", "scallionpancakke", "ADMIN"),
            Person(11645029825, "cometcritter", "cometcritter", "ADMIN"),
            Person(11416577030, "racc00nteur", "racc00nteur", "ADMIN"),
            Person(11339017965, "StarlightPixie007", "StarlightPixie007", "ADMIN"),
        )
    }
}
