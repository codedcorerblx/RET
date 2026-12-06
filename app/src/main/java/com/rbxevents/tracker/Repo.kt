package com.rbxevents.tracker

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Calendar
import java.util.Collections

/** Process-wide state shared by the UI, the background service, the widget and the tile. */
object Repo {
    private var inited = false
    private lateinit var app: Context
    lateinit var store: Store
    private lateinit var vault: CookieVault

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val games = MutableStateFlow<List<Game>>(emptyList())
    val gamesLoading = MutableStateFlow(false)
    val offline = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    val me = MutableStateFlow<Me?>(null)
    val people = MutableStateFlow<List<Person>>(emptyList())
    val avatars = MutableStateFlow<Map<Long, String>>(emptyMap())
    val presence = MutableStateFlow<Map<Long, PresenceInfo>>(emptyMap())
    val alerts = MutableStateFlow<List<AlertEntry>>(emptyList())
    val favorites = MutableStateFlow<Set<Long>>(emptySet())
    val playByGame = MutableStateFlow<Map<String, Long>>(emptyMap())
    val settings = MutableStateFlow(AppSettings())
    val newGameIds = MutableStateFlow<Set<Long>>(emptySet())
    val wishlist = MutableStateFlow<Set<Long>>(emptySet())
    /** gameId -> (min players to alert at, alert when a star joins) */
    val watch = MutableStateFlow<Map<Long, Pair<Int, Boolean>>>(emptyMap())
    val completion = MutableStateFlow<Map<Long, Pair<Int, Int>>>(emptyMap())
    val zeroSince = MutableStateFlow<Map<Long, Long>>(emptyMap())
    val history = MutableStateFlow<List<HistEntry>>(emptyList())
    val hub = MutableStateFlow(HubState())
    val events = MutableStateFlow<Map<Long, List<GameEvent>>>(emptyMap())
    val update = MutableStateFlow<UpdateInfo?>(null)
    val updateMsg = MutableStateFlow<String?>(null)
    val overlayRunning = MutableStateFlow(false)
    val hotStatus = MutableStateFlow("not started")
    private var lastHotSummary = ""
    /** Epoch ms until which every notification is silenced (set from the bubble menu). */
    val muteAllUntil = MutableStateFlow(0L)

    // debug
    val log = MutableStateFlow<List<LogLine>>(emptyList())
    val lastRun = MutableStateFlow<Map<String, Long>>(emptyMap())
    val effective = MutableStateFlow<Map<String, Int>>(emptyMap())
    val serviceRunning = MutableStateFlow(false)

    private val presenceLock = Mutex()
    private var lastPresenceAt = 0L
    private var lastTick = 0L
    private var lastAutoJoinAt = 0L
    private val pending = mutableListOf<String>()
    @Volatile private var rlUntil = 0L
    @Volatile private var rlBackoff = 0L

    // ---------- lifecycle ----------

    @Synchronized
    fun init(ctx: Context) {
        if (inited) return
        inited = true
        app = ctx.applicationContext
        store = Store(app)
        vault = CookieVault(app)
        Notifier.createChannels(app)
        if (vault.get() == null) store.me = null
        me.value = store.me
        reloadFromStore()
        d("app", "initialised (${people.value.size} people, ${games.value.size} cached games)")
    }

    private fun reloadFromStore() {
        people.value = store.people
        alerts.value = store.alerts
        settings.value = store.settings()
        playByGame.value = store.playByGame
        newGameIds.value = store.newIds
        wishlist.value = store.wishlist
        watch.value = store.watch.mapValues { (it.value / 2).toInt() to (it.value % 2L == 1L) }
        completion.value = store.completion.mapValues { (it.value / 10000).toInt() to (it.value % 10000).toInt() }
        zeroSince.value = store.zeroSince
        history.value = store.history
        events.value = store.eventsCache
        if (games.value.isEmpty()) games.value = store.gamesCache
    }

    fun d(tag: String, msg: String) {
        val l = LogLine(System.currentTimeMillis(), tag, msg)
        log.update { (it + l).takeLast(300) }
    }

    private fun ran(k: String) = lastRun.update { it + (k to System.currentTimeMillis()) }

