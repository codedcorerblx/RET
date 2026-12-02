package com.rbxevents.tracker.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rbxevents.tracker.Api
import com.rbxevents.tracker.Member
import com.rbxevents.tracker.Person
import com.rbxevents.tracker.Repo
import kotlinx.coroutines.launch

private const val STARS_GROUP = 4199740L
private const val OFFICIAL_GROUP = 1200769L

@Composable
fun AddPeopleScreen(onClose: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ScreenTitle("Add people") { IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close") } }
        TabRow(tab, containerColor = Rbx.Bg) {
            listOf("Username / ID", "Video Stars", "Official Group").forEachIndexed { i, l ->
                Tab(tab == i, { tab = i }, text = { Text(l, fontSize = 12.sp, maxLines = 1) })
            }
        }
        when (tab) {
            0 -> LookupTab()
            1 -> GroupTab(STARS_GROUP)
            else -> GroupTab(OFFICIAL_GROUP)
        }
    }
}

@Composable
private fun MemberRow(m: Member) {
    val people by Repo.people.collectAsState()
    val scope = rememberCoroutineScope()
    val added = people.any { it.id == m.id }
    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(m.avatar, 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(m.displayName, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text("@${m.name}" + if (m.role.isNotEmpty()) " · ${m.role}" else "", color = Rbx.Sub, fontSize = 12.sp, maxLines = 1)
        }
        if (added) Icon(Icons.Filled.Check, "Added", tint = Rbx.Green)
        else FilledTonalIconButton(onClick = {
            Repo.addPerson(Person(m.id, m.name, m.displayName, "CUSTOM"))
            scope.launch { Repo.loadAvatars(m.avatar?.let { mapOf(m.id to it) } ?: emptyMap()) }
        }) { Icon(Icons.Filled.Add, "Add") }
    }
}

@Composable
private fun LookupTab() {
    var q by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<Member?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.padding(16.dp)) {
        OutlinedTextField(
            q, { q = it }, singleLine = true, label = { Text("Username or user ID") }, modifier = Modifier.fillMaxWidth(),
            trailingIcon = {
                IconButton(enabled = !busy && q.isNotBlank(), onClick = {
                    busy = true; err = null; result = null
                    scope.launch {
                        try { result = Api.lookup(q) } catch (e: Exception) { err = e.message }
                        busy = false
                    }
                }) { Icon(Icons.Filled.Search, "Find") }
            }
        )
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
        err?.let { Text(it, color = Rbx.Red, modifier = Modifier.padding(top = 8.dp)) }
        result?.let { MemberRow(it) }
    }
}

@Composable
private fun GroupTab(groupId: Long) {
    var users by remember(groupId) { mutableStateOf<List<Member>>(emptyList()) }
    var next by remember(groupId) { mutableStateOf<String?>(null) }
    var loading by remember(groupId) { mutableStateOf(false) }
    var err by remember(groupId) { mutableStateOf<String?>(null) }
    var q by remember(groupId) { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun load(cursor: String?) {
        if (loading) return
        loading = true; err = null
        scope.launch {
            try {
                val (l, n) = Api.members(groupId, cursor)
                users = users + l; next = n
            } catch (e: Exception) { err = e.message }
            loading = false
        }
    }
    LaunchedEffect(groupId) { load(null) }

    val filtered = remember(users, q) {
        if (q.isBlank()) users else users.filter { it.name.contains(q, true) || it.displayName.contains(q, true) }
    }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            q, { q = it }, singleLine = true, placeholder = { Text("Filter loaded members") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        )
        err?.let { Text(it, color = Rbx.Red, modifier = Modifier.padding(horizontal = 16.dp)) }
        LazyColumn(Modifier.weight(1f)) {
            items(filtered, key = { it.id }) { MemberRow(it) }
            item {
                Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) {
                    when {
                        loading -> CircularProgressIndicator()
                        next != null -> OutlinedButton(onClick = { load(next) }) { Text("Load more (${users.size} loaded)") }
                        else -> Text("${users.size} members", color = Rbx.Sub, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
