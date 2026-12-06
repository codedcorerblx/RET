package com.rbxevents.tracker.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rbxevents.tracker.BuildConfig
import com.rbxevents.tracker.Repo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DebugScreen() {
    val log by Repo.log.collectAsState()
    val last by Repo.lastRun.collectAsState()
    val eff by Repo.effective.collectAsState()
    val running by Repo.serviceRunning.collectAsState()
    val overlayOn by Repo.overlayRunning.collectAsState()
    val hot by Repo.hotStatus.collectAsState()
    val s by Repo.settings.collectAsState()
    val me by Repo.me.collectAsState()
    val games by Repo.games.collectAsState()
    val people by Repo.people.collectAsState()
    val pres by Repo.presence.collectAsState()
    val watch by Repo.watch.collectAsState()
    val err by Repo.error.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); tick++ } }

    fun ago(k: String): String {
        val t = last[k] ?: return "never"
        val sec = (System.currentTimeMillis() - t) / 1000
        return if (sec < 120) "${sec}s ago" else "${sec / 60}m ago"
    }
    val clock = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    val mono = FontFamily.Monospace

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Debug", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold) }
        item {
            RCard {
                SectionTitle("Status")
                val rl = Repo.rateLimitSeconds().also { tick }
                val lines = listOf(
                    "Edition" to (if (BuildConfig.LITE) "Lite (-LT)" else "Full"),
                    "Monitor service" to (if (running) "running" else "stopped"),
                    "Auto-join" to (if (s.autoJoin) "ON (${people.count { it.autoJoin }} people, ${s.autoJoinDelay}s countdown)" else "off"),
                    "Hot watch" to hot,
                    "Floating bubble" to (if (overlayOn) "showing" else "off"),
                    "Logged in" to (me?.let { "yes (@${it.name})" } ?: "no"),
                    "Rate limit" to (if (rl > 0) "PAUSED ${rl}s" else "ok"),
                    "Games cached" to games.size.toString(),
                    "People tracked" to "${people.size} (${pres.values.count { it.online }} online, ${pres.values.count { it.event != null }} in events)",
                    "Per-game watches" to watch.size.toString(),
                    "Digest queue" to Repo.pendingCount().toString(),
                    "Quiet hours now" to (if (Repo.inQuietHours()) "yes" else "no"),
                    "Last error" to (err ?: "-"),
                )
                lines.forEach { (k, v) ->
                    Row { Text(k, color = Rbx.Sub, fontSize = 13.sp, modifier = Modifier.weight(1f)); Text(v, fontSize = 13.sp, modifier = Modifier.weight(1.4f)) }
                }
            }
        }
        item {
            RCard {
                SectionTitle("Loops")
                listOf(
                    Triple("New-game check", "newCheck", "games"),
                    Triple("Presence", "presence", "presence"),
                    Triple("Hot watch", "hot", ""),
                    Triple("Game stats", "games", ""),
                    Triple("Game events", "events", ""),
                    Triple("Badges", "badges", ""),
                    Triple("Badge hub", "hub", ""),
                ).forEach { (label, key, effKey) ->
                    val iv = if (effKey.isNotEmpty()) eff[effKey]?.let { " · every ${it}s" } ?: "" else ""
                    Row { Text(label, color = Rbx.Sub, fontSize = 13.sp, modifier = Modifier.weight(1f)); Text(ago(key) + iv, fontSize = 13.sp, modifier = Modifier.weight(1.4f)) }
                }
                Text(
                    "Base intervals: games ${s.gamesInterval}s, presence ${s.presenceInterval}s. Smart polling is ${if (s.smartPolling) "on (intervals stretch while idle)" else "off"}.",
                    color = Rbx.Offline, fontSize = 11.sp
                )
            }
        }
        item {
            RCard {
                SectionTitle("Actions")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { scope.launch { Repo.refreshGames() } }) { Text("Fetch games") }
                    OutlinedButton(onClick = { scope.launch { runCatching { Repo.checkNewGames() } } }) { Text("Check new") }
                    OutlinedButton(onClick = { scope.launch { Repo.refreshPresence(force = true) } }) { Text("Presence") }
                    OutlinedButton(onClick = { scope.launch { runCatching { Repo.checkBadges() } } }) { Text("Badges") }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { Repo.testNotification() }) { Text("Test notification") }
                    OutlinedButton(onClick = { Repo.simulateNewGame() }) { Text("Fake new game") }
                    OutlinedButton(onClick = { Repo.flushDigest() }) { Text("Flush digest") }
                    OutlinedButton(onClick = { Repo.testAutoJoin() }) { Text("Test auto-join") }
                    OutlinedButton(onClick = { Repo.ensureService() }) { Text("Restart service") }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("Log (${log.size})")
                Spacer(Modifier.weight(1f))
                TextButton(onClick = {
                    val text = log.joinToString("\n") { "${clock.format(Date(it.t))} [${it.tag}] ${it.msg}" }
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("log", text))
                }) { Text("Copy") }
                TextButton(onClick = { Repo.clearLog() }) { Text("Clear") }
            }
        }
        items(log.asReversed().take(150)) { l ->
            Text(
                "${clock.format(Date(l.t))} [${l.tag}] ${l.msg}", fontFamily = mono, fontSize = 11.sp,
                color = if (l.msg.contains("FAIL", true) || l.msg.contains("failed", true) || l.tag == "rate") Rbx.Red else Rbx.Sub
            )
        }
    }
}
