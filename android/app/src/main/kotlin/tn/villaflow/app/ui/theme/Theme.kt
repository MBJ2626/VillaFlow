package tn.villaflow.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.googlefonts.GoogleFont
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tn.villaflow.app.R

/*
 * Direction D, « Bleu Sidi Bou Saïd », chosen by Benja on 20/12/2026: lime-washed white, door blue,
 * sun yellow. Frank 2 dp outlines, offset shadows, the arch as signature. See docs/DESIGN.md.
 */

/** Colours Material has no slot for. */
@Immutable
data class VillaColors(
    /** Outlines of cards, buttons and fields. */
    val ink: Color,
    /** The offset shadow under a card. */
    val shadow: Color,
    /** The blue arch of the month, the same in both themes. */
    val arch: Color,
    val onArch: Color,
    val onArchMuted: Color,
    /** The yellow of what calls for action: the add button, the tab shown, what is due. */
    val sun: Color,
    val onSun: Color,
    val isDark: Boolean
)

private val doorBlue = Color(0xFF1550A8)
private val sunYellow = Color(0xFFF5C33B)
private val inkBlack = Color(0xFF141414)

private val lightVilla =
    VillaColors(
        ink = inkBlack,
        shadow = inkBlack,
        arch = doorBlue,
        onArch = Color.White,
        onArchMuted = Color(0xFFDCE6F7),
        sun = sunYellow,
        onSun = inkBlack,
        isDark = false
    )

private val darkVilla =
    VillaColors(
        ink = Color(0xFFC9D0E0),
        shadow = Color(0xFF02050C),
        arch = doorBlue,
        onArch = Color.White,
        onArchMuted = Color(0xFFDCE6F7),
        sun = sunYellow,
        onSun = inkBlack,
        isDark = true
    )

private val lightScheme =
    lightColorScheme(
        primary = doorBlue,
        onPrimary = Color.White,
        primaryContainer = Color(0xFFDCE6F7),
        onPrimaryContainer = Color(0xFF0B2E66),
        secondary = sunYellow,
        onSecondary = inkBlack,
        secondaryContainer = Color(0xFFFFE08A),
        onSecondaryContainer = inkBlack,
        tertiary = Color(0xFF0F4D26),
        onTertiary = Color.White,
        background = Color(0xFFF7F5EF),
        onBackground = inkBlack,
        surface = Color(0xFFF7F5EF),
        onSurface = inkBlack,
        onSurfaceVariant = Color(0xFF4D4B45),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color.White,
        surfaceContainer = Color.White,
        surfaceContainerHigh = Color.White,
        surfaceContainerHighest = Color(0xFFECE8DD),
        surfaceVariant = Color(0xFFECE8DD),
        outline = inkBlack,
        outlineVariant = Color(0xFFDAD5C8),
        error = Color(0xFFB3261E),
        onError = Color.White
    )

private val darkScheme =
    darkColorScheme(
        primary = sunYellow,
        onPrimary = inkBlack,
        primaryContainer = Color(0xFF233765),
        onPrimaryContainer = Color(0xFFF3F5FA),
        secondary = sunYellow,
        onSecondary = inkBlack,
        secondaryContainer = Color(0xFF4A3C12),
        onSecondaryContainer = Color(0xFFFFE08A),
        tertiary = Color(0xFFB8F0CB),
        onTertiary = Color(0xFF0F2A1A),
        background = Color(0xFF0D1424),
        onBackground = Color(0xFFF3F5FA),
        surface = Color(0xFF0D1424),
        onSurface = Color(0xFFF3F5FA),
        onSurfaceVariant = Color(0xFFB6BED0),
        surfaceContainerLowest = Color(0xFF16203A),
        surfaceContainerLow = Color(0xFF16203A),
        surfaceContainer = Color(0xFF16203A),
        surfaceContainerHigh = Color(0xFF1C2847),
        surfaceContainerHighest = Color(0xFF243256),
        surfaceVariant = Color(0xFF243256),
        outline = Color(0xFFC9D0E0),
        outlineVariant = Color(0xFF2E3B5E),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF5F1412)
    )

private val shapes =
    Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(12.dp),
        large = RoundedCornerShape(16.dp),
        extraLarge = RoundedCornerShape(24.dp)
    )

// Fetched by Google Play services and kept for every app; the system font stands in meanwhile.
private val fonts =
    GoogleFont.Provider(
        providerAuthority = "com.google.android.gms.fonts",
        providerPackage = "com.google.android.gms",
        certificates = R.array.google_fonts_certs
    )

private val bricolage =
    GoogleFont("Bricolage Grotesque").let { font ->
        FontFamily(
            listOf(
                FontWeight.Normal,
                FontWeight.Medium,
                FontWeight.SemiBold,
                FontWeight.Bold,
                FontWeight.ExtraBold
            )
                .map { Font(googleFont = font, fontProvider = fonts, weight = it) }
        )
    }

private fun TextStyle.villa(weight: FontWeight? = fontWeight, spacing: Float? = null) = copy(
    fontFamily = bricolage,
    fontWeight = weight,
    letterSpacing = spacing?.sp ?: letterSpacing
)

private val typography =
    Typography().run {
        copy(
            displayLarge = displayLarge.villa(FontWeight.ExtraBold, -1f),
            displayMedium = displayMedium.villa(FontWeight.ExtraBold, -0.8f),
            displaySmall = displaySmall.villa(FontWeight.ExtraBold, -0.6f),
            headlineLarge = headlineLarge.villa(FontWeight.ExtraBold, -0.5f),
            headlineMedium = headlineMedium.villa(FontWeight.ExtraBold, -0.4f),
            headlineSmall = headlineSmall.villa(FontWeight.Bold, -0.3f),
            titleLarge = titleLarge.villa(FontWeight.Bold, -0.2f),
            titleMedium = titleMedium.villa(FontWeight.Bold),
            titleSmall = titleSmall.villa(FontWeight.Bold),
            bodyLarge = bodyLarge.villa(),
            bodyMedium = bodyMedium.villa(),
            bodySmall = bodySmall.villa(),
            labelLarge = labelLarge.villa(FontWeight.SemiBold),
            labelMedium = labelMedium.villa(FontWeight.SemiBold),
            labelSmall = labelSmall.villa(FontWeight.SemiBold)
        )
    }

private val LocalVillaColors = staticCompositionLocalOf { lightVilla }

/** The colours of direction D that Material has no slot for. */
object VillaTheme {
    val colors: VillaColors
        @Composable @ReadOnlyComposable
        get() = LocalVillaColors.current

    val isDark: Boolean
        @Composable @ReadOnlyComposable
        get() = LocalVillaColors.current.isDark
}

/** [dark] comes from the choice made in the settings, or from the phone when it is automatic. */
@Composable
fun VillaFlowTheme(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalVillaColors provides if (dark) darkVilla else lightVilla) {
        MaterialTheme(
            colorScheme = if (dark) darkScheme else lightScheme,
            shapes = shapes,
            typography = typography,
            content = content
        )
    }
}