    // ---------- rate limiting ----------

    fun rateLimited() = System.currentTimeMillis() < rlUntil
    fun rateLimitSeconds() = ((rlUntil - System.currentTimeMillis()) / 1000).coerceAtLeast(0)

    fun noteRateLimit() {
        rlBackoff = if (rlBackoff == 0L) 30_000 else (rlBackoff * 2).coerceAtMost(600_000)
        rlUntil = System.currentTimeMillis() + rlBackoff
        error.value = "Roblox is busy (HTTP 429) - pausing requests for ${rlBackoff / 1000}s"
        d("rate", "429 received, pausing ${rlBackoff / 1000}s")
    }

    fun noteOk() { if (!rateLimited()) rlBackoff = 0 }

    /** Smart polling: stretch the interval while nothing changes, snap back as soon as something does. */
    fun smartDelay(name: String, baseSeconds: Int, idle: Int, maxFactor: Int): Long {
        val f = if (settings.value.smartPolling) (1 + idle / 4).coerceAtMost(maxFactor) else 1
        val secs = baseSeconds.coerceAtLeast(MIN_INTERVAL) * f
        effective.update { it + (name to secs) }
        return secs * 1000L
    }

    // ---------- account ----------

    fun cookie(): String? = vault.get()

    suspend fun login(cookieValue: String) {
        vault.put(cookieValue)
        d("auth", "cookie stored (encrypted)")
        fetchMe()
        refreshPresence(force = true)
    }

    fun logout() {
        vault.clear()
        store.me = null
        me.value = null
        favorites.value = emptySet()
        presence.value = emptyMap()
        hub.value = HubState()
        d("auth", "logged out")
    }

    suspend fun fetchMe() {
        val c = cookie() ?: return
        try {
            val m = Api.userInfo(c)
            me.value = m
            store.me = m
            loadFavorites()
        } catch (e: Exception) {
            if (e.message?.contains("401") == true) logout() else error.value = e.message
        }
    }

    // ---------- bootstrap ----------

    suspend fun bootstrap() {
        if (cookie() != null) fetchMe()
        refreshGames()
        scope.launch { refreshEvents(batch = if (BuildConfig.LITE) 6 else 15) }
        loadAvatars()
        ensureService()
        ensureOverlay()
        scope.launch { checkUpdate(manual = false) }
    }

    fun ensureService() {
        val s = settings.value
        val want = s.notifyNewGames || s.notifyStars || s.notifyBadges || s.autoJoin || watch.value.isNotEmpty()
        val i = Intent(app, MonitorService::class.java)
        runCatching { if (want) app.startForegroundService(i) else app.stopService(i) }
        d("service", if (want) "start requested" else "stop requested")
    }

    fun updateSettings(s: AppSettings) {
        settings.value = s
        store.save(s)
        ensureService()
        ensureOverlay()
    }

    fun ensureOverlay() {
        val want = settings.value.overlayEnabled && android.provider.Settings.canDrawOverlays(app)
        val i = Intent(app, OverlayService::class.java)
        runCatching { if (want) app.startForegroundService(i) else app.stopService(i) }
        d("overlay", if (want) "start requested" else "stop requested")
    }

    suspend fun checkUpdate(manual: Boolean) {
        if (!manual && System.currentTimeMillis() - store.lastUpdateCheck < 12 * 3600_000L) return
        updateMsg.value = if (manual) "Checking…" else null
        Updater.check(settings.value.updateChannel).onSuccess {
            store.lastUpdateCheck = System.currentTimeMillis()
            update.value = it
            updateMsg.value = if (it == null) "You're up to date." else "Build ${it.code} is available."
            d("update", updateMsg.value ?: "")
        }.onFailure {
            updateMsg.value = if (manual) "Update check failed: ${it.message}" else null
            d("update", "check failed: ${it.message}")
        }
    }

    // ---------- notification routing (quiet hours + digest) ----------

    fun inQuietHours(): Boolean {
        val s = settings.value
        if (!s.quietEnabled) return false
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return if (s.quietStart <= s.quietEnd) h in s.quietStart until s.quietEnd else h >= s.quietStart || h < s.quietEnd
    }

