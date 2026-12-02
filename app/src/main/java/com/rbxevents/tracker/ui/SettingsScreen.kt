package com.rbxevents.tracker.ui

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rbxevents.tracker.MIN_INTERVAL
import com.rbxevents.tracker.Repo

@Composable
fun SettingsScreen(onLogin: () -> Unit) {
    val s by Repo.settings.collectAsState()
    val me by Repo.me.collectAsState()
    val ctx = LocalContext.current
    var gi by remember { mutableStateOf(s.gamesInterval.toString()) }
    var pi by remember { mutableStateOf(s.presenceInterval.toString()) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("Settings", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold) }

        item {
            RCard {
                SectionTitle("Account")
                val m = me
                if (m != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(m.avatar, 48.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.displayName, fontWeight = FontWeight.Bold)
                            Text("@${m.name}", color = Rbx.Sub, fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = { Repo.logout() }) { Text("Log out") }
                    }
                } else {
                    Button(onClick = onLogin) { Text("Log in with Roblox") }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Your session cookie is encrypted with an Android Keystore key (AES-256-GCM) and is only ever sent to roblox.com.",
                    color = Rbx.Offline, fontSize = 11.sp
                )
            }
        }

        item {
            RCard {
                SectionTitle("New game alerts")
                SwitchRow("Notify when a new event game appears", s.notifyNewGames) {
                    Repo.updateSettings(Repo.settings.value.copy(notifyNewGames = it))
                }
                IntervalField("Check every (seconds)", gi) {
                    gi = it
                    it.toIntOrNull()?.takeIf { v -> v >= MIN_INTERVAL }?.let { v ->
                        Repo.updateSettings(Repo.settings.value.copy(gamesInterval = v))
                    }
                }
            }
        }

        item {
            RCard {
                SectionTitle("Stars & admins alerts")
                SwitchRow("Notify when a star/admin joins an event game", s.notifyStars) {
                    Repo.updateSettings(Repo.settings.value.copy(notifyStars = it))
                }
                IntervalField("Check every (seconds)", pi) {
                    pi = it
                    it.toIntOrNull()?.takeIf { v -> v >= MIN_INTERVAL }?.let { v ->
                        Repo.updateSettings(Repo.settings.value.copy(presenceInterval = v))
                    }
                }
                if (me == null && s.notifyStars) {
                    Text("Log in for star/admin alerts – Roblox hides presence from anonymous requests.", color = Rbx.Red, fontSize = 12.sp)
                }
            }
        }

        item {
            RCard {
                SectionTitle("Reliability")
                Text("Frequent checks run in a foreground service. If alerts stop arriving, exempt the app from battery optimisation.", color = Rbx.Sub, fontSize = 13.sp)
                OutlinedButton(
                    onClick = { ctx.startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) },
                    modifier = Modifier.padding(top = 8.dp)
                ) { Text("Battery settings") }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked, onChange)
    }
}

@Composable
private fun IntervalField(label: String, value: String, onChange: (String) -> Unit) {
    val bad = (value.toIntOrNull() ?: 0) < MIN_INTERVAL
    OutlinedTextField(
        value, onChange, singleLine = true, label = { Text(label) }, isError = bad,
        supportingText = { Text(if (bad) "Minimum is $MIN_INTERVAL seconds" else "Applied immediately") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
    )
}
