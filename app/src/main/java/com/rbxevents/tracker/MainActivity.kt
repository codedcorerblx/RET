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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
        val clear = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(SystemBarStyle.dark(clear), SystemBarStyle.dark(clear))
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent { RbxTheme { AppRoot() } }
    }
}

private val TABS = listOf(
    "Overview" to Icons.Filled.Home,
    "Games" to Icons.Filled.SportsEsports,
    "Stars & Admins" to Icons.Filled.Star,
    "Settings" to Icons.Filled.Settings,
)

@Composable
fun AppRoot() {
    var tab by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Game?>(null) }
    var showLogin by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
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

    BackHandler(enabled = showLogin || showAdd || selected != null) {
        when { showLogin -> showLogin = false; showAdd -> showAdd = false; else -> selected = null }
    }

    Box(Modifier.fillMaxSize().background0()) {
        when {
            showLogin -> LoginScreen(
                onCookie = { c -> showLogin = false; scope.launch { Repo.login(c) } },
                onCancel = { showLogin = false }
            )
            showAdd -> AddPeopleScreen { showAdd = false }
            selected != null -> GameDetailScreen(selected!!, onBack = { selected = null }, onLogin = { showLogin = true })
            else -> Scaffold(
                containerColor = Rbx.Bg,
                bottomBar = {
                    NavigationBar(containerColor = Rbx.Surface) {
                        TABS.forEachIndexed { i, (label, icon) ->
                            NavigationBarItem(
                                selected = tab == i, onClick = { tab = i },
                                icon = { Icon(icon, label) },
                                label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = Rbx.Card, selectedIconColor = Color.White, selectedTextColor = Color.White,
                                    unselectedIconColor = Rbx.Sub, unselectedTextColor = Rbx.Sub
                                )
                            )
                        }
                    }
                }
            ) { pad ->
                Box(Modifier.padding(pad)) {
                    when (tab) {
                        0 -> OverviewScreen(onLogin = { showLogin = true })
                        1 -> GamesScreen(onOpen = { selected = it })
                        2 -> PeopleScreen(onAdd = { showAdd = true }, onLogin = { showLogin = true })
                        else -> SettingsScreen(onLogin = { showLogin = true })
                    }
                }
            }
        }
    }
}

private fun Modifier.background0(): Modifier = this.then(Modifier.background(Rbx.Bg))
