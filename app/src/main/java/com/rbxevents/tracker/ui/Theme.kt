package com.rbxevents.tracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import com.rbxevents.tracker.Repo
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

val ACCENTS = listOf(
    "Blue" to 0xFF335FFFL, "Green" to 0xFF00B06FL, "Purple" to 0xFF8B5CF6L, "Pink" to 0xFFEC4899L, "Orange" to 0xFFF97316L
)

/** Palette modelled on the Roblox UI. Backed by Compose state so theme/accent changes recompose everything. */
object Rbx {
    var dark by mutableStateOf(true)
    var accent by mutableStateOf(Color(0xFF335FFF))

    val Bg get() = if (dark) Color(0xFF0E0F12) else Color(0xFFF3F4F6)
    val Surface get() = if (dark) Color(0xFF17191D) else Color(0xFFFFFFFF)
    val Card get() = if (dark) Color(0xFF22252B) else Color(0xFFE6E8EC)
    val Line get() = if (dark) Color(0xFF2A2D34) else Color(0xFFDADDE2)
    val Text get() = if (dark) Color.White else Color(0xFF14161A)
    val Sub get() = if (dark) Color(0xFFA3A7AF) else Color(0xFF555A63)
    val Offline get() = if (dark) Color(0xFF6C7079) else Color(0xFF8B909A)
    val Blue get() = accent
    val Green = Color(0xFF00B06F)
    val Red = Color(0xFFE5484D)
}

@Composable
fun RbxTheme(content: @Composable () -> Unit) {
    val s by Repo.settings.collectAsState()
    val dark = when (s.themeMode) { 0 -> true; 1 -> false; else -> isSystemInDarkTheme() }
    Rbx.dark = dark
    Rbx.accent = Color(ACCENTS[s.accent.coerceIn(0, ACCENTS.lastIndex)].second)
    val scheme = if (dark) darkColorScheme(
        primary = Rbx.accent, background = Rbx.Bg, surface = Rbx.Surface, surfaceVariant = Rbx.Card,
        onSurface = Rbx.Text, onBackground = Rbx.Text, onSurfaceVariant = Rbx.Sub, secondaryContainer = Rbx.Card,
    ) else lightColorScheme(
        primary = Rbx.accent, onPrimary = Color.White, background = Rbx.Bg, surface = Rbx.Surface, surfaceVariant = Rbx.Card,
        onSurface = Rbx.Text, onBackground = Rbx.Text, onSurfaceVariant = Rbx.Sub, secondaryContainer = Rbx.Card,
    )
    MaterialTheme(
        colorScheme = scheme,
        shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp)),
        content = content
    )
}

@Composable
fun RCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Rbx.Surface)
            .border(1.dp, Rbx.Line, RoundedCornerShape(20.dp)).padding(16.dp),
        content = content
    )
}

@Composable
fun ScreenTitle(text: String, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
fun SectionTitle(text: String) =
    Text(text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(bottom = 8.dp))

/** status: null = plain, 0 = offline, 1 = online (accent ring), 2 = in an event (green ring). */
@Composable
fun Avatar(url: String?, size: Dp = 46.dp, status: Int? = null) {
    val ring = when (status) { 2 -> Rbx.Green; 1 -> Rbx.Blue; else -> null }
    Box(
        Modifier.size(size).then(if (ring != null) Modifier.border(2.5.dp, ring, CircleShape) else Modifier)
            .padding(if (ring != null) 4.dp else 0.dp)
    ) {
        AsyncImage(
            model = url?.ifEmpty { null }, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(CircleShape).background(Rbx.Card)
        )
    }
}

@Composable
fun GreenButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick, modifier = modifier, shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(containerColor = Rbx.Green, contentColor = Color.White),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)
    ) { Text(text, fontWeight = FontWeight.ExtraBold) }
}

@Composable
fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = Rbx.Blue, selectedLabelColor = Color.White,
    containerColor = Rbx.Card, labelColor = Rbx.Text
)

/** Shadows material3's FilterChip inside this package so every chip in the app is a flat pill. */
@Composable
fun FilterChip(
    selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit,
    modifier: Modifier = Modifier, colors: SelectableChipColors = chipColors()
) = androidx.compose.material3.FilterChip(
    selected = selected, onClick = onClick, label = label, modifier = modifier,
    shape = RoundedCornerShape(50), colors = colors, border = null
)

@Composable
fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp, modifier = Modifier.weight(1f))
        if (action != null) Text(action, color = Rbx.Blue, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onAction))
    }
}

@Composable
fun Pill(text: String, bg: Color, modifier: Modifier = Modifier, fg: Color = Color.White) {
    Text(
        text, color = fg, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold,
        modifier = modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp)
    )
}