    private fun deliver(line: String, post: () -> Unit) {
        if (System.currentTimeMillis() < muteAllUntil.value) { d("notify", "suppressed (muted from bubble): $line"); return }
        if (inQuietHours()) { d("notify", "suppressed (quiet hours): $line"); return }
        if (settings.value.digestMinutes > 0) {
            synchronized(pending) { pending.add(line) }
            d("notify", "queued for digest: $line")
        } else {
            post()
            d("notify", "sent: $line")
        }
    }

    fun muteAllActive() = System.currentTimeMillis() < muteAllUntil.value

    /** @return true when alerts are now muted */
    fun toggleMuteAll(minutes: Int = 60): Boolean {
        muteAllUntil.value = if (muteAllActive()) 0L else System.currentTimeMillis() + minutes * 60_000L
        d("mute", if (muteAllActive()) "all alerts muted for $minutes min" else "alerts unmuted")
        return muteAllActive()
    }

    fun pendingCount() = synchronized(pending) { pending.size }

    fun flushDigest() {
        val l = synchronized(pending) { val c = pending.toList(); pending.clear(); c }
        if (l.isEmpty()) return
        Notifier.digest(app, l)
        d("notify", "digest sent (${l.size} items)")
    }

    // ---------- games ----------

    suspend fun refreshGames() {
        if (rateLimited()) return
        gamesLoading.value = true
        try {
            val g = Api.games()
            games.value = g
            offline.value = false
            store.gamesCache = g
            store.cachedGames = g.map { GameRef(it.id, it.name, it.placeId) }
            // First ever run: remember everything that exists so we only alert on games added later.
            if (!store.seeded && g.isNotEmpty()) {
                store.knownGames = g.map { it.id }.toSet()
                store.seeded = true
                d("games", "seeded ${g.size} existing games (no alerts)")
            }
            trackZero(g)
            evaluateWatches(g)
            error.value = null
            ran("games")
            updateWidget()
        } catch (e: Exception) {
            error.value = e.message
            offline.value = games.value.isNotEmpty() && !rateLimited()
            d("games", "refresh failed: ${e.message}")
        } finally {
            gamesLoading.value = false
        }
    }

    // ---------- scheduled in-game events ----------

    /**
     * Refreshes scheduled events for the games whose data is stalest (busiest games first).
     * One request per game, so this is deliberately slow: a handful per call, cached for 15 minutes.
     */
    suspend fun refreshEvents(batch: Int = 10, only: List<Long>? = null, force: Boolean = false) {
        if (rateLimited()) return
        val now = System.currentTimeMillis()
        val at = store.eventsAt
        val pool = only ?: games.value.sortedByDescending { it.playing }.map { it.id }
        val todo = pool.filter { force || now - (at[it] ?: 0L) > (if (BuildConfig.LITE) 30 else 15) * 60_000L }.take(batch)
        if (todo.isEmpty()) return
        try {
            val r = Api.events(todo)
            val merged = events.value.toMutableMap()
            val stamps = at.toMutableMap()
            r.forEach { (u, l) -> merged[u] = l; stamps[u] = now }
            events.value = merged
            store.eventsCache = merged
            store.eventsAt = stamps
            ran("events")
            d("events", "fetched ${r.size}/${todo.size} games, ${r.values.sumOf { it.size }} events")
            updateWidget()
        } catch (e: Exception) {
            d("events", "refresh failed: ${e.message}")
        }
    }

    /** Live and upcoming events across all tracked games: live first, then soonest. */
    fun eventFeed(withinDays: Int = 14): List<Pair<Game, GameEvent>> {
        val now = System.currentTimeMillis()
        val byId = games.value.associateBy { it.id }
        return events.value.flatMap { (gid, l) -> l.mapNotNull { e -> byId[gid]?.let { it to e } } }
            .filter { (_, e) -> e.state(now) != 2 && e.startMs - now < withinDays * 86_400_000L }
            .sortedWith(compareBy({ it.second.state(now) }, { it.second.startMs }))
    }

    private fun trackZero(g: List<Game>) {
        val now = System.currentTimeMillis()
        val m = zeroSince.value.toMutableMap()
        for (x in g) if (x.playing == 0L) m.putIfAbsent(x.id, now) else m.remove(x.id)
        zeroSince.value = m
        store.zeroSince = m
    }

