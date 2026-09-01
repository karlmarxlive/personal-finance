package com.nsfr.mybalance.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Yellow = Color(0xFFFFD60A)
val Background = Color(0xFF0A0A0A)
val Surface = Color(0xFF151515)
val SurfaceRaised = Color(0xFF202020)
val IncomeGreen = Color(0xFF62D47B)
val ExpenseRed = Color(0xFFFF6B6B)

private val colors = darkColorScheme(
    primary = Yellow,
    onPrimary = Color(0xFF111111),
    primaryContainer = Color(0xFF3B3200),
    onPrimaryContainer = Color(0xFFFFE66D),
    secondary = Color(0xFFE6C84A),
    background = Background,
    onBackground = Color(0xFFF4F4F4),
    surface = Surface,
    onSurface = Color(0xFFF4F4F4),
    surfaceVariant = SurfaceRaised,
    onSurfaceVariant = Color(0xFFBDBDBD),
    error = ExpenseRed,
    onError = Color(0xFF111111),
)

@Composable
fun MyBalanceTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
