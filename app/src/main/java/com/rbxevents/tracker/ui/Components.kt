package com.rbxevents.tracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.rbxevents.tracker.*

/** Roblox-style experience tile: square rounded icon, name, live player count. */
@Composable
fun GameTile(
    g: Game, modifier: Modifier = Modifier, tag: Pair<String, Color>? = null, footnote: String? = null,
    fav: Boolean? = null, onFav: () -> Unit = {}, onClick: () -> Unit
) {
    Column(modifier.clickable(onClick = onClick)) {
        Box {
            RImage(
                model = g.thumb, contentDescription = g.name, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp)).background(Rbx.Card)
            )
            if (tag != null) Pill(tag.first, tag.second, Modifier.align(Alignment.TopStart).padding(8.dp))
            if (fav != null) Box(
                Modifier.align(Alignment.TopEnd).padding(8.dp).size(32.dp).clip(CircleShape)
                    .background(Color(0x99000000)).clickable(onClick = onFav),
                Alignment.Center
            ) {
                Icon(
                    if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "Favorite",
                    tint = if (fav) Rbx.Red else Color.White, modifier = Modifier.size(18.dp)
                )
            }
        }
        Text(g.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(if (g.playing > 0) Rbx.Green else Rbx.Offline))
            Text(" ${fmtCount(g.playing)} playing", color = Rbx.Sub, fontSize = 12.sp)
        }
        if (footnote != null) Text(footnote, color = Rbx.Offline, fontSize = 11.sp, maxLines = 1)
    }
}

/** Wide card for a scheduled in-game event. */
@Composable
fun EventCard(g: Game, e: GameEvent, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val now = System.currentTimeMillis()
    val st = e.state(now)
    Box(modifier.width(250.dp).height(140.dp).clip(RoundedCornerShape(20.dp)).background(Rbx.Card).clickable(onClick = onClick)) {
        RImage(model = e.thumb ?: g.thumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x33000000), Color(0xF2000000)))))
        Pill(
            if (st == 0) "LIVE · ends in ${spanLabel(e.endMs - now)}" else "STARTS IN ${spanLabel(e.startMs - now).uppercase()}",
            if (st == 0) Rbx.Green else Color(0xCC000000), Modifier.align(Alignment.TopStart).padding(10.dp)
        )
        e.kindLabel().takeIf { it.isNotEmpty() }?.let { Pill(it, Color(0xCC000000), Modifier.align(Alignment.TopEnd).padding(10.dp)) }
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            Text(e.title, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(e.subtitle, g.name).filter { it.isNotEmpty() }.joinToString(" · "), color = Color(0xFFD0D3D9), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

fun gameTag(g: Game, events: List<GameEvent>?, isNew: Boolean, ended: Boolean): Pair<String, Color>? {
    val now = System.currentTimeMillis()
    val live = events?.any { it.state(now) == 0 && !it.isUpdate() } == true
    val update = events?.any { it.state(now) == 0 && it.isUpdate() } == true
    val soon = events?.any { it.state(now) == 1 && it.startMs - now < 24 * 3600_000L } == true
    return when {
        live -> "LIVE EVENT" to Rbx.Green
        isNew -> "NEW" to Rbx.Blue
        update -> "UPDATE" to Color(0xFF6D4AFF)
        soon -> "EVENT SOON" to Color(0xFFB7791F)
        ended -> "ENDED?" to Rbx.Offline
        else -> null
    }
}

/** Lite's text-only replacement for a game tile. */
@Composable
fun GameRow(g: Game, tag: Pair<String, Color>?, footnote: String?, fav: Boolean?, onFav: () -> Unit, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(g.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (tag != null) Pill(tag.first, tag.second)
                }
                Text(
                    "${fmtCount(g.playing)} playing" + if (!footnote.isNullOrEmpty()) " · $footnote" else "",
                    color = Rbx.Sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (fav != null) Text(if (fav) "♥" else "♡", color = if (fav) Rbx.Red else Rbx.Offline, fontSize = 22.sp, modifier = Modifier.clickable(onClick = onFav).padding(8.dp))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Rbx.Line))
    }
}
