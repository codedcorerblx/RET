package com.rbxevents.tracker.ui

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rbxevents.tracker.*

/** "Home": greeting, friends row with live rings, next-up hero, events, new games, progress, alerts. */
@Composable
fun OverviewScreen(
    onLogin: () -> Unit, onHub: () -> Unit, onTimeline: () -> Unit,
    onOpenGame: (Game) -> Unit, onOpenPeople: () -> Unit, onOpenGames: () -> Unit
) {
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
    val events by Repo.events.collectAsState()
    val newIds by Repo.newGameIds.collectAsState()
    val ctx = LocalContext.current
    val compact = imagesOff()

    val live = people.filter { pres[it.id]?.event != null }
    val onlineCount = people.count { pres[it.id]?.online == true }
    val feed = remember(events, games) { Repo.eventFeed() }
    val newest = remember(games) { games.sortedByDescending { it.created }.take(12) }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 28.dp)) {
        // ---- header ----
        item {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val m = me
                if (m != null) Avatar(m.avatar, 46.dp)
                else Box(Modifier.size(46.dp).clip(CircleShape).background(Rbx.Blue), Alignment.Center) { Icon(Icons.Filled.EmojiEvents, null, tint = androidx.compose.ui.graphics.Color.White) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (m != null) "Welcome back" else "Event Tracker", color = Rbx.Sub, fontSize = 12.sp)
                    Text(m?.displayName ?: "Not logged in", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (m == null) GreenButton("Log in", onClick = onLogin)
                IconButton(onClick = onHub) { Icon(Icons.Filled.EmojiEvents, "Badge hub") }
                IconButton(onClick = onTimeline) {
                    Box {
                        Icon(Icons.Filled.Notifications, "Timeline")
                        if (alerts.isNotEmpty()) Box(Modifier.align(Alignment.TopEnd).size(9.dp).clip(CircleShape).background(Rbx.Red))
                    }
                }
            }
        }

        upd?.let { u ->
            item {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    RCard(Modifier.clickable { openUrl(ctx, u.apkUrl ?: u.pageUrl) }) {
                        Text("Update available", fontWeight = FontWeight.ExtraBold, color = Rbx.Green)
                        Text("${u.name} - tap to download, then open the file to install over this version.", color = Rbx.Sub, fontSize = 13.sp)
                    }
                }
            }
        }

        // ---- friends row ----
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(people.sortedByDescending { it.pinned }, key = { it.id }) { p ->
                    val pr = pres[p.id]
                    val ev = pr?.event
                    val status = if (pr == null) null else if (ev != null) 2 else if (pr.online) 1 else 0
                    Column(
                        Modifier.width(64.dp).clickable { if (ev != null) joinGame(ctx, ev.placeId, ev.jobId) else onOpenPeople() },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Avatar(av[p.id], 60.dp, status)
                        Text(p.displayName, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (ev != null) Rbx.Green else Rbx.Sub, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }

        err?.let { e -> item { Text(e, color = Rbx.Red, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp)) } }

        // ---- hero ----
        item { Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { NextUpCard(onOpenGame) } }

        // ---- events ----
        if (feed.isNotEmpty()) {
            item { SectionHeader("Events") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(feed.take(14), key = { "${it.first.id}-${it.second.id}" }) { (g, e) -> EventCard(g, e) { onOpenGame(g) } }
                }
            }
        }

        // ---- new & trending ----
        if (newest.isNotEmpty()) {
            item { SectionHeader("New games", "See all", onOpenGames) }
            if (compact) items(newest.take(6), key = { "row-${it.id}" }) { g ->
                Box(Modifier.padding(horizontal = 16.dp)) {
                    GameRow(g, gameTag(g, events[g.id], g.id in newIds, isEnded(g)), if (g.source == "live") "Live on Roblox" else null, null, {}) { onOpenGame(g) }
                }
            } else item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(newest, key = { it.id }) { g ->
                        GameTile(
                            g, Modifier.width(140.dp), gameTag(g, events[g.id], g.id in newIds, isEnded(g)),
                            if (g.source == "live") "Live on Roblox" else null
                        ) { onOpenGame(g) }
                    }
                }
            }
        }

        // ---- who's in an event ----
        if (live.isNotEmpty()) {
            item { SectionHeader("In events now") }
            items(live, key = { "live-${it.id}" }) { p ->
                val e = pres[p.id]!!.event!!
                Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    RCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(av[p.id], 48.dp, 2)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.displayName, fontWeight = FontWeight.ExtraBold)
                                Text(e.name, color = Rbx.Green, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            GreenButton("Join") { joinGame(ctx, e.placeId, e.jobId) }
                        }
                    }
                }
            }
        }

        // ---- stats ----
        item {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Games", games.size.toString(), Modifier.weight(1f))
                Stat("In events", live.size.toString(), Modifier.weight(1f))
                Stat("Online", if (me == null) "–" else onlineCount.toString(), Modifier.weight(1f))
            }
        }

        // ---- badge progress ----
        if (me != null) item {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                RCard(Modifier.clickable { onHub() }) {
                    val done = comp.values.sumOf { it.first }
                    val tot = comp.values.sumOf { it.second }
                    val perfect = comp.values.count { it.first == it.second }
                    Text("Badge progress", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                    if (tot == 0) Text("Open the badge hub to scan all event games.", color = Rbx.Sub, fontSize = 13.sp)
                    else {
                        Text("$done / $tot badges · $perfect games at 100%", color = Rbx.Sub, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
                        LinearProgressIndicator(
                            progress = { done.toFloat() / tot }, color = Rbx.Green, trackColor = Rbx.Card,
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                        )
                    }
                }
            }
        }

        // ---- play time ----
        item {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                RCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Schedule, null, tint = Rbx.Green)
                        Spacer(Modifier.width(8.dp))
                        Text("Time in event games", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                    }
                    if (me == null) Text("Log in to start tracking.", color = Rbx.Sub, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    else {
                        Text(fmtDuration(play.values.sum()), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 6.dp))
                        play.entries.sortedByDescending { it.value }.take(3).forEach {
                            Text("${it.key} · ${fmtDuration(it.value)}", color = Rbx.Sub, fontSize = 13.sp)
                        }
                        Text("Counted while Event Tracker is checking presence (Roblox has no play-time API).", color = Rbx.Offline, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }

        // ---- recent alerts ----
        item {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                RCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Recent alerts", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = onTimeline) { Text("See all") }
                        if (alerts.isNotEmpty()) TextButton(onClick = { Repo.clearAlerts() }) { Text("Clear") }
                    }
                    if (alerts.isEmpty()) Text("Nothing yet. New games and stars joining events will show up here.", color = Rbx.Sub, fontSize = 13.sp)
                    alerts.take(4).forEach { a ->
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