    /** Cheap background check: lists the group's games and alerts on ids we haven't seen. @return true if something new appeared */
    suspend fun checkNewGames(): Boolean {
        if (rateLimited()) return false
        val (all, new) = Api.checkNew(store.knownGames)
        ran("newCheck")
        if (!store.seeded) {
            store.knownGames = all.map { it.id }.toSet()
            store.seeded = true
            store.cachedGames = all
            d("games", "seeded ${all.size} existing games (no alerts)")
            return false
        }
        store.cachedGames = all
        if (new.isEmpty()) return false
        store.knownGames = store.knownGames + new.map { it.id }
        newGameIds.value = newGameIds.value + new.map { it.id }
        store.newIds = newGameIds.value
        new.forEach {
            addAlert("New event game", it.name, "game")
            if (settings.value.notifyNewGames) deliver("New game: ${it.name}") { Notifier.newGame(app, it) }
        }
        if (settings.value.autoJoinNewGames) new.firstOrNull()?.let { maybeAutoJoin("New game: ${it.name}", it.placeId, null) }
        refreshGames()
        return true
    }

    fun markSeen(gameId: Long) {
        if (gameId !in newGameIds.value) return
        newGameIds.value = newGameIds.value - gameId
        store.newIds = newGameIds.value
    }

    // ---------- per-game watches ----------

    fun setWatch(gameId: Long, minPlayers: Int, starJoin: Boolean) {
        val m = watch.value.toMutableMap()
        if (minPlayers <= 0 && !starJoin) m.remove(gameId) else m[gameId] = minPlayers.coerceAtLeast(0) to starJoin
        watch.value = m
        store.watch = m.mapValues { it.value.first * 2L + if (it.value.second) 1 else 0 }
        ensureService()
    }

    private fun evaluateWatches(g: List<Game>) {
        val above = store.aboveSet.toMutableSet()
        for ((id, w) in watch.value) {
            val min = w.first
            if (min <= 0) continue
            val game = g.firstOrNull { it.id == id } ?: continue
            if (game.playing >= min && id !in above) {
                above.add(id)
                addAlert("${game.name} is busy", "${game.playing} players (alert at $min)", "game")
                deliver("${game.name}: ${game.playing} players") { Notifier.threshold(app, game) }
            } else if (game.playing < min * 0.8) above.remove(id)
        }
        store.aboveSet = above
    }

    // ---------- favorites / wishlist ----------

    suspend fun loadFavorites() {
        val c = cookie() ?: return
        val id = me.value?.id ?: return
        runCatching { favorites.value = Api.favorites(c, id) }
    }

    suspend fun setFavorite(gameId: Long, fav: Boolean): Boolean {
        val c = cookie() ?: return false
        return try {
            Api.setFavorite(c, gameId, fav)
            favorites.value = if (fav) favorites.value + gameId else favorites.value - gameId
            true
        } catch (e: Exception) {
            error.value = "Favorite failed: ${e.message}"
            false
        }
    }

    fun toggleWishlist(badgeId: Long) {
        wishlist.value = if (badgeId in wishlist.value) wishlist.value - badgeId else wishlist.value + badgeId
        store.wishlist = wishlist.value
    }

    // ---------- badges ----------

    suspend fun refreshHub() {
        val id = me.value?.id ?: return
        val ids = games.value.map { it.id }
        if (ids.isEmpty()) return
        hub.value = hub.value.copy(loading = true, error = null)
        try {
            val r = Api.badgeHub(id, ids)
            val entries = r.flatMap { (g, l) -> l.map { HubEntry(g, it) } }
            val comp = r.mapValues { (_, l) -> l.count { it.awarded } to l.size }.filterValues { it.second > 0 }
            completion.value = comp
            store.completion = comp.mapValues { it.value.first * 10000L + it.value.second }
            hub.value = HubState(false, entries, System.currentTimeMillis(), null)
            ran("hub")
        } catch (e: Exception) {
            hub.value = hub.value.copy(loading = false, error = e.message)
        }
    }

