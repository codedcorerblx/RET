package com.rbxevents.tracker.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rbxevents.tracker.AlertEntry
import com.rbxevents.tracker.Repo
import java.text.DateFormat
import java.util.Date

/** One chronological feed of everything the app noticed: new games, star joins, badges earned. */
@Composable
fun TimelineScreen(onBack: () -> Unit) {
    val alerts by Repo.alerts.collectAsState()
    var kind by remember { mutableStateOf("all") }
    val dayFmt = remember { DateFormat.getDateInstance(DateFormat.FULL) }
    val timeFmt = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }

    // Interleave day headers (String) with entries.
    val rows = remember(alerts, kind) {
        val out = mutableListOf<Any>()
        var lastDay = ""
        alerts.filter { kind == "all" || it.kind == kind }.forEach {
            val d = dayFmt.format(Date(it.time))
            if (d != lastDay) { out.add(d); lastDay = d }
            out.add(it)
        }
        out
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Timeline", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            if (alerts.isNotEmpty()) TextButton(onClick = { Repo.clearAlerts() }) { Text("Clear") }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("all" to "All", "game" to "Games", "star" to "Stars", "badge" to "Badges").forEach { (k, l) ->
                FilterChip(kind == k, { kind = k }, { Text(l) }, colors = chipColors())
            }
        }
        if (rows.isEmpty()) {
            Text("Nothing here yet. New games, stars joining events and badges you earn will be listed.", color = Rbx.Sub, modifier = Modifier.padding(16.dp))
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(rows) { r ->
                if (r is String) {
                    Text(r, color = Rbx.Sub, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                } else if (r is AlertEntry) {
                    val (icon, tint) = when (r.kind) {
                        "game" -> Icons.Filled.SportsEsports to Rbx.Blue
                        "star" -> Icons.Filled.Star to Rbx.Green
                        "badge" -> Icons.Filled.EmojiEvents to androidx.compose.ui.graphics.Color(0xFFFFC928)
                        else -> Icons.Filled.Info to Rbx.Offline
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(r.text, color = Rbx.Sub, fontSize = 12.sp)
                        }
                        Text(timeFmt.format(Date(r.time)), color = Rbx.Offline, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
