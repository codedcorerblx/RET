package com.rbxevents.tracker

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Plain preferences (nothing secret here; the cookie lives in [CookieVault]). */
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("rbx_events", Context.MODE_PRIVATE)

    fun settings() = AppSettings(
        notifyNewGames = p.getBoolean("nng", true), notifyStars = p.getBoolean("nst", true),
        gamesInterval = p.getInt("gi", AppSettings().gamesInterval).coerceAtLeast(MIN_INTERVAL),
        presenceInterval = p.getInt("pi", AppSettings().presenceInterval).coerceAtLeast(MIN_INTERVAL),
        quietEnabled = p.getBoolean("qe", false),
        quietStart = p.getInt("qs", 23).coerceIn(0, 23), quietEnd = p.getInt("qend", 7).coerceIn(0, 23),
        notifyBadges = p.getBoolean("nbd", true), digestMinutes = p.getInt("dg", 0).coerceAtLeast(0),
        smartPolling = p.getBoolean("sp", true), themeMode = p.getInt("tm", 0), accent = p.getInt("ac", 0),
        overlayEnabled = p.getBoolean("ov", false), overlaySize = p.getInt("os", 1).coerceIn(0, 2),
        overlayOpacity = p.getInt("oa", 90).coerceIn(30, 100), overlayOnlyRoblox = p.getBoolean("orb", false),
        overlayRadial = p.getBoolean("orad", true), overlaySlots = p.getString("oslots", DEFAULT_SLOTS) ?: DEFAULT_SLOTS,
        loadImages = p.getBoolean("li", AppSettings().loadImages), updateChannel = p.getInt("uc", 0),
        autoJoin = p.getBoolean("aj", false), autoJoinDelay = p.getInt("ajd", 3).coerceIn(1, 10),
        autoJoinCooldownMin = p.getInt("ajc", 5).coerceIn(1, 120), autoJoinNewGames = p.getBoolean("ajn", false),
        autoJoinSkipIfBusy = p.getBoolean("ajs", true),
        hotWatchSeconds = p.getInt("hw", 0).let { if (it <= 0) 0 else it.coerceAtLeast(HOT_MIN_INTERVAL) }
    )

    fun save(s: AppSettings) {
        p.edit().putBoolean("nng", s.notifyNewGames).putBoolean("nst", s.notifyStars)
            .putInt("gi", s.gamesInterval).putInt("pi", s.presenceInterval)
            .putBoolean("qe", s.quietEnabled).putInt("qs", s.quietStart).putInt("qend", s.quietEnd)
            .putBoolean("nbd", s.notifyBadges).putInt("dg", s.digestMinutes).putBoolean("sp", s.smartPolling)
            .putInt("tm", s.themeMode).putInt("ac", s.accent)
            .putBoolean("ov", s.overlayEnabled).putInt("os", s.overlaySize).putInt("oa", s.overlayOpacity)
            .putBoolean("orb", s.overlayOnlyRoblox).putBoolean("orad", s.overlayRadial).putString("oslots", s.overlaySlots)
            .putBoolean("li", s.loadImages).putInt("uc", s.updateChannel)
            .putBoolean("aj", s.autoJoin).putInt("ajd", s.autoJoinDelay).putInt("ajc", s.autoJoinCooldownMin)
            .putBoolean("ajn", s.autoJoinNewGames).putBoolean("ajs", s.autoJoinSkipIfBusy).putInt("hw", s.hotWatchSeconds).apply()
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

    private fun longSet(k: String) = p.getString(k, "")!!.split(",").mapNotNull { it.toLongOrNull() }.toSet()
    private fun putLongSet(k: String, v: Set<Long>) { p.edit().putString(k, v.joinToString(",")).apply() }
    private fun longMap(k: String): Map<Long, Long> = runCatching {
        val o = JSONObject(p.getString(k, "{}")!!); o.keys().asSequence().associate { it.toLong() to o.getLong(it) }
    }.getOrDefault(emptyMap())
    private fun putLongMap(k: String, v: Map<Long, Long>) {
        p.edit().putString(k, JSONObject(v.mapKeys { it.key.toString() }).toString()).apply()
    }

    var wishlist: Set<Long>
        get() = longSet("wish")
        set(v) { putLongSet("wish", v) }
    var seenBadges: Set<Long>
        get() = longSet("seenb")
        set(v) { putLongSet("seenb", v) }
    var aboveSet: Set<Long>
        get() = longSet("above")
        set(v) { putLongSet("above", v) }
    var badgesSeeded: Boolean
        get() = p.getBoolean("bseeded", false)
        set(v) { p.edit().putBoolean("bseeded", v).apply() }
    /** gameId -> minPlayers*2 + (starJoin?1:0) */
    var watch: Map<Long, Long>
        get() = longMap("watch")
        set(v) { putLongMap("watch", v) }
    /** gameId -> done*10000 + total */
    var completion: Map<Long, Long>
        get() = longMap("comp")
        set(v) { putLongMap("comp", v) }
    /** gameId -> epoch ms since the game was first seen with 0 players */
    var zeroSince: Map<Long, Long>
        get() = longMap("zero")
        set(v) { putLongMap("zero", v) }
    /** personId -> epoch ms until which alerts are muted */
    var tempMute: Map<Long, Long>
        get() = longMap("tmute")
        set(v) { putLongMap("tmute", v) }

    var history: List<HistEntry>
        get() = runCatching {
            JSONArray(p.getString("hist", "[]")).objs().map { HistEntry(it.getLong("u"), it.getLong("t"), it.str("k"), it.str("x")) }
        }.getOrDefault(emptyList())
        set(v) {
            val a = JSONArray(); v.forEach { a.put(JSONObject().put("u", it.userId).put("t", it.t).put("k", it.kind).put("x", it.text)) }
            p.edit().putString("hist", a.toString()).apply()
        }

    /** Offline cache of the last good game list. */
    var gamesCache: List<Game>
        get() = runCatching {
            JSONArray(p.getString("gcache", "[]")).objs().map {
                Game(it.getLong("id"), it.str("n"), it.str("d"), it.optLong("p"), it.optLong("pl"), it.optLong("v"), it.optLong("f"), it.strOrNull("t"), it.str("c"), it.str("s").ifEmpty { "event" })
            }
        }.getOrDefault(emptyList())
        set(v) {
            val a = JSONArray()
            v.forEach { a.put(JSONObject().put("id", it.id).put("n", it.name).put("d", it.description.take(600)).put("p", it.placeId).put("pl", it.playing).put("v", it.visits).put("f", it.favorites).put("t", it.thumb ?: "").put("c", it.created).put("s", it.source)) }
            p.edit().putString("gcache", a.toString()).apply()
        }

    /** gameId -> epoch ms we last fetched its scheduled events */
    var eventsAt: Map<Long, Long>
        get() = longMap("evat")
        set(v) { putLongMap("evat", v) }

    var eventsCache: Map<Long, List<GameEvent>>
        get() = runCatching {
            val o = JSONObject(p.getString("evcache", "{}")!!)
            o.keys().asSequence().associate { k ->
                k.toLong() to o.getJSONArray(k).objs().map {
                    GameEvent(it.str("i"), k.toLong(), it.str("t"), it.str("d"), it.getLong("s"), it.getLong("e"), it.str("h"), it.str("sb"), it.str("c"), it.strOrNull("th"))
                }
            }
        }.getOrDefault(emptyMap())
        set(v) {
            val o = JSONObject()
            v.forEach { (k, l) ->
                val a = JSONArray()
                l.forEach { a.put(JSONObject().put("i", it.id).put("t", it.title).put("d", it.desc).put("s", it.startMs).put("e", it.endMs).put("h", it.host).put("sb", it.subtitle).put("c", it.category).put("th", it.thumb ?: "")) }
                o.put(k.toString(), a)
            }
            p.edit().putString("evcache", o.toString()).apply()
        }

    fun setWidget(live: String, newest: String) { p.edit().putString("w_live", live).putString("w_new", newest).apply() }

    var overlayLeft: Boolean
        get() = p.getBoolean("oleft", false)
        set(v) { p.edit().putBoolean("oleft", v).apply() }
    var overlayY: Int
        get() = p.getInt("oy", 300)
        set(v) { p.edit().putInt("oy", v).apply() }
    var lastUpdateCheck: Long
        get() = p.getLong("lastupd", 0L)
        set(v) { p.edit().putLong("lastupd", v).apply() }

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
                    Person(it.getLong("id"), it.str("n"), it.str("d"), it.str("r"), it.optBoolean("pin"), it.optBoolean("m"), it.optBoolean("aj"))
                }
            }.getOrDefault(DEFAULT_PEOPLE)
        }
        set(v) {
            val a = JSONArray()
            v.forEach { a.put(JSONObject().put("id", it.id).put("n", it.name).put("d", it.displayName).put("r", it.role).put("pin", it.pinned).put("m", it.muted).put("aj", it.autoJoin)) }
            p.edit().putString("people", a.toString()).apply()
        }

    var alerts: List<AlertEntry>
        get() = runCatching {
            JSONArray(p.getString("alerts", "[]")).objs().map { AlertEntry(it.getLong("t"), it.str("a"), it.str("b"), it.str("k").ifEmpty { "info" }) }
        }.getOrDefault(emptyList())
        set(v) {
            val a = JSONArray(); v.forEach { a.put(JSONObject().put("t", it.time).put("a", it.title).put("b", it.text).put("k", it.kind)) }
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