    /** One cheap request: compares the user's newest badges against what we've already seen. */
    suspend fun checkBadges() {
        val id = me.value?.id ?: return
        if (cookie() == null || rateLimited()) return
        val list = Api.recentBadges(id)
        ran("badges")
        val seen = store.seenBadges
        if (!store.badgesSeeded) {
            store.seenBadges = list.map { it.id }.toSet()
            store.badgesSeeded = true
            return
        }
        val fresh = list.filter { it.id !in seen }
        if (fresh.isEmpty()) return
        store.seenBadges = seen + fresh.map { it.id }
        val eventIds = store.cachedGames.map { it.id }.toSet()
        val mine = fresh.filter { it.universeId in eventIds }
        mine.forEach {
            addAlert("Badge earned", "${it.name} - ${it.universeName}", "badge")
            if (settings.value.notifyBadges) deliver("Badge: ${it.name}") { Notifier.badge(app, it.name, it.universeName) }
        }
        if (mine.isNotEmpty()) refreshHub()
    }

    // ---------- presence ----------

    /** @return true when anyone's online/event state changed (drives smart polling). */
    suspend fun refreshPresence(force: Boolean = false): Boolean = presenceLock.withLock { doPresence(force) }

    /** [subset] = only poll these users (hot watch); otherwise everyone. */
    private suspend fun doPresence(force: Boolean, subset: Set<Long>? = null): Boolean {
        val c = cookie() ?: return false
        val s = settings.value
        val now = System.currentTimeMillis()
        if (subset == null && !force && now - lastPresenceAt < s.presenceInterval * 800L) return false
        val myId = me.value?.id
        val ids = subset?.toList() ?: (people.value.map { it.id } + listOfNotNull(myId)).distinct()
        if (ids.isEmpty()) return false
        try {
            val res = Api.presence(c, ids, store.cachedGames, quiet = subset != null)
            if (subset == null) lastPresenceAt = System.currentTimeMillis()
            val prev = presence.value
            var changed = false

            if (prev.isNotEmpty()) {
                for (p in people.value) {
                    if (subset != null && p.id !in subset) continue
                    val n = res[p.id]
                    val o = prev[p.id]
                    if (n?.online != o?.online || n?.event?.gameId != o?.event?.gameId) changed = true
                    if (n == null) continue
                    if (n.online && o?.online != true) addHistory(p.id, "online", "")
                    val ev = n.event ?: continue
                    if (o?.event?.gameId == ev.gameId) continue
                    addHistory(p.id, "event", ev.name)
                    if (p.muted || isTempMuted(p.id)) continue
                    addAlert("${p.displayName} joined an event", ev.name, "star")
                    val gameWatch = watch.value[ev.gameId]?.second == true
                    if (s.notifyStars || gameWatch) deliver("${p.displayName} -> ${ev.name}") { Notifier.starJoined(app, p, ev) }
                    if (p.autoJoin) maybeAutoJoin("${p.displayName} joined ${ev.name}", ev.placeId, ev.jobId)
                    else d("autojoin", "${p.displayName} joined ${ev.name} but is not flagged for auto-join")
                }
            } else changed = true

            // Local play-time tracking: Roblox has no API for this, so count time between
            // consecutive polls in which the logged-in user was seen inside an event game.
            val mine = myId?.let { res[it]?.event }
            if (mine != null && myId != null && prev[myId]?.event != null && lastTick != 0L) {
                val dt = ((now - lastTick) / 1000).coerceIn(0, s.presenceInterval * 3L)
                val m = playByGame.value.toMutableMap()
                m[mine.name] = (m[mine.name] ?: 0L) + dt
                playByGame.value = m
                store.playByGame = m
            }
            if (subset == null) lastTick = now
            presence.value = if (subset == null) res else presence.value + res
            error.value = null
            ran(if (subset == null) "presence" else "hot")
            updateWidget()
            return changed
        } catch (e: Exception) {
            if (e.message?.contains("401") == true) logout() else error.value = "Presence: ${e.message}"
            d("presence", "failed: ${e.message}")
            return false
        }
    }

