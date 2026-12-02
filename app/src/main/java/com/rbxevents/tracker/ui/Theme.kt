package com.rbxevents.tracker.ui

import androidx.compose.foundation.background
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

/** Palette modelled on the Roblox dark UI. */
object Rbx {
    val Bg = Color(0xFF191B1D)
    val Surface = Color(0xFF232527)
    val Card = Color(0xFF2F3133)
    val Blue = Color(0xFF335FFF)
    val Green = Color(0xFF00B06F)
    val Red = Color(0xFFE5484D)
    val Sub = Color(0xFFBDBEBE)
    val Offline = Color(0xFF6B6D70)
}

@Composable
fun RbxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Rbx.Blue, background = Rbx.Bg, surface = Rbx.Surface,
            surfaceVariant = Rbx.Card, onSurface = Color.White, onBackground = Color.White,
            onSurfaceVariant = Rbx.Sub, secondaryContainer = Rbx.Card,
        ),
        shapes = Shapes(
            small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp)
        ),
        content = content
    )
}

@Composable
fun RCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Rbx.Surface).padding(14.dp),
        content = content
    )
}

@Composable
fun ScreenTitle(text: String, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
fun SectionTitle(text: String) =
    Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))

/** status: null = no dot, 0 = offline, 1 = online (blue), 2 = in event (green). */
@Composable
fun Avatar(url: String?, size: Dp = 46.dp, status: Int? = null) {
    Box(Modifier.size(size)) {
        AsyncImage(
            model = url?.ifEmpty { null }, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(CircleShape).background(Rbx.Card)
        )
        if (status != null) {
            val c = when (status) { 2 -> Rbx.Green; 1 -> Rbx.Blue; else -> Rbx.Offline }
            Box(
                Modifier.align(Alignment.BottomEnd).size(size / 3.2f).clip(CircleShape)
                    .background(Rbx.Surface).padding(2.dp).clip(CircleShape).background(c)
            )
        }
    }
}

@Composable
fun GreenButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick, modifier = modifier, shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Rbx.Green, contentColor = Color.White),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
    ) { Text(text, fontWeight = FontWeight.Bold) }
}

@Composable
fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = Rbx.Blue, selectedLabelColor = Color.White,
    containerColor = Rbx.Card, labelColor = Color.White
)
