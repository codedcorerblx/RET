package com.rbxevents.tracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.rbxevents.tracker.*

/** "Where should I play right now?" - the planner's top pick, with Join / Details / Skip. */
@Composable
fun NextUpCard(onOpen: (Game) -> Unit) {
    val games by Repo.games.collectAsState()
    val comp by Repo.completion.collectAsState()
    val pres by Repo.presence.collectAsState()
    val people by Repo.people.collectAsState()
    val newIds by Repo.newGameIds.collectAsState()
    val zero by Repo.zeroSince.collectAsState()
    val hub by Repo.hub.collectAsState()
    val me by Repo.me.collectAsState()
    val ctx = LocalContext.current
    var skip by remember { mutableIntStateOf(0) }

    val picks = remember(games, comp, pres, people, newIds, zero) { Planner.rank(games, comp, pres, people, newIds, zero) }

    // Badge counts make the ranking much better, so scan once if we have nothing yet.
    LaunchedEffect(me?.id, games.size) {
        if (me != null && games.isNotEmpty() && comp.isEmpty() && !hub.loading && hub.at == 0L) Repo.refreshHub()
    }
    if (picks.isEmpty()) return
    val pick = picks[skip % picks.size]

    RCard {
        Text("Next up", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = pick.game.thumb, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)).background(Rbx.Card)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(pick.game.name, fontWeight = FontWeight.Bold, maxLines = 2)
                Text(pick.reasons.joinToString(" · "), color = Rbx.Sub, fontSize = 12.sp)
            }
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GreenButton(if (pick.starName != null) "Join ${pick.starName}" else "Play") { joinGame(ctx, pick.joinPlaceId, pick.joinJobId) }
            OutlinedButton(onClick = { onOpen(pick.game) }, shape = RoundedCornerShape(8.dp)) { Text("Details") }
            if (picks.size > 1) TextButton(onClick = { skip++ }) { Text("Skip") }
        }
        if (me != null && comp.isEmpty()) {
            Text(if (hub.loading) "Scanning your badges for better picks…" else "Open the badge hub to improve these picks.", color = Rbx.Offline, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}