    /** Fast loop for the (max 3) auto-join people so we beat the server filling up. */
    suspend fun refreshHot() {
        val s = settings.value
        if (!s.autoJoin) { hotStatus.value = "off (auto-join switch is off)"; return }
        if (cookie() == null) { hotStatus.value = "needs login"; return }
        val flagged = people.value.filter { it.autoJoin && !it.muted }.take(3)
        if (flagged.isEmpty()) { hotStatus.value = "no flagged people - use Auto-join in a person's menu"; return }
        presenceLock.withLock { doPresence(force = true, subset = flagged.map { it.id }.toSet()) }
        val summary = flagged.joinToString(", ") { p ->
            val pr = presence.value[p.id]
            "${p.displayName}: " + (pr?.event?.let { "in ${it.name}" } ?: if (pr?.online == true) "online" else "offline")
        }
        hotStatus.value = "every ${s.hotWatchSeconds}s - $summary"
        if (summary != lastHotSummary) { lastHotSummary = summary; d("hot", summary) } // only log changes
    }

    /** Guard-railed auto launch. Returns true if the countdown was started. */
    private fun maybeAutoJoin(label: String, placeId: Long, jobId: String?): Boolean {
        val s = settings.value
        if (!s.autoJoin) { d("autojoin", "skipped (master switch is OFF in Settings > Autopilot): $label"); return false }
        val now = System.currentTimeMillis()
        fun skip(why: String): Boolean { d("autojoin", "skipped ($why): $label"); return false }
        if (now - lastAutoJoinAt < s.autoJoinCooldownMin * 60_000L) return skip("cooldown")
        if (inQuietHours()) return skip("quiet hours")
        if (muteAllActive()) return skip("alerts muted")
        if (s.autoJoinSkipIfBusy && me.value?.id?.let { presence.value[it]?.event } != null) return skip("you're already in an event")
        if (!canOverlay(app)) return skip("needs 'Display over other apps'")
        lastAutoJoinAt = now
        d("autojoin", "countdown started: $label")
        addAlert("Auto-joining", label)
        AutoJoin.request(app, label, placeId, jobId, s.autoJoinDelay)
        return true
    }

    fun toggleAutoJoin(id: Long) {
        val turningOn = people.value.firstOrNull { it.id == id }?.autoJoin == false
        setPeople(people.value.map { if (it.id == id) it.copy(autoJoin = !it.autoJoin) else it })
        // Flagging someone is clear intent, so don't leave the master switch off behind their back.
        if (turningOn && !settings.value.autoJoin) {
            updateSettings(settings.value.copy(autoJoin = true))
            d("autojoin", "master switch turned ON because you flagged someone")
        }
    }

    /** Debug: runs the countdown + Roblox launch for the newest game, bypassing the event/guard checks. */
    fun testAutoJoin() {
        val g = games.value.maxByOrNull { it.created }
        if (g == null) { d("autojoin", "test: no games loaded"); return }
        if (!canOverlay(app)) { d("autojoin", "test blocked: needs 'Display over other apps'"); return }
        d("autojoin", "test countdown started")
        AutoJoin.request(app, "[TEST] ${g.name}", g.placeId, null, settings.value.autoJoinDelay)
    }

    /** Best places to play right now (see [Planner]). */
    fun picks(): List<Pick> = Planner.rank(games.value, completion.value, presence.value, people.value, newGameIds.value, events.value)

    private fun addHistory(userId: Long, kind: String, text: String) {
        val l = (history.value + HistEntry(userId, System.currentTimeMillis(), kind, text)).takeLast(1000)
        history.value = l
        store.history = l
    }

    fun tempMute(id: Long, minutes: Int) {
        val m = store.tempMute.toMutableMap()
        m[id] = System.currentTimeMillis() + minutes * 60_000L
        store.tempMute = m
        d("mute", "person $id muted for $minutes min")
    }

    private fun isTempMuted(id: Long) = (store.tempMute[id] ?: 0L) > System.currentTimeMillis()

    // ---------- widget ----------

    private fun updateWidget() {
        val live = people.value.mapNotNull { p -> presence.value[p.id]?.event?.let { "${p.displayName} - ${it.name}" } }
        val txt = when {
            cookie() == null -> "Log in to see who's in events"
            live.isEmpty() -> "No stars or admins in events"
            else -> live.take(4).joinToString("\n")
        }
        val newest = games.value.maxByOrNull { it.created }?.let { "Newest: ${it.name}" } ?: ""
        store.setWidget(txt, newest)
        EventWidget.refresh(app)
    }

