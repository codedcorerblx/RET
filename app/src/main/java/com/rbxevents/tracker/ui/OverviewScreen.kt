package com.rbxevents.tracker.ui

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rbxevents.tracker.Repo
import com.rbxevents.tracker.fmtDuration
import com.rbxevents.tracker.joinGame
import com.rbxevents.tracker.openUrl

@Composable
fun OverviewScreen(onLogin: () -> Unit, onHub: () -> Unit, onTimeline: () -> Unit, onOpenGame: (com.rbxevents.tracker.Game) -> Unit) {
    val me by Repo.me.collectAsState()
    val alerts by Repo.alerts.collectAsState()
    val games by Repo.games.collectAsState()
    val people by Repo.people.collectAsState()
    val pres by Repo.presence.collectAsState()
    val av by Repo.avatars.collectAsState()
    val play by Repo.playByGame.collectAsState()
    val err by Repo.error.collectAsState()
    val comp by Repo.completion.collectAsState()
    val upd by Repo.update.collectAsState()
    val ctx = LocalContext.current

    val live = people.filter { pres[it.id]?.event != null }
    val onlineCount = people.count { pres[it.id]?.online == true }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("Overview", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold) }

        upd?.let { u ->
            item {
                RCard(Modifier.clickable { openUrl(ctx, u.apkUrl ?: u.pageUrl) }) {
                    Text("Update available", fontWeight = FontWeight.Bold, color = Rbx.Green)
                    Text("${u.name} - tap to download, then open the file to install over this version.", color = Rbx.Sub, fontSize = 13.sp)
                }
            }
        }

        item {
            RCard {
                val m = me
                if (m != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(m.avatar, 56.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(m.displayName, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("@${m.name}", color = Rbx.Sub, fontSize = 13.sp)
                        }
                    }
                } else {
                    Text("Log in to unlock presence, favorites, badge tracking and play time.", color = Rbx.Sub)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onLogin, shape = MaterialTheme.shapes.small) { Text("Log in with Roblox") }
                }
            }
        }

        item { NextUpCard(onOpenGame) }

        err?.let { e -> item { Text(e, color = Rbx.Red, fontSize = 12.sp) } }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Event games", games.size.toString(), Modifier.weight(1f))
                Stat("In events now", live.size.toString(), Modifier.weight(1f))
                Stat("Online", if (me == null) "–" else onlineCount.toString(), Modifier.weight(1f))
            }
        }

        if (me != null) item {
            RCard(Modifier.clickable { onHub() }) {
                val done = comp.values.sumOf { it.first }
                val tot = comp.values.sumOf { it.second }
                val perfect = comp.values.count { it.first == it.second }
                Text("Badge progress", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                if (tot == 0) Text("Open the badge hub to scan all event games.", color = Rbx.Sub, fontSize = 13.sp)
                else {
                    Text("$done / $tot badges · $perfect games at 100%", color = Rbx.Sub, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                    LinearProgressIndicator(progress = { done.toFloat() / tot }, color = Rbx.Green, trackColor = Rbx.Card, modifier = Modifier.fillMaxWidth().height(8.dp))
                }
                Text("Open badge hub ›", color = Rbx.Blue, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }

        item {
            RCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Notifications, null, tint = Rbx.Blue)
                    Spacer(Modifier.width(8.dp))
                    Text("Notifications", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = onTimeline) { Text("See all") }
                    if (alerts.isNotEmpty()) TextButton(onClick = { Repo.clearAlerts() }) { Text("Clear") }
                }
                if (alerts.isEmpty()) {
                    Text("Nothing yet. New games and stars joining events will show up here.", color = Rbx.Sub, fontSize = 13.sp)
                }
                alerts.take(6).forEach { a ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Text(a.title, fontWeight = FontWeight.SemiBold)
                        Text(a.text, color = Rbx.Sub, fontSize = 13.sp)
                        Text(
                            DateUtils.getRelativeTimeSpanString(a.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
                            color = Rbx.Offline, fontSize = 11.sp
                        )
                    }
                }
            }
        }

        item {
            RCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Schedule, null, tint = Rbx.Green)
                    Spacer(Modifier.width(8.dp))
                    Text("Time in event games", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
                if (me == null) {
                    Text("Log in to start tracking.", color = Rbx.Sub, fontSize = 13.sp)
                } else {
                    Text(fmtDuration(play.values.sum()), fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                    play.entries.sortedByDescending { it.value }.take(3).forEach {
                        Text("${it.key} · ${fmtDuration(it.value)}", color = Rbx.Sub, fontSize = 13.sp)
                    }
                    Text("Counted while Event Tracker is checking presence (roblox has no play-time API).", color = Rbx.Offline, fontSize = 11.sp)
                }
            }
        }

        item { Text("Live now", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        if (live.isEmpty()) {
            item { Text(if (me == null) "Log in to see who's in an event." else "No stars or admins are in an event right now.", color = Rbx.Sub, fontSize = 13.sp) }
        }
        items(live, key = { it.id }) { p ->
            val e = pres[p.id]!!.event!!
            RCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(av[p.id], 44.dp, 2)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.displayName, fontWeight = FontWeight.Bold)
                        Text(e.name, color = Rbx.Green, fontSize = 13.sp, maxLines = 1)
                    }
                    GreenButton("Join") { joinGame(ctx, e.placeId, e.jobId) }
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    RCard(modifier) {
        Text(value, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, color = Rbx.Sub, fontSize = 12.sp, maxLines = 1)
    }
}
