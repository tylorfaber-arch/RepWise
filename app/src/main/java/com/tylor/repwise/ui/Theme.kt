package com.tylor.repwise.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Pine = Color(0xFF113C35)
val Lime = Color(0xFFD3FA76)
val Mist = Color(0xFFC2DCD3)

@Composable
fun RepWiseTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme())
        darkColorScheme(primary = Lime, onPrimary = Pine, secondaryContainer = Color(0xFF34584C),
            onSecondaryContainer = Lime, background = Color(0xFF0D1816), surface = Color(0xFF152320),
            surfaceContainerHighest = Color(0xFF1C2E29), surfaceContainer = Color(0xFF192925),
            surfaceVariant = Color(0xFF30423B), onSurfaceVariant = Mist)
    else
        lightColorScheme(primary = Color(0xFF11634F), secondaryContainer = Lime, onSecondaryContainer = Pine,
            background = Color(0xFFF3F6F0), surface = Color.White, surfaceContainerHighest = Color.White,
            surfaceContainer = Color.White, surfaceVariant = Color(0xFFE3ECE4), onSurfaceVariant = Color(0xFF50635C),
            onBackground = Pine, onSurface = Pine)
    val base = Typography()
    MaterialTheme(colorScheme = colors, shapes = Shapes(medium = RoundedCornerShape(20.dp)),
        typography = base.copy(titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Bold),
            titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
            headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp)),
        content = content)
}

@Composable
fun Heading(title: String, detail: String) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(detail.uppercase(), style = MaterialTheme.typography.labelMedium, letterSpacing = 1.5.sp,
            color = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.headlineLarge)
    }
}

@Composable
fun Hero(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp), color = Pine, contentColor = Color.White) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
    }
}

@Composable
fun Metric(label: String, value: String) {
    Column {
        Text(label, color = Mist, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun Meter(label: String, value: String, ratio: Float, tint: Color = MaterialTheme.colorScheme.primary) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.bodySmall)
        }
        LinearProgressIndicator({ ratio.coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(7.dp),
            color = tint, trackColor = MaterialTheme.colorScheme.surfaceVariant)
    }
}

fun String.pretty() = lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase)

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
fun HeroButton(label: String, action: () -> Unit) {
    Button(action, Modifier.fillMaxWidth().heightIn(min = 48.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Lime, contentColor = Pine)) { Text(label) }
}
