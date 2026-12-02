package com.rbxevents.tracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.rbxevents.tracker.Game
import com.rbxevents.tracker.Repo
import com.rbxevents.tracker.fmtCount
import kotlinx.coroutines.launch

@Composable
fun GamesScreen(onOpen: (Game) -> Unit) {
    val games by Repo.games.collectAsState()
    val loading by Repo.gamesLoading.collectAsState()
    val favs by Repo.favorites.collectAsState()
    val me by Repo.me.collectAsState()
    val err by Repo.error.collectAsState()
    val newIds by Repo.newGameIds.collectAsState()
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    var sort by remember { mutableIntStateOf(0) }
    var onlyFav by remember { mutableStateOf(false) }

    val list = remember(games, q, sort, onlyFav, favs) {
        val f = games.filter { it.name.contains(q, true) && (!onlyFav || it.id in favs) }
        when (sort) {
            1 -> f.sortedByDescending { it.playing }
            2 -> f.sortedBy { it.name.lowercase() }
            else -> f
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ScreenTitle("Event Games") {
            IconButton(onClick = { scope.launch { Repo.refreshGames(); Repo.loadFavorites() } }) {
                Icon(Icons.Filled.Refresh, "Refresh")
            }
        }
        OutlinedTextField(
            value = q, onValueChange = { q = it }, singleLine = true,
            placeholder = { Text("Search event games") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(24.dp)
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Newest", "Most played", "A–Z").forEachIndexed { i, l ->
                FilterChip(sort == i, { sort = i }, { Text(l) }, colors = chipColors())
            }
            if (me != null) FilterChip(onlyFav, { onlyFav = !onlyFav }, { Text("Favorites") }, colors = chipColors())
        }
        if (loading && games.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), Alignment.Center) { CircularProgressIndicator() }
        } else if (games.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), Alignment.Center) { Text(err ?: "No games found", color = Rbx.Sub) }
        }
        if (games.isNotEmpty()) LazyVerticalGrid(
            GridCells.Adaptive(150.dp), modifier = Modifier.weight(1f), contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(list, key = { it.id }) { g ->
                Column(Modifier.clickable { onOpen(g) }) {
                    Box {
                        AsyncImage(
                            model = g.thumb, contentDescription = g.name, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(Rbx.Card)
                        )
                        if (g.id in newIds) Text(
                            "NEW", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(6.dp))
                                .background(Rbx.Blue).padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                        if (me != null) {
                            val fav = g.id in favs
                            Box(
                                Modifier.align(Alignment.TopEnd).padding(6.dp).size(30.dp).clip(CircleShape)
                                    .background(Color(0x99000000))
                                    .clickable { scope.launch { Repo.setFavorite(g.id, !fav) } },
                                Alignment.Center
                            ) {
                                Icon(
                                    if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "Favorite",
                                    tint = if (fav) Rbx.Red else Color.White, modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    Text(g.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Person, null, tint = Rbx.Sub, modifier = Modifier.size(14.dp))
                        Text(" ${fmtCount(g.playing)} playing", color = Rbx.Sub, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
