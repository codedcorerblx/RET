package com.rbxevents.tracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.rbxevents.tracker.*

/** Hero banner: "where should I play right now?" with Play / Details / Skip. */
@Composable
fun NextUpCard(onOpen: (Game) -> Unit) {
    val games by Repo.games.collectAsState()
    val comp by Repo.completion.collectAsState()
    val pres by Repo.presence.collectAsState()
    val people by Repo.people.collectAsState()
    val newIds by Repo.newGameIds.collectAsState()
    val events by Repo.events.collectAsState()
    val hub by Repo.hub.collectAsState()
    val me by Repo.me.collectAsState()
    val ctx = LocalContext.current
    var skip by remember { mutableIntStateOf(0) }

    val picks = remember(games, comp, pres, people, newIds, events) { Planner.rank(games, comp, pres, people, newIds, events) }

    // Badge counts make the ranking much better, so scan once if we have nothing yet.
    LaunchedEffect(me?.id, games.size) {
        if (!BuildConfig.LITE && me != null && games.isNotEmpty() && comp.isEmpty() && !hub.loading && hub.at == 0L) Repo.refreshHub()
    }
    if (picks.isEmpty()) return
    val pick = picks[skip % picks.size]
    val shape = RoundedCornerShape(24.dp)

    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(Brush.horizontalGradient(listOf(Rbx.Blue.copy(alpha = 0.55f), Rbx.Surface)))
            .border(1.dp, Rbx.Line, shape).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Pill("NEXT UP", Rbx.Green)
            Text(pick.game.name, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, maxLines = 2, letterSpacing = (-0.4).sp, modifier = Modifier.padding(top = 8.dp))
            Text(pick.reasons.joinToString(" · "), color = Rbx.Sub, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GreenButton(if (pick.starName != null) "Join ${pick.starName}" else "Play") { joinGame(ctx, pick.joinPlaceId, pick.joinJobId) }
                TextButton(onClick = { onOpen(pick.game) }) { Text("Details") }
                if (picks.size > 1) TextButton(onClick = { skip++ }) { Text("Skip") }
            }
            if (me != null && comp.isEmpty()) {
                Text(if (hub.loading) "Scanning your badges for better picks…" else "Open the badge hub to improve these picks.", color = Rbx.Offline, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.width(12.dp))
        RImage(
            model = pick.game.thumb, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(104.dp).clip(RoundedCornerShape(22.dp)).background(Rbx.Card)
        )
    }
}
