package com.turboload.manager.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val ElectricBlue = Color(0xFF2F6BFF)
val NeonGreen = Color(0xFF39FF88)
val DarkNavy = Color(0xFF0A1128)
private val NavySurface = Color(0xFF121C3D)

private val Dark = darkColorScheme(
    primary = ElectricBlue, onPrimary = Color.White,
    secondary = NeonGreen, onSecondary = Color(0xFF00210D),
    background = DarkNavy, onBackground = Color(0xFFE8ECFF),
    surface = NavySurface, onSurface = Color(0xFFE8ECFF),
    surfaceVariant = Color(0xFF1B2850), onSurfaceVariant = Color(0xFFA9B4DB),
    surfaceContainer = Color(0xFF0F1836),
    error = Color(0xFFFF6B6B),
)
private val Light = lightColorScheme(
    primary = Color(0xFF1B55E0), onPrimary = Color.White,
    secondary = Color(0xFF008F45), onSecondary = Color.White,
    background = Color(0xFFF4F6FF), surface = Color.White,
    surfaceVariant = Color(0xFFE3E8FA), surfaceContainer = Color(0xFFEAEEFB),
)

private val Type = Typography(
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 28.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 20.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp),
)

@Composable
fun TurboLoadTheme(mode: String, content: @Composable () -> Unit) {
    val dark = when (mode) { "LIGHT" -> false; "DARK" -> true; else -> isSystemInDarkTheme() }
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, content = content)
}

// Bentuk yang sama dengan ikon launcher (res/drawable/ic_launcher_foreground.xml).
private const val BOLT = "M58,20 L38,46 L50,46 L46,58 L66,32 L54,32 Z"
private const val ARROW = "M47,64 H61 V72 H67 L54,86 L41,72 H47 Z"

@Composable
fun TurboLogo(size: Dp) {
    val bolt = remember { PathParser().parsePathString(BOLT).toPath() }
    val arrow = remember { PathParser().parsePathString(ARROW).toPath() }
    Canvas(Modifier.size(size)) {
        drawRoundRect(DarkNavy, cornerRadius = CornerRadius(this.size.width * 0.22f))
        scale(this.size.width / 108f, pivot = Offset.Zero) {
            drawPath(bolt, NeonGreen)
            drawPath(arrow, ElectricBlue)
        }
    }
}
