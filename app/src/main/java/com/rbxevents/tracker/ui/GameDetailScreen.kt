package com.rbxevents.tracker.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.rbxevents.tracker.*
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun GameDetailScreen(game: Game, onBack: () -> Unit, onLogin: () -> Unit) {
    val me by Repo.me.collectAsState()
    val favs by Repo.favorites.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var badges by remember { mutableStateOf<List<Badge>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableIntStateOf(0) } // 0 all, 1 remaining, 2 done
    var expanded by remember { mutableStateOf(false) }
    val wish by Repo.wishlist.collectAsState()
    val watch by Repo.watch.collectAsState()
    val zero by Repo.zeroSince.collectAsState()
    var media by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(game.id) { media = runCatching { Api.media(game.id) }.getOrDefault(emptyList()) }

    LaunchedEffect(game.id, me?.id) {
        badges = null; err = null
        try { badges = Api.badges(game.id, me?.id) } catch (e: Exception) { err = e.message }
    }

    val fav = game.id in favs
    val b = badges
    val done = b?.count { it.awarded } ?: 0
    val shown = (when (filter) { 1 -> b?.filter { !it.awarded }; 2 -> b?.filter { it.awarded }; else -> b } ?: emptyList())
        .sortedByDescending { it.id in wish } // wishlisted first (stable)

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "${game.name} https://www.roblox.com/games/${game.placeId}")
                    ctx.startActivity(Intent.createChooser(send, null))
                }) { Icon(Icons.Filled.Share, "Share") }
            }
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = game.thumb, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(120.dp).clip(RoundedCornerShape(16.dp)).background(Rbx.Card)
                )
                Spacer(Modifier.width(14.dp))
                Text(game.name, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        }
        item {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GreenButton("▶  Play", Modifier.weight(1f).height(48.dp)) { joinGame(ctx, game.placeId) }
                FilledTonalIconButton(
                    onClick = { if (me == null) onLogin() else scope.launch { Repo.setFavorite(game.id, !fav) } },
                    modifier = Modifier.size(48.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Rbx.Card)
                ) {
                    Icon(if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "Favorite", tint = if (fav) Rbx.Red else Rbx.Text)
                }
            }
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Mini("Playing", fmtCount(game.playing), Modifier.weight(1f))
                Mini("Visits", fmtCount(game.visits), Modifier.weight(1f))
                Mini("Favorites", fmtCount(game.favorites), Modifier.weight(1f))
            }
        }
        item {
            val age = ageLabel(game.created)
            val note = buildString {
                if (age.isNotEmpty()) append("Added ${game.created.take(10)} ($age ago)")
                if (isEnded(zero, game.id)) append("  ·  probably ended (0 players for 6h+)")
            }
            if (note.isNotEmpty()) Text(note, color = Rbx.Offline, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        }
        if (media.isNotEmpty()) item {
            LazyRow(contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(media) { url ->
                    AsyncImage(
                        model = url, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.height(130.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(Rbx.Card)
                    )
                }
            }
        }
        item {
            val w = watch[game.id]
            var minTxt by remember(game.id) { mutableStateOf((w?.first ?: 0).toString()) }
            RCard(Modifier.padding(horizontal = 16.dp)) {
                SectionTitle("Alerts for this game")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Alert when players reach", Modifier.weight(1f))
                    OutlinedTextField(
                        minTxt, { minTxt = it; Repo.setWatch(game.id, it.toIntOrNull() ?: 0, w?.second == true) },
                        singleLine = true, modifier = Modifier.width(96.dp), placeholder = { Text("off") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Alert when a star/admin joins", Modifier.weight(1f))
                    Switch(w?.second == true, { Repo.setWatch(game.id, w?.first ?: 0, it) })
                }
                Text("0 or empty = off. Works in the background while the monitor is running.", color = Rbx.Offline, fontSize = 11.sp)
            }
        }
        if (game.description.isNotBlank()) item {
            Column(Modifier.padding(16.dp)) {
                Text(game.description, color = Rbx.Sub, fontSize = 14.sp, maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(0.dp)) { Text(if (expanded) "Show less" else "Read more") }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                SectionTitle("Badges")
                Text("Tap a badge to open its Roblox page", color = Rbx.Offline, fontSize = 11.sp, modifier = Modifier.padding(bottom = 6.dp))
                when {
                    err != null -> Text("Couldn't load badges: $err", color = Rbx.Red, fontSize = 13.sp)
                    b == null -> CircularProgressIndicator(Modifier.size(24.dp))
                    b.isEmpty() -> Text("This game has no badges.", color = Rbx.Sub)
                    else -> {
                        if (me == null) {
                            Text("Log in to see which badges you already own.", color = Rbx.Sub, fontSize = 13.sp)
                            TextButton(onClick = onLogin, contentPadding = PaddingValues(0.dp)) { Text("Log in") }
                        } else {
                            Text("$done / ${b.size} earned · ${b.size - done} remaining", fontSize = 14.sp)
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { done.toFloat() / b.size }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                color = Rbx.Green, trackColor = Rbx.Card
                            )
                        }
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("All", "Remaining", "Done").forEachIndexed { i, l ->
                                FilterChip(filter == i, { filter = i }, { Text(l) }, colors = chipColors())
                            }
                        }
                    }
                }
            }
        }
        items(shown, key = { it.id }) { bd ->
            Row(
                Modifier.clickable { openUrl(ctx, "https://www.roblox.com/badges/${bd.id}") }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = bd.icon, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Rbx.Card)
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(bd.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(bd.description, color = Rbx.Sub, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val sub = if (bd.awarded) "Earned ${bd.awardedDate?.take(10) ?: ""}"
                    else "${String.format(Locale.US, "%.1f", bd.winRate * 100)}% of players have it"
                    Text(sub, color = if (bd.awarded) Rbx.Green else Rbx.Offline, fontSize = 11.sp)
                }
                IconButton(onClick = { Repo.toggleWishlist(bd.id) }) {
                    Icon(if (bd.id in wish) Icons.Filled.Star else Icons.Outlined.StarBorder, "Wishlist", tint = if (bd.id in wish) Color(0xFFFFC928) else Rbx.Offline)
                }
                if (bd.awarded) Icon(Icons.Filled.CheckCircle, "Earned", tint = Rbx.Green)
            }
        }
    }
}

@Composable
private fun Mini(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(Rbx.Surface).padding(10.dp)) {
        Text(value, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
        Text(label, color = Rbx.Sub, fontSize = 11.sp)
    }
}
