package com.rbxevents.tracker

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.rbxevents.tracker.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent {
            RbxTheme {
                // Status/navigation bar icons follow the active theme.
                val dark = Rbx.dark
                DisposableEffect(dark) {
                    val clear = android.graphics.Color.TRANSPARENT
                    enableEdgeToEdge(
                        if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear),
                        if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                    )
                    onDispose {}
                }
                AppRoot()
            }
        }
    }
}

private val TABS = listOf(
    "Overview" to Icons.Filled.Home,
    "Games" to Icons.Filled.SportsEsports,
    "Stars & Admins" to Icons.Filled.Star,
    "Settings" to Icons.Filled.Settings,
    "Debug" to Icons.Filled.BugReport,
)

@Composable
fun AppRoot() {
    var tab by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Game?>(null) }
    var showLogin by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var showHub by remember { mutableStateOf(false) }
    var showTimeline by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val owner = LocalLifecycleOwner.current

    LaunchedEffect(Unit) { Repo.bootstrap() }

    // While the app is visible, keep presence fresh at the user's chosen interval.
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                Repo.refreshPresence()
                delay(Repo.settings.value.presenceInterval.coerceAtLeast(MIN_INTERVAL) * 1000L)
            }
        }
    }

    BackHandler(enabled = showLogin || showAdd || showHub || showTimeline || selected != null) {
        when {
            showLogin -> showLogin = false; showAdd -> showAdd = false; selected != null -> selected = null
            showTimeline -> showTimeline = false; else -> showHub = false
        }
    }

    Surface(Modifier.fillMaxSize(), color = Rbx.Bg, contentColor = Rbx.Text) {
        when {
            showLogin -> LoginScreen(
                onCookie = { c -> showLogin = false; scope.launch { Repo.login(c) } },
                onCancel = { showLogin = false }
            )
            showAdd -> AddPeopleScreen { showAdd = false }
            selected != null -> GameDetailScreen(selected!!, onBack = { selected = null }, onLogin = { showLogin = true })
            showHub -> BadgeHubScreen(onBack = { showHub = false }, onLogin = { showLogin = true })
            showTimeline -> TimelineScreen(onBack = { showTimeline = false })
            else -> Scaffold(
                containerColor = Rbx.Bg,
                bottomBar = {
                    NavigationBar(containerColor = Rbx.Surface, tonalElevation = 0.dp) {
                        TABS.forEachIndexed { i, (label, icon) ->
                            NavigationBarItem(
                                selected = tab == i, onClick = { tab = i },
                                icon = { Icon(icon, label) },
                                label = { Text(label, fontSize = 10.sp, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = Rbx.Blue.copy(alpha = 0.22f), selectedIconColor = Rbx.Text, selectedTextColor = Rbx.Text,
                                    unselectedIconColor = Rbx.Sub, unselectedTextColor = Rbx.Sub
                                )
                            )
                        }
                    }
                }
            ) { pad ->
                Box(Modifier.padding(pad)) {
                    when (tab) {
                        0 -> OverviewScreen(onLogin = { showLogin = true }, onHub = { showHub = true }, onTimeline = { showTimeline = true }, onOpenGame = { selected = it },
                            onOpenPeople = { tab = 2 }, onOpenGames = { tab = 1 })
                        1 -> GamesScreen(onOpen = { Repo.markSeen(it.id); selected = it }, onHub = { showHub = true })
                        2 -> PeopleScreen(onAdd = { showAdd = true }, onLogin = { showLogin = true })
                        3 -> SettingsScreen(onLogin = { showLogin = true })
                        else -> DebugScreen()
                    }
                }
            }
        }
    }
}
