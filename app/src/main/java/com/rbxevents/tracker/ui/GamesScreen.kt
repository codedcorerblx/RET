package com.rbxevents.tracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rbxevents.tracker.*
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

/** "3d", "5h", "just now" since an ISO timestamp. */
fun ageLabel(iso: String): String {
    if (iso.isBlank()) return ""
    return runCatching {
        val d = Duration.between(Instant.parse(iso), Instant.now())
        when {
            d.toDays() >= 30 -> "${d.toDays() / 30}mo"
            d.toDays() >= 1 -> "${d.toDays()}d"
            d.toHours() >= 1 -> "${d.toHours()}h"
            else -> "new"
        }
    }.getOrDefault("")
}

/** "Discover": search, filter pills, a scheduled-events carousel and a grid of experience tiles. */
@Composable
fun GamesScreen(onOpen: (Game) -> Unit, onHub: () -> Unit) {
    val games by Repo.games.collectAsState()
    val loading by Repo.gamesLoading.collectAsState()
    val favs by Repo.favorites.collectAsState()
    val me by Repo.me.collectAsState()
    val err by Repo.error.collectAsState()
    val offline by Repo.offline.collectAsState()
    val newIds by Repo.newGameIds.collectAsState()
    val comp by Repo.completion.collectAsState()
    val events by Repo.events.collectAsState()
    val scope = rememberCoroutineScope()
    val compact = imagesOff()
    var q by remember { mutableStateOf("") }
    var sort by remember { mutableIntStateOf(0) }
    var src by remember { mutableIntStateOf(0) } // 0 all, 1 event group, 2 Live on Roblox
    var onlyFav by remember { mutableStateOf(false) }
    var activeOnly by remember { mutableStateOf(false) }

    val list = remember(games, q, sort, src, onlyFav, activeOnly, favs) {
        val f = games.filter {
            it.name.contains(q, true) && (!onlyFav || it.id in favs) && (!activeOnly || !isEnded(it)) &&
                (src == 0 || (src == 1 && it.source == "event") || (src == 2 && it.source == "live"))
        }
        when (sort) {
            1 -> f.sortedByDescending { it.playing }
            2 -> f.sortedBy { it.name.lowercase() }
            else -> f.sortedByDescending { it.created }
        }
    }
    val feed = remember(events, games) { Repo.eventFeed() }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ScreenTitle("Discover") {
            IconButton(onClick = onHub) { Icon(Icons.Filled.EmojiEvents, "Badge hub") }
            IconButton(onClick = { scope.launch { Repo.refreshGames(); Repo.refreshEvents(batch = 15); Repo.loadFavorites() } }) {
                Icon(Icons.Filled.Refresh, "Refresh")
            }
        }
        if (offline && games.isNotEmpty()) {
            Text("Offline - showing saved data", color = Rbx.Red, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp))
        }
        OutlinedTextField(
            value = q, onValueChange = { q = it }, singleLine = true,
            placeholder = { Text("Search ${games.size} games") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            shape = RoundedCornerShape(50),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Rbx.Card, unfocusedContainerColor = Rbx.Card,
                focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "Event games", "Live on Roblox").forEachIndexed { i, l -> FilterChip(src == i, { src = i }, { Text(l) }) }
            Spacer(Modifier.width(6.dp))
            listOf("Newest", "Most played", "A-Z").forEachIndexed { i, l -> FilterChip(sort == i, { sort = i }, { Text(l) }) }
            Spacer(Modifier.width(6.dp))
            FilterChip(activeOnly, { activeOnly = !activeOnly }, { Text("Active only") })
            if (me != null) FilterChip(onlyFav, { onlyFav = !onlyFav }, { Text("Favorites") })
        }
        if (loading && games.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), Alignment.Center) { CircularProgressIndicator() }
        } else if (games.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), Alignment.Center) { Text(err ?: "No games found", color = Rbx.Sub) }
        }
        if (games.isNotEmpty()) LazyVerticalGrid(
            if (compact) GridCells.Fixed(1) else GridCells.Adaptive(150.dp), modifier = Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            if (feed.isNotEmpty() && q.isBlank()) item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Text("Events happening in games", fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold, fontSize = 18.sp, modifier = Modifier.padding(bottom = 8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(feed.take(14), key = { "${it.first.id}-${it.second.id}" }) { (g, e) -> EventCard(g, e) { onOpen(g) } }
                    }
                }
            }
            items(list, key = { it.id }) { g ->
                val c = comp[g.id]
                val foot = buildList {
                    if (g.source == "live") add("Live on Roblox")
                    c?.let { add(if (it.first == it.second) "✓ all ${it.second} badges" else "${it.first}/${it.second} badges") }
                    ageLabel(g.created).takeIf { it.isNotEmpty() }?.let { add("added $it ago") }
                }.joinToString(" · ")
                val tag = gameTag(g, events[g.id], g.id in newIds, isEnded(g))
                val favState = if (me != null) g.id in favs else null
                val toggleFav = { scope.launch { Repo.setFavorite(g.id, g.id !in favs); Unit }; Unit }
                if (compact) GameRow(g, tag, foot, favState, toggleFav) { onOpen(g) }
                else GameTile(g, tag = tag, footnote = foot, fav = favState, onFav = toggleFav) { onOpen(g) }
            }
        }
    }
}