    // ---------- alerts ----------

    fun addAlert(title: String, text: String, kind: String = "info") {
        val l = (listOf(AlertEntry(System.currentTimeMillis(), title, text, kind)) + alerts.value).take(500)
        alerts.value = l
        store.alerts = l
    }

    fun clearAlerts() {
        alerts.value = emptyList()
        store.alerts = emptyList()
    }

    // ---------- debug helpers ----------

    fun testNotification() { Notifier.test(app); d("debug", "test notification posted") }

    fun simulateNewGame() {
        val g = games.value.firstOrNull() ?: return
        val fake = GameRef(g.id, "[TEST] ${g.name}", g.placeId)
        addAlert("New event game (test)", fake.name, "game")
        deliver("Test game: ${fake.name}") { Notifier.newGame(app, fake) }
    }

    fun clearLog() { log.value = emptyList() }

    // ---------- backup ----------

    suspend fun exportBackup(passphrase: String): ByteArray = withContext(Dispatchers.Default) {
        BackupCrypto.encrypt(store.exportJson().toString().toByteArray(Charsets.UTF_8), passphrase.toCharArray())
    }

    suspend fun importBackup(blob: ByteArray, passphrase: String) {
        val plain = withContext(Dispatchers.Default) { BackupCrypto.decrypt(blob, passphrase.toCharArray()) }
        store.importJson(JSONObject(String(plain, Charsets.UTF_8)))
        reloadFromStore()
        games.value = store.gamesCache
        ensureService()
        loadAvatars()
        d("backup", "backup restored")
    }

    // ---------- people ----------

    private fun setPeople(l: List<Person>) {
        people.value = l
        store.people = l
    }

    suspend fun loadAvatars(extra: Map<Long, String> = emptyMap()) {
        if (extra.isNotEmpty()) avatars.value = avatars.value + extra
        val need = people.value.map { it.id }.filter { it !in avatars.value }
        if (need.isEmpty()) return
        try {
            avatars.value = avatars.value + Api.headshots(need)
        } catch (e: Exception) { /* cosmetic only */ }
    }

    fun addPerson(p: Person) {
        if (people.value.any { it.id == p.id }) return
        setPeople(people.value + p)
    }

    fun toggleMute(id: Long) = setPeople(people.value.map { if (it.id == id) it.copy(muted = !it.muted) else it })
    fun removePerson(id: Long) = setPeople(people.value.filter { it.id != id })
    fun togglePin(id: Long) = setPeople(people.value.map { if (it.id == id) it.copy(pinned = !it.pinned) else it })

    /** Pinned people are always listed first; moving swaps within the same pinned/unpinned block. */
    fun move(id: Long, delta: Int) {
        val l = people.value.sortedByDescending { it.pinned }.toMutableList()
        val i = l.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j < 0 || j >= l.size || l[i].pinned != l[j].pinned) return
        Collections.swap(l, i, j)
        setPeople(l)
    }

    /** Drag & drop: put [id] where [targetId] currently is (same pinned block only). */
    fun moveTo(id: Long, targetId: Long): Boolean {
        val l = people.value.sortedByDescending { it.pinned }.toMutableList()
        val i = l.indexOfFirst { it.id == id }
        val j = l.indexOfFirst { it.id == targetId }
        if (i < 0 || j < 0 || i == j || l[i].pinned != l[j].pinned) return false
        val x = l.removeAt(i)
        l.add(j, x)
        setPeople(l)
        return true
    }
}

/** A game with fewer than [ENDED_BELOW_PLAYERS] players counts as ended - except for its first couple of hours, while it's still ramping up. */
fun isEnded(g: Game): Boolean {
    if (g.playing >= ENDED_BELOW_PLAYERS) return false
    val ageMs = runCatching { System.currentTimeMillis() - java.time.Instant.parse(g.created).toEpochMilli() }.getOrNull()
    return ageMs == null || ageMs > NEW_GAME_GRACE_MS
}
