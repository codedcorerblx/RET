package com.rbxevents.tracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.rbxevents.tracker.*
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

@Composable
fun PeopleScreen(onAdd: () -> Unit, onLogin: () -> Unit) {
    val people by Repo.people.collectAsState()
    val pres by Repo.presence.collectAsState()
    val av by Repo.avatars.collectAsState()
    val me by Repo.me.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var filter by remember { mutableIntStateOf(0) } // 0 all, 1 in event, 2 online
    var dragging by remember { mutableStateOf<Long?>(null) }
    var dragDelta by remember { mutableFloatStateOf(0f) }
    var pendingMove by remember { mutableStateOf(false) }
    var historyFor by remember { mutableStateOf<Person?>(null) }
    val serverText: SnapshotStateMap<Long, String> = remember { mutableStateMapOf() }

    val shown = remember(people, pres, filter) {
        people.sortedByDescending { it.pinned }.filter { // stable: pinned first
            when (filter) { 1 -> pres[it.id]?.event != null; 2 -> pres[it.id]?.online == true; else -> true }
        }
    }
    // A swap only becomes "settled" once the lazy list has re-laid-out; until then ignore further swaps.
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.map { it.key } }.collect { pendingMove = false }
    }

    historyFor?.let { HistoryDialog(it) { historyFor = null } }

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
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "In event", "Online").forEachIndexed { i, l ->
                FilterChip(filter == i, { filter = i }, { Text(l) }, colors = chipColors())
            }
        }
        LazyColumn(state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { p ->
                val pr = pres[p.id]
                val ev = pr?.event
                val status = when { ev != null -> 2; pr?.online == true -> 1; else -> 0 }
                val isDrag = dragging == p.id
                Box(
                    (if (isDrag) Modifier else Modifier.animateItem()).zIndex(if (isDrag) 1f else 0f)
                        .graphicsLayer { translationY = if (isDrag) dragDelta else 0f }
                ) {
                    RCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (filter == 0) Icon(
                                Icons.Filled.DragHandle, "Drag to reorder", tint = Rbx.Offline,
                                modifier = Modifier.padding(end = 6.dp).size(24.dp).pointerInput(p.id) {
                                    detectDragGestures(
                                        onDragStart = { dragging = p.id; dragDelta = 0f },
                                        onDragEnd = { dragging = null; dragDelta = 0f },
                                        onDragCancel = { dragging = null; dragDelta = 0f },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragDelta += amount.y
                                            if (!pendingMove) {
                                                val info = listState.layoutInfo.visibleItemsInfo
                                                val cur = info.firstOrNull { it.key == p.id }
                                                if (cur != null) {
                                                    val center = cur.offset + cur.size / 2f + dragDelta
                                                    val target = info.firstOrNull { it.key != p.id && center >= it.offset && center <= it.offset + it.size }
                                                    if (target != null && Repo.moveTo(p.id, target.key as Long)) {
                                                        pendingMove = true
                                                        dragDelta -= (target.offset - cur.offset)
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                            )
                            Row(Modifier.weight(1f).clickable { historyFor = p }, verticalAlignment = Alignment.CenterVertically) {
                                Avatar(av[p.id], 48.dp, if (pr == null) null else status)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (p.pinned) Icon(Icons.Filled.PushPin, null, tint = Rbx.Blue, modifier = Modifier.size(14.dp))
                                        Text(p.displayName, fontWeight = FontWeight.Bold, maxLines = 1)
                                        if (p.autoJoin) Icon(Icons.Filled.FlashOn, "Auto-join", tint = Rbx.Green, modifier = Modifier.padding(start = 4.dp).size(14.dp))
                                        if (p.muted) Icon(Icons.Filled.NotificationsOff, "Muted", tint = Rbx.Offline, modifier = Modifier.padding(start = 6.dp).size(14.dp))
                                    }
                                    Text(
                                        when (p.role) { "STAR" -> "Star"; "ADMIN" -> "Admin"; else -> "Watching" } +
                                            if (p.name != p.displayName) " · @${p.name}" else "",
                                        color = Rbx.Sub, fontSize = 12.sp
                                    )
                                    when {
                                        pr == null -> {}
                                        ev != null -> {
                                            Text("In event: ${ev.name}", color = Rbx.Green, fontSize = 13.sp, maxLines = 2)
                                            Text(
                                                serverText[p.id] ?: "Server size?", color = Rbx.Offline, fontSize = 11.sp,
                                                modifier = Modifier.clickable(enabled = ev.jobId != null) {
                                                    serverText[p.id] = "checking…"
                                                    scope.launch {
                                                        serverText[p.id] = try { Api.serverInfo(ev.placeId, ev.jobId ?: "") ?: "not in public server list" }
                                                        catch (e: Exception) { "failed: ${e.message}" }
                                                    }
                                                }
                                            )
                                        }
                                        pr.online -> Text("Online", color = Rbx.Blue, fontSize = 13.sp)
                                        else -> Text("Offline", color = Rbx.Offline, fontSize = 13.sp)
                                    }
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
                text = { Text(if (p.muted) "Unmute alerts" else "Mute alerts") },
                leadingIcon = { Icon(if (p.muted) Icons.Filled.Notifications else Icons.Filled.NotificationsOff, null) },
                onClick = { Repo.toggleMute(p.id); open = false }
            )
            DropdownMenuItem(
                text = { Text(if (p.autoJoin) "Stop auto-join" else "Auto-join when they join an event") },
                leadingIcon = { Icon(Icons.Filled.FlashOn, null, tint = if (p.autoJoin) Rbx.Green else Rbx.Offline) },
                onClick = { Repo.toggleAutoJoin(p.id); open = false }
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

/** When is this person usually around? Built from the local presence log. */
@Composable
private fun HistoryDialog(p: Person, onClose: () -> Unit) {
    val hist = Repo.history.collectAsState().value.filter { it.userId == p.id }
    val counts = IntArray(24)
    hist.forEach { counts[Calendar.getInstance().apply { timeInMillis = it.t }.get(Calendar.HOUR_OF_DAY)]++ }
    val max = counts.maxOrNull() ?: 0
    val best = if (max > 0) counts.indexOf(max) else -1
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
        title = { Text("${p.displayName} - activity") },
        text = {
            Column {
                if (hist.isEmpty()) {
                    Text("Nothing recorded yet. Activity is logged while the app or monitor is checking presence.", color = Rbx.Sub, fontSize = 13.sp)
                } else {
                    Text("Seen going online / joining events, by hour of day", color = Rbx.Sub, fontSize = 12.sp)
                    Row(Modifier.fillMaxWidth().height(64.dp).padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                        counts.forEach { c ->
                            Box(
                                Modifier.weight(1f).padding(horizontal = 1.dp)
                                    .fillMaxHeight(if (max == 0) 0.03f else (c / max.toFloat()).coerceAtLeast(0.03f))
                                    .background(if (c == max && c > 0) Rbx.Green else Rbx.Blue)
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        listOf("0", "6", "12", "18", "23").forEach { Text(it, Modifier.weight(1f), fontSize = 10.sp, color = Rbx.Offline) }
                    }
                    if (best >= 0) Text("Most active around %02d:00".format(best), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.height(8.dp))
                    hist.takeLast(6).reversed().forEach {
                        val t = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it.t))
                        Text("$t - " + if (it.kind == "event") "joined ${it.text}" else "came online", fontSize = 12.sp, color = Rbx.Sub)
                    }
                }
            }
        }
    )
}
