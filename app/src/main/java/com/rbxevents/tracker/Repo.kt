package com.rbxevents.tracker

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Calendar
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Collections

/** Process-wide state shared by the UI and the background service. */
object Repo {
    private var inited = false
    private lateinit var app: Context
    lateinit var store: Store
    private lateinit var vault: CookieVault

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val games = MutableStateFlow<List<Game>>(emptyList())
    val gamesLoading = MutableStateFlow(false)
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

    private val presenceLock = Mutex()
    private var lastPresenceAt = 0L
    private var lastTick = 0L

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
        people.value = store.people
        alerts.value = store.alerts
        settings.value = store.settings()
        playByGame.value = store.playByGame
        newGameIds.value = store.newIds
    }

    fun cookie(): String? = vault.get()

    // ---------- account ----------

    suspend fun login(cookieValue: String) {
        vault.put(cookieValue)
        fetchMe()
        refreshPresence(force = true)
    }

    fun logout() {
        vault.clear()
        store.me = null
        me.value = null
        favorites.value = emptySet()
        presence.value = emptyMap()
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
        loadAvatars()
        ensureService()
    }

    fun ensureService() {
        val s = settings.value
        val i = Intent(app, MonitorService::class.java)
        runCatching {
            if (s.notifyNewGames || s.notifyStars) app.startForegroundService(i) else app.stopService(i)
        }
    }

    fun updateSettings(s: AppSettings) {
        settings.value = s
        store.save(s)
        ensureService()
    }

    // ---------- games ----------

    suspend fun refreshGames() {
        gamesLoading.value = true
        try {
            val g = Api.games()
            games.value = g
            store.cachedGames = g.map { GameRef(it.id, it.name, it.placeId) }
            // First ever run: remember everything that exists so we only alert on games added later.
            if (!store.seeded && g.isNotEmpty()) {
                store.knownGames = g.map { it.id }.toSet()
                store.seeded = true
            }
            error.value = null
        } catch (e: Exception) {
            error.value = e.message
        } finally {
            gamesLoading.value = false
        }
    }

    /** Cheap background check: lists the group's games and alerts on ids we haven't seen. */
    suspend fun checkNewGames() {
        val (all, new) = Api.checkNew(store.knownGames)
        if (!store.seeded) {
            store.knownGames = all.map { it.id }.toSet()
            store.seeded = true
            store.cachedGames = all
            return
        }
        store.cachedGames = all
        if (new.isEmpty()) return
        store.knownGames = store.knownGames + new.map { it.id }
        newGameIds.value = newGameIds.value + new.map { it.id }
        store.newIds = newGameIds.value
        new.forEach {
            addAlert("New event game", it.name)
            if (settings.value.notifyNewGames && !inQuietHours()) Notifier.newGame(app, it)
        }
        refreshGames()
    }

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

    // ---------- presence ----------

    suspend fun refreshPresence(force: Boolean = false) = presenceLock.withLock { doPresence(force) }

    private suspend fun doPresence(force: Boolean) {
        val c = cookie() ?: return
        val s = settings.value
        val now = System.currentTimeMillis()
        if (!force && now - lastPresenceAt < s.presenceInterval * 800L) return
        val myId = me.value?.id
        val ids = (people.value.map { it.id } + listOfNotNull(myId)).distinct()
        if (ids.isEmpty()) return
        try {
            val res = Api.presence(c, ids, store.cachedGames)
            lastPresenceAt = System.currentTimeMillis()
            val prev = presence.value

            if (prev.isNotEmpty()) {
                for (p in people.value) {
                    if (p.muted) continue
                    val n = res[p.id]?.event ?: continue
                    val o = prev[p.id]?.event
                    if (o == null || o.gameId != n.gameId) {
                        addAlert("${p.displayName} joined an event", n.name)
                        if (s.notifyStars && !inQuietHours()) Notifier.starJoined(app, p, n)
                    }
                }
            }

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
            lastTick = now
            presence.value = res
            error.value = null
        } catch (e: Exception) {
            if (e.message?.contains("401") == true) logout() else error.value = "Presence: ${e.message}"
        }
    }

    fun inQuietHours(): Boolean {
        val s = settings.value
        if (!s.quietEnabled) return false
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return if (s.quietStart <= s.quietEnd) h in s.quietStart until s.quietEnd else h >= s.quietStart || h < s.quietEnd
    }

    fun markSeen(gameId: Long) {
        if (gameId !in newGameIds.value) return
        newGameIds.value = newGameIds.value - gameId
        store.newIds = newGameIds.value
    }

    // ---------- backup ----------

    suspend fun exportBackup(passphrase: String): ByteArray = withContext(Dispatchers.Default) {
        BackupCrypto.encrypt(store.exportJson().toString().toByteArray(Charsets.UTF_8), passphrase.toCharArray())
    }

    suspend fun importBackup(blob: ByteArray, passphrase: String) {
        val plain = withContext(Dispatchers.Default) { BackupCrypto.decrypt(blob, passphrase.toCharArray()) }
        store.importJson(JSONObject(String(plain, Charsets.UTF_8)))
        settings.value = store.settings()
        people.value = store.people
        alerts.value = store.alerts
        playByGame.value = store.playByGame
        newGameIds.value = store.newIds
        ensureService()
        loadAvatars()
    }

    // ---------- alerts ----------

    fun addAlert(title: String, text: String) {
        val l = (listOf(AlertEntry(System.currentTimeMillis(), title, text)) + alerts.value).take(50)
        alerts.value = l
        store.alerts = l
    }

    fun clearAlerts() {
        alerts.value = emptyList()
        store.alerts = emptyList()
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
}
