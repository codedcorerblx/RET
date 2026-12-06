package com.rbxevents.tracker.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.net.Uri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.rbxevents.tracker.BuildConfig
import com.rbxevents.tracker.DEFAULT_SLOTS
import com.rbxevents.tracker.HOT_MIN_INTERVAL
import com.rbxevents.tracker.MIN_INTERVAL
import com.rbxevents.tracker.RECOMMENDED_INTERVAL
import com.rbxevents.tracker.OVERLAY_ACTIONS
import com.rbxevents.tracker.parseSlots
import com.rbxevents.tracker.canOverlay
import com.rbxevents.tracker.otherEditionInstalled
import com.rbxevents.tracker.hasUsageAccess
import com.rbxevents.tracker.openUrl
import com.rbxevents.tracker.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(onLogin: () -> Unit) {
    val s by Repo.settings.collectAsState()
    val me by Repo.me.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var gi by remember { mutableStateOf(s.gamesInterval.toString()) }
    var pi by remember { mutableStateOf(s.presenceInterval.toString()) }
    var qs by remember { mutableStateOf(s.quietStart.toString()) }
    var qe by remember { mutableStateOf(s.quietEnd.toString()) }
    var dg by remember { mutableStateOf(s.digestMinutes.toString()) }
    var ajd by remember { mutableStateOf(s.autoJoinDelay.toString()) }
    var ajc by remember { mutableStateOf(s.autoJoinCooldownMin.toString()) }
    var hw by remember { mutableStateOf(s.hotWatchSeconds.toString()) }
    var hwMsg by remember { mutableStateOf<String?>(null) }
    var opacity by remember { mutableFloatStateOf(s.overlayOpacity.toFloat()) }
    var ovMsg by remember { mutableStateOf<String?>(null) }
    val canOv = remember { mutableStateOf(canOverlay(ctx)) }
    val usageOk = remember { mutableStateOf(hasUsageAccess(ctx)) }
    val upd by Repo.update.collectAsState()
    val updMsg by Repo.updateMsg.collectAsState()
    // Permissions are granted in system settings, so re-check whenever we come back.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) { canOv.value = canOverlay(ctx); usageOk.value = hasUsageAccess(ctx) }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    // ---- backup state ----
    var dialog by remember { mutableStateOf<String?>(null) } // "export" | "import"
    var pass by remember { mutableStateOf("") }
    var pendingPass by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) scope.launch {
            msg = try {
                val bytes = Repo.exportBackup(pendingPass)
                withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) } }
                "Backup saved. Keep your passphrase – it can't be recovered."
            } catch (e: Exception) { "Export failed: ${e.message}" }
            pendingPass = ""
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            msg = try {
                val bytes = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() } }
                Repo.importBackup(bytes, pendingPass)
                gi = Repo.settings.value.gamesInterval.toString(); pi = Repo.settings.value.presenceInterval.toString()
                qs = Repo.settings.value.quietStart.toString(); qe = Repo.settings.value.quietEnd.toString()
                "Backup restored."
            } catch (e: Exception) { "Import failed: ${e.message}" }
            pendingPass = ""
        }
    }

    dialog?.let { mode ->
        AlertDialog(
            onDismissRequest = { dialog = null; pass = "" },
            title = { Text(if (mode == "export") "Encrypt backup" else "Backup passphrase") },
            text = {
                Column {
                    Text(
                        if (mode == "export") "Choose a passphrase (6+ characters). Only this app can open the file, and only with this passphrase."
                        else "Enter the passphrase you used when exporting.", fontSize = 13.sp
                    )
                    OutlinedTextField(
                        pass, { pass = it }, singleLine = true, label = { Text("Passphrase") },
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.padding(top = 8.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = pass.length >= 6, onClick = {
                    pendingPass = pass; pass = ""; dialog = null
                    if (mode == "export") exportLauncher.launch("event-tracker.rbxbak") else importLauncher.launch(arrayOf("*/*"))
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { dialog = null; pass = "" }) { Text("Cancel") } }
        )
    }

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
                IntervalField("Check every (seconds)", gi, MIN_INTERVAL, "Minimum is $MIN_INTERVAL seconds", warnBelow = RECOMMENDED_INTERVAL) {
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
                IntervalField("Check every (seconds)", pi, MIN_INTERVAL, "Minimum is $MIN_INTERVAL seconds", warnBelow = RECOMMENDED_INTERVAL) {
                    pi = it
                    it.toIntOrNull()?.takeIf { v -> v >= MIN_INTERVAL }?.let { v ->
                        Repo.updateSettings(Repo.settings.value.copy(presenceInterval = v))
                    }
                }
                if (me == null && s.notifyStars) {
                    Text("Log in for star/admin alerts – Roblox hides presence from anonymous requests.", color = Rbx.Red, fontSize = 12.sp)
                }
                Text("Tip: mute individual people from the ⋮ menu on the Stars & Admins tab.", color = Rbx.Offline, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }

        item {
            RCard {
                SectionTitle("Badges, digest & efficiency")
                SwitchRow("Notify when I earn an event badge", s.notifyBadges) {
                    Repo.updateSettings(Repo.settings.value.copy(notifyBadges = it))
                }
                IntervalField("Digest every (minutes, 0 = send instantly)", dg, 0, "0 or more") {
                    dg = it
                    it.toIntOrNull()?.takeIf { v -> v >= 0 }?.let { v -> Repo.updateSettings(Repo.settings.value.copy(digestMinutes = v)) }
                }
                SwitchRow("Smart polling (slow down while nothing changes)", s.smartPolling) {
                    Repo.updateSettings(Repo.settings.value.copy(smartPolling = it))
                }
                Text("Smart polling never goes faster than your intervals; it stretches them up to 3-4x when idle and snaps back on any change.", color = Rbx.Offline, fontSize = 11.sp)
            }
        }

        item {
            RCard {
                SectionTitle("Appearance")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Dark", "Light", "System").forEachIndexed { i, l ->
                        FilterChip(s.themeMode == i, { Repo.updateSettings(Repo.settings.value.copy(themeMode = i)) }, { Text(l) }, colors = chipColors())
                    }
                }
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ACCENTS.forEachIndexed { i, (name, c) ->
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color(c))
                                .clickable { Repo.updateSettings(Repo.settings.value.copy(accent = i)) },
                            Alignment.Center
                        ) { if (s.accent == i) Icon(Icons.Filled.Check, name, tint = androidx.compose.ui.graphics.Color.White) }
                    }
                }
            }
        }

        item {
            RCard {
                SectionTitle("Quiet hours")
                SwitchRow("Silence notifications on a schedule", s.quietEnabled) {
                    Repo.updateSettings(Repo.settings.value.copy(quietEnabled = it))
                }
                if (s.quietEnabled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.weight(1f)) {
                            IntervalField("From (hour 0–23)", qs, 0, "0–23", max = 23) {
                                qs = it
                                it.toIntOrNull()?.takeIf { v -> v in 0..23 }?.let { v -> Repo.updateSettings(Repo.settings.value.copy(quietStart = v)) }
                            }
                        }
                        Box(Modifier.weight(1f)) {
                            IntervalField("To (hour 0–23)", qe, 0, "0–23", max = 23) {
                                qe = it
                                it.toIntOrNull()?.takeIf { v -> v in 0..23 }?.let { v -> Repo.updateSettings(Repo.settings.value.copy(quietEnd = v)) }
                            }
                        }
                    }
                    Text("Events are still logged in Overview – they just don't buzz.", color = Rbx.Offline, fontSize = 11.sp)
                }
            }
        }

        if (BuildConfig.LITE) item {
            RCard {
                SectionTitle("Lite data saver")
                SwitchRow("Load images (uses more data)", s.loadImages) { Repo.updateSettings(Repo.settings.value.copy(loadImages = it)) }
                Text(
                    "Lite skips thumbnails, banners and avatars, shows plain lists, checks less often and caches event schedules longer. " +
                        "Badge scans only run when you ask. Turn images on if you want the full look.",
                    color = Rbx.Sub, fontSize = 12.sp
                )
            }
        }

        item {
            RCard {
                SectionTitle("Autopilot")
                SwitchRow("Auto-join people I've flagged", s.autoJoin) { Repo.updateSettings(Repo.settings.value.copy(autoJoin = it)) }
                Text("Flag people with \"Auto-join\" in their ⋮ menu. When one joins an event, a countdown appears and Roblox opens on their server unless you cancel.", color = Rbx.Sub, fontSize = 12.sp)
                if (s.autoJoin && !canOv.value) {
                    Text("Needs \"Display over other apps\" (enable it under Floating bubble below) - without it auto-join does nothing.", color = Rbx.Red, fontSize = 12.sp)
                }
                if (s.autoJoin) {
                    IntervalField("Countdown (seconds, 1-10)", ajd, 1, "1 to 10", max = 10) {
                        ajd = it; it.toIntOrNull()?.takeIf { v -> v in 1..10 }?.let { v -> Repo.updateSettings(Repo.settings.value.copy(autoJoinDelay = v)) }
                    }
                    IntervalField("Cooldown between auto-joins (minutes)", ajc, 1, "1 to 120", max = 120) {
                        ajc = it; it.toIntOrNull()?.takeIf { v -> v in 1..120 }?.let { v -> Repo.updateSettings(Repo.settings.value.copy(autoJoinCooldownMin = v)) }
                    }
                    Text("Hot watch - fast checks for flagged people", color = Rbx.Sub, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 1, 5, 10, 15, 30, 60).forEach { v ->
                            FilterChip(
                                s.hotWatchSeconds == v, { hw = v.toString(); hwMsg = null; Repo.updateSettings(Repo.settings.value.copy(hotWatchSeconds = v)) },
                                { Text(if (v == 0) "Off" else "${v}s") }, colors = chipColors()
                            )
                        }
                    }
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            hw, { hw = it.filter(Char::isDigit); hwMsg = null }, singleLine = true,
                            label = { Text("Custom (seconds)") }, isError = hwMsg?.startsWith("Enter") == true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f)
                        )
                        Button(onClick = {
                            val v = hw.toIntOrNull()
                            if (v != null && (v == 0 || v in HOT_MIN_INTERVAL..600)) {
                                Repo.updateSettings(Repo.settings.value.copy(hotWatchSeconds = v))
                                hwMsg = if (v == 0) "Saved: hot watch off" else "Saved: every ${v}s"
                            } else hwMsg = "Enter 0 (off) or $HOT_MIN_INTERVAL-600 seconds"
                        }) { Text("Save") }
                    }
                    hwMsg?.let { Text(it, color = if (it.startsWith("Saved")) Rbx.Green else Rbx.Red, fontSize = 12.sp) }
                    Text("Hot watch polls only your first 3 auto-join people at this faster rate, so you beat the server filling up.", color = Rbx.Offline, fontSize = 11.sp)
                    SwitchRow("Skip if I'm already in an event", s.autoJoinSkipIfBusy) { Repo.updateSettings(Repo.settings.value.copy(autoJoinSkipIfBusy = it)) }
                    SwitchRow("Also auto-play brand-new event games", s.autoJoinNewGames) { Repo.updateSettings(Repo.settings.value.copy(autoJoinNewGames = it)) }
                    Text("Safety: never during quiet hours or while alerts are muted, muted people are ignored, and the bubble menu has a ⚡ button you can add as a kill switch.", color = Rbx.Offline, fontSize = 11.sp)
                }
            }
        }

        item {
            RCard {
                SectionTitle("Floating bubble")
                SwitchRow("Show a bubble over other apps", s.overlayEnabled && canOv.value) { on ->
                    if (!on) Repo.updateSettings(Repo.settings.value.copy(overlayEnabled = false))
                    else if (!canOverlay(ctx)) {
                        ovMsg = "Allow \"Display over other apps\" for this app, come back, then switch this on."
                        ctx.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                    } else { ovMsg = null; Repo.updateSettings(Repo.settings.value.copy(overlayEnabled = true)) }
                }
                ovMsg?.let { Text(it, color = Rbx.Red, fontSize = 12.sp) }
                if (s.overlayEnabled && canOv.value) {
                    Text("Size", color = Rbx.Sub, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Small", "Medium", "Large").forEachIndexed { i, l ->
                            FilterChip(s.overlaySize == i, { Repo.updateSettings(Repo.settings.value.copy(overlaySize = i)) }, { Text(l) }, colors = chipColors())
                        }
                    }
                    Text("Opacity ${opacity.toInt()}%", color = Rbx.Sub, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                    Slider(
                        value = opacity, onValueChange = { opacity = it }, valueRange = 30f..100f,
                        onValueChangeFinished = { Repo.updateSettings(Repo.settings.value.copy(overlayOpacity = opacity.toInt())) }
                    )
                    SwitchRow("Tap opens a 4-button radial menu", s.overlayRadial) {
                        Repo.updateSettings(Repo.settings.value.copy(overlayRadial = it))
                    }
                    if (s.overlayRadial) {
                        Text("Menu buttons", color = Rbx.Sub, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                        val slots = parseSlots(s.overlaySlots)
                        slots.forEachIndexed { i, id ->
                            SlotPicker(i + 1, id) { pick ->
                                val l = slots.toMutableList(); l[i] = pick
                                Repo.updateSettings(Repo.settings.value.copy(overlaySlots = l.joinToString(",")))
                            }
                        }
                        TextButton(onClick = { Repo.updateSettings(Repo.settings.value.copy(overlaySlots = DEFAULT_SLOTS)) }, contentPadding = PaddingValues(0.dp)) { Text("Reset buttons") }
                        Text("Pie gesture: long-press the bubble, slide onto a button and let go.", color = Rbx.Offline, fontSize = 11.sp)
                    }
                    SwitchRow("Only show while Roblox is open", s.overlayOnlyRoblox) {
                        Repo.updateSettings(Repo.settings.value.copy(overlayOnlyRoblox = it))
                    }
                    if (s.overlayOnlyRoblox && !usageOk.value) {
                        Text("Needs \"Usage access\" so the bubble can tell when Roblox is in front. Until it's granted the bubble stays visible everywhere.", color = Rbx.Red, fontSize = 12.sp)
                        OutlinedButton(
                            onClick = { ctx.startActivity(Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                            modifier = Modifier.padding(top = 4.dp)
                        ) { Text("Grant usage access") }
                    }
                }
                Text("Tap the bubble to fan out its menu (join latest star, live now, badges, mute 1h). Drag to move it (it snaps to an edge); long-press to hide it for an hour.", color = Rbx.Offline, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }

        item {
            RCard {
                SectionTitle("About & updates")
                Text("Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})", color = Rbx.Sub, fontSize = 13.sp)
                Text("Update channel", color = Rbx.Sub, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Stable", "Beta").forEachIndexed { i, l ->
                        FilterChip(s.updateChannel == i, { Repo.updateSettings(Repo.settings.value.copy(updateChannel = i)) }, { Text(l) }, colors = chipColors())
                    }
                }
                Text(if (s.updateChannel == 0) "Stable = tagged releases only." else "Beta = every build from main (may be rough).", color = Rbx.Offline, fontSize = 11.sp)
                if (remember { otherEditionInstalled(ctx) }) {
                    Text("Both the Full and Lite editions are installed. Each polls Roblox, so together they use twice the rate limit - turn alerts off in one of them.", color = Color(0xFFFFC928), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { scope.launch { Repo.checkUpdate(manual = true) } }) { Text("Check for updates") }
                    upd?.let { u -> Button(onClick = { openUrl(ctx, u.apkUrl ?: u.pageUrl) }) { Text("Download") } }
                }
                updMsg?.let { Text(it, fontSize = 12.sp, color = if (it.contains("failed")) Rbx.Red else Rbx.Sub, modifier = Modifier.padding(top = 6.dp)) }
            }
        }

        item {
            RCard {
                SectionTitle("Backup")
                Text(
                    "Export your people list, pins, mutes, settings, known games and play time into an encrypted file. " +
                        "Restore it after reinstalling. Your Roblox login is never included – log in again after restoring.",
                    color = Rbx.Sub, fontSize = 13.sp
                )
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { dialog = "export" }) { Text("Export") }
                    OutlinedButton(onClick = { dialog = "import" }) { Text("Import") }
                }
                msg?.let { Text(it, fontSize = 12.sp, color = if (it.contains("failed")) Rbx.Red else Rbx.Green, modifier = Modifier.padding(top = 6.dp)) }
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

private val Yellow = Color(0xFFFFC928)

@Composable
private fun yellowFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Yellow, unfocusedBorderColor = Yellow, focusedLabelColor = Yellow, unfocusedLabelColor = Yellow, cursorColor = Yellow
)

@Composable
private fun IntervalField(label: String, value: String, min: Int, hint: String, max: Int = Int.MAX_VALUE, warnBelow: Int = 0, onChange: (String) -> Unit) {
    val v = value.toIntOrNull()
    val bad = v == null || v < min || v > max
    val warn = v != null && !bad && v < warnBelow
    OutlinedTextField(
        value, onChange, singleLine = true, label = { Text(label) }, isError = bad,
        colors = if (warn) yellowFieldColors() else OutlinedTextFieldDefaults.colors(),
        supportingText = {
            Text(
                when { bad -> hint; warn -> "Yellow = risky: $warnBelow s is the recommended minimum (Roblox allows ~60 requests/min)"; else -> "Applied immediately" },
                color = if (warn) Yellow else Color.Unspecified
            )
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
    )
}

@Composable
private fun SlotPicker(n: Int, id: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val cur = OVERLAY_ACTIONS.firstOrNull { it.id == id } ?: OVERLAY_ACTIONS[0]
    Row(Modifier.fillMaxWidth().clickable { open = true }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Button $n", color = Rbx.Sub, modifier = Modifier.width(84.dp))
        Text("${cur.glyph}  ${cur.label}", modifier = Modifier.weight(1f))
        Box {
            Icon(Icons.Filled.ArrowDropDown, null)
            DropdownMenu(open, { open = false }) {
                OVERLAY_ACTIONS.forEach { a ->
                    DropdownMenuItem(text = { Text("${a.glyph}  ${a.label}") }, onClick = { onPick(a.id); open = false })
                }
            }
        }
    }
}
