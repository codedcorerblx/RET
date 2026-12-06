package com.rbxevents.tracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rbxevents.tracker.*
import kotlinx.coroutines.launch
import java.util.Locale

/** Every badge you're still missing across all event games, rarest / easiest first. */
@Composable
fun BadgeHubScreen(onBack: () -> Unit, onLogin: () -> Unit) {
    val me by Repo.me.collectAsState()
    val hub by Repo.hub.collectAsState()
    val games by Repo.games.collectAsState()
    val wish by Repo.wishlist.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableIntStateOf(0) } // 0 rarest, 1 easiest, 2 by game, 3 wishlist

    LaunchedEffect(me?.id) { if (!BuildConfig.LITE && me != null && hub.at == 0L && !hub.loading) Repo.refreshHub() }

    val names = remember(games) { games.associate { it.id to it.name } }
    val total = hub.entries.size
    val done = hub.entries.count { it.badge.awarded }
    val remaining = hub.entries.filter { !it.badge.awarded }
    val perfect = remember(hub) {
        hub.entries.groupBy { it.gameId }.count { (_, l) -> l.isNotEmpty() && l.all { it.badge.awarded } }
    }
    val list = when (mode) {
        0 -> remaining.sortedBy { it.badge.winRate }
        1 -> remaining.sortedByDescending { it.badge.winRate }
        2 -> remaining.sortedBy { names[it.gameId] ?: "" }
        else -> hub.entries.filter { it.badge.id in wish }.sortedBy { it.badge.awarded }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Badge hub", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            IconButton(enabled = me != null && !hub.loading, onClick = { scope.launch { Repo.refreshHub() } }) { Icon(Icons.Filled.Refresh, "Refresh") }
        }
        if (me == null) {
            RCard(Modifier.padding(16.dp)) {
                Text("Log in to see which event badges you're missing.", color = Rbx.Sub)
                TextButton(onClick = onLogin, contentPadding = PaddingValues(0.dp)) { Text("Log in") }
            }
            return@Column
        }
        if (hub.loading) {
            Column(Modifier.padding(16.dp)) {
                Text("Checking badges for ${games.size} games…", color = Rbx.Sub, fontSize = 13.sp)
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
        if (BuildConfig.LITE && hub.at == 0L && !hub.loading) {
            Text("Lite edition: tap the refresh button to scan your badges (one request per game).", color = Rbx.Sub, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        hub.error?.let { Text(it, color = Rbx.Red, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp)) }
        if (total > 0) {
            RCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text("$done / $total badges earned", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { done.toFloat() / total }, color = Rbx.Green, trackColor = Rbx.Card,
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                )
                Text("$perfect games at 100% · ${remaining.size} badges to go", color = Rbx.Sub, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Rarest", "Easiest", "By game", "Wishlist").forEachIndexed { i, l ->
                FilterChip(mode == i, { mode = i }, { Text(l, fontSize = 12.sp) }, colors = chipColors())
            }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            if (list.isEmpty() && !hub.loading) item {
                Text(if (mode == 3) "Star badges in a game page to add them here." else "Nothing left - you've got them all!", color = Rbx.Sub, modifier = Modifier.padding(16.dp))
            }
            items(list, key = { "${it.gameId}-${it.badge.id}" }) { e ->
                val b = e.badge
                Row(
                    Modifier.clickable { openUrl(ctx, "https://www.roblox.com/badges/${b.id}") }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(b.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(names[e.gameId] ?: "Game ${e.gameId}", color = Rbx.Sub, fontSize = 12.sp, maxLines = 1)
                        Text(
                            if (b.awarded) "Earned ${b.awardedDate?.take(10) ?: ""}"
                            else "${String.format(Locale.US, "%.1f", b.winRate * 100)}% of players have it",
                            color = if (b.awarded) Rbx.Green else Rbx.Offline, fontSize = 11.sp
                        )
                    }
                    IconButton(onClick = { Repo.toggleWishlist(b.id) }) {
                        Icon(if (b.id in wish) Icons.Filled.Star else Icons.Outlined.StarBorder, "Wishlist", tint = if (b.id in wish) Color(0xFFFFC928) else Rbx.Offline)
                    }
                }
            }
        }
    }
}
