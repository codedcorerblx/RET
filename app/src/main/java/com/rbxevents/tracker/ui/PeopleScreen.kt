package com.rbxevents.tracker.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rbxevents.tracker.Person
import com.rbxevents.tracker.Repo
import com.rbxevents.tracker.joinGame

@Composable
fun PeopleScreen(onAdd: () -> Unit, onLogin: () -> Unit) {
    val people by Repo.people.collectAsState()
    val pres by Repo.presence.collectAsState()
    val av by Repo.avatars.collectAsState()
    val me by Repo.me.collectAsState()
    val ctx = LocalContext.current
    val shown = remember(people) { people.sortedByDescending { it.pinned } } // stable: pinned first

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ScreenTitle("Stars & Admins") {
            IconButton(onClick = onAdd) { Icon(Icons.Filled.PersonAdd, "Add people") }
        }
        if (me == null) {
            RCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Roblox only shares presence with logged-in users.", color = Rbx.Sub, fontSize = 13.sp)
                TextButton(onClick = onLogin, contentPadding = PaddingValues(0.dp)) { Text("Log in") }
            }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { p ->
                val pr = pres[p.id]
                val ev = pr?.event
                val status = when { ev != null -> 2; pr?.online == true -> 1; else -> 0 }
                RCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(av[p.id], 48.dp, if (pr == null) null else status)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (p.pinned) Icon(Icons.Filled.PushPin, null, tint = Rbx.Blue, modifier = Modifier.size(14.dp))
                                Text(p.displayName, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            Text(
                                when (p.role) { "STAR" -> "Star"; "ADMIN" -> "Admin"; else -> "Added" } +
                                    if (p.name != p.displayName) " · @${p.name}" else "",
                                color = Rbx.Sub, fontSize = 12.sp
                            )
                            when {
                                pr == null -> {}
                                ev != null -> Text("In event: ${ev.name}", color = Rbx.Green, fontSize = 13.sp, maxLines = 2)
                                pr.online -> Text("Online", color = Rbx.Blue, fontSize = 13.sp)
                                else -> Text("Offline", color = Rbx.Offline, fontSize = 13.sp)
                            }
                        }
                        if (ev != null) GreenButton("Join") { joinGame(ctx, ev.placeId, ev.jobId) }
                        PersonMenu(p)
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonMenu(p: Person) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, "Options") }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(
                text = { Text(if (p.pinned) "Unpin" else "Pin to top") },
                leadingIcon = { Icon(Icons.Filled.PushPin, null) },
                onClick = { Repo.togglePin(p.id); open = false }
            )
            DropdownMenuItem(
                text = { Text("Move up") }, leadingIcon = { Icon(Icons.Filled.KeyboardArrowUp, null) },
                onClick = { Repo.move(p.id, -1); open = false }
            )
            DropdownMenuItem(
                text = { Text("Move down") }, leadingIcon = { Icon(Icons.Filled.KeyboardArrowDown, null) },
                onClick = { Repo.move(p.id, 1); open = false }
            )
            DropdownMenuItem(
                text = { Text("Remove", color = Rbx.Red) }, leadingIcon = { Icon(Icons.Filled.Delete, null, tint = Rbx.Red) },
                onClick = { Repo.removePerson(p.id); open = false }
            )
        }
    }
}
