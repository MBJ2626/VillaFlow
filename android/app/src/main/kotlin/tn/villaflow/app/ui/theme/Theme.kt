package tn.villaflow.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Palette of docs/mockups: navy #0E2A6B, action blue #1453D6, background #F6F8FC.
private val light =
    lightColorScheme(
        primary = Color(0xFF1453D6),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFE8EFFE),
        onPrimaryContainer = Color(0xFF0E2A6B),
        secondary = Color(0xFF0E2A6B),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFE8EFFE),
        onSecondaryContainer = Color(0xFF1453D6),
        background = Color(0xFFF6F8FC),
        onBackground = Color(0xFF14213D),
        surface = Color(0xFFF6F8FC),
        onSurface = Color(0xFF14213D),
        onSurfaceVariant = Color(0xFF59627A),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color.White,
        surfaceContainer = Color.White,
        surfaceContainerHigh = Color.White,
        surfaceContainerHighest = Color(0xFFE8ECF4),
        outline = Color(0xFF7B8496),
        outlineVariant = Color(0xFFDFE4EE),
        error = Color(0xFFC81E1E)
    )

private val dark =
    darkColorScheme(
        primary = Color(0xFF8FB1FF),
        onPrimary = Color(0xFF0A1F52),
        primaryContainer = Color(0xFF1D315F),
        onPrimaryContainer = Color(0xFFDCE8FF),
        secondary = Color(0xFFDCE8FF),
        onSecondary = Color(0xFF0E2A6B),
        secondaryContainer = Color(0xFF1D315F),
        onSecondaryContainer = Color(0xFFB9CEFF),
        background = Color(0xFF0D1526),
        onBackground = Color(0xFFE6EBF5),
        surface = Color(0xFF0D1526),
        onSurface = Color(0xFFE6EBF5),
        onSurfaceVariant = Color(0xFFA9B3C7),
        surfaceContainerLowest = Color(0xFF18233B),
        surfaceContainerLow = Color(0xFF18233B),
        surfaceContainer = Color(0xFF131D32),
        surfaceContainerHigh = Color(0xFF1D2942),
        surfaceContainerHighest = Color(0xFF26334F),
        outline = Color(0xFF8490A8),
        outlineVariant = Color(0xFF2C3954),
        error = Color(0xFFFFB4AB)
    )

private val shapes =
    Shapes(
        small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(14.dp),
        large = RoundedCornerShape(16.dp),
        extraLarge = RoundedCornerShape(22.dp)
    )

@Composable
fun VillaFlowTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) dark else light,
        shapes = shapes,
        content = content
    )
}
