package com.akshat.dotfiles

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import kotlin.math.sin
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Accent = Color(0xFFD71921)
val accentChoices = listOf("Red" to Accent, "White" to Color.White,
    "Amber" to Color(0xFFFFB800), "Green" to Color(0xFF00E676))
val LocalCompactRows = androidx.compose.runtime.compositionLocalOf { false }
val LocalHighlight = androidx.compose.runtime.compositionLocalOf { Accent }
val LocalLight = androidx.compose.runtime.compositionLocalOf { false }
val LocalToggle = androidx.compose.runtime.compositionLocalOf<() -> Unit> { {} }
val Muted: Color @Composable get() = if (LocalLight.current) Color(0xFF555555) else Color(0xFFAAAAAA)
val Panel: Color @Composable get() = MaterialTheme.colorScheme.surface
// Flatten the tint onto an opaque surface so motion behind a selection stays hidden.
val SelectionPanel: Color @Composable get() = LocalHighlight.current.copy(alpha = .16f).compositeOver(Panel)
val Outline: Color @Composable get() = if (LocalLight.current) Color(0xFFDDDDDD) else Color(0xFF2C2C2C)
private val body = FontFamily(Font(R.font.spacegrotesk))
private val mono = FontFamily(Font(R.font.spacemono))
private val display = FontFamily(Font(R.font.doto))

@Composable
fun DotFilesTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (LocalLight.current) androidx.compose.material3.lightColorScheme(
            primary = Color.Black, onPrimary = Color.White, surface = Color.White,
            onSurface = Color.Black, background = Color(0xFFF6F6F6), onBackground = Color.Black,
        ) else darkColorScheme(
            primary = Color.White, onPrimary = Color.Black,
            surface = Color(0xFF101010), onSurface = Color.White,
            background = Color.Black, onBackground = Color.White,
        ),
        typography = Typography(
            displayLarge = TextStyle(fontFamily = display, fontSize = 56.sp, lineHeight = 64.sp),
            headlineMedium = TextStyle(fontFamily = body, fontSize = 28.sp),
            titleMedium = TextStyle(fontFamily = body, fontSize = 18.sp),
            bodyLarge = TextStyle(fontFamily = body, fontSize = 16.sp, lineHeight = 24.sp),
            bodySmall = TextStyle(fontFamily = mono, fontSize = 12.sp, lineHeight = 18.sp),
            labelLarge = TextStyle(fontFamily = body, fontSize = 16.sp),
        ),
        content = content,
    )
}

@Composable
fun DotDivider() {
    val tint = LocalHighlight.current.copy(alpha = .5f)
    val glint = rememberInfiniteTransition(label = "Divider").animateFloat(-.1f, 1.1f,
        infiniteRepeatable(tween(8000, easing = LinearEasing), RepeatMode.Reverse), label = "Accent sweep")
    Canvas(Modifier.fillMaxWidth().height(4.dp)) {
        val spacing = 7.dp.toPx()
        for (i in 0 until (size.width / spacing).toInt()) {
            val x = (i + .5f) * spacing
            val glow = (1f - kotlin.math.abs(x / size.width - glint.value) * 11f).coerceIn(0f, 1f)
            drawCircle(tint.copy(alpha = .42f + .58f * glow), (1 + .8f * glow).dp.toPx(), Offset(x, center.y))
        }
    }
}

@Composable
fun MotionField(home: Boolean) {
    val tint = LocalHighlight.current
    val loop = rememberInfiniteTransition(label = "Background")
    val phase = loop.animateFloat(0f, 6.2831855f,
        infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "Ripple")
    Canvas(Modifier.fillMaxSize()) {
        val angle = phase.value
        val step = 14.dp.toPx()
        val columns = (size.width / step).toInt().coerceAtLeast(1)
        for (i in 0..columns) {
            val x = i.toFloat() / columns
            val crest = sin(x * 5f + angle) * 22.dp.toPx()
            for (j in -5..5) {
                val strength = 1f - kotlin.math.abs(j) / 6f
                val y = size.height * (if (home) .9f else .81f) + j * step + crest + sin(x * 9f - angle + j * .22f) * 12.dp.toPx()
                drawCircle(tint, (1f + strength * .55f).dp.toPx(), Offset(x * size.width, y),
                    alpha = strength * (.32f + .09f * sin(angle + x * 7f)))
            }
        }
    }
}
