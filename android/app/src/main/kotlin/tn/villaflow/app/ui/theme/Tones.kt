package tn.villaflow.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Shares of a whole, largest first, then grey for the rest. Checked for colour blindness and against the
 * card behind them; the legend next to the chart never relies on them alone.
 */
object ChartColors {
    private val light =
        listOf(Color(0xFF1453D6), Color(0xFFE08A00), Color(0xFF0F9D8E), Color(0xFF8B4FE8), Color(0xFF8A93A6))
    private val dark =
        listOf(Color(0xFF5B8DEF), Color(0xFFC98500), Color(0xFF2BA596), Color(0xFF9B74EE), Color(0xFF7F8BA3))

    @Composable
    fun of(index: Int): Color =
        (if (isSystemInDarkTheme()) dark else light).let { it[minOf(index, it.lastIndex)] }
}

/** A text or icon colour with the tint behind it. Every pair has a contrast of at least 5:1. */
data class Tone(val content: Color, val container: Color)

/** Hues of docs/mockups, darkened on light backgrounds to stay readable. */
enum class Tones(private val light: Tone, private val dark: Tone) {
    GREEN(Tone(Color(0xFF11713A), Color(0xFFE6F6EC)), Tone(Color(0xFF7FD8A0), Color(0xFF173A28))),
    ORANGE(Tone(Color(0xFF9A4A00), Color(0xFFFDF0E1)), Tone(Color(0xFFFFB877), Color(0xFF452C12))),
    VIOLET(Tone(Color(0xFF6527C9), Color(0xFFF0E9FE)), Tone(Color(0xFFC9B0FF), Color(0xFF33245C))),
    BLUE(Tone(Color(0xFF1453D6), Color(0xFFE8EFFE)), Tone(Color(0xFFB9CEFF), Color(0xFF1D315F))),
    AMBER(Tone(Color(0xFF8A5A00), Color(0xFFFFF3CC)), Tone(Color(0xFFFFD479), Color(0xFF43340D))),
    TEAL(Tone(Color(0xFF0B6B62), Color(0xFFDDF5F1)), Tone(Color(0xFF7CD9CD), Color(0xFF12393A)));

    val current: Tone @Composable get() = if (isSystemInDarkTheme()) dark else light
}
