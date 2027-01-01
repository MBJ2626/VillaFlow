package tn.villaflow.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Shares of a whole, largest first, then grey for the rest. Checked for colour blindness and against the
 * card behind them; the legend next to the chart never relies on them alone.
 */
object ChartColors {
    private val light =
        listOf(Color(0xFF1550A8), Color(0xFFE0A100), Color(0xFF0F7A4A), Color(0xFF6B4FC8), Color(0xFF8A8679))
    private val dark =
        listOf(Color(0xFF6E9BE6), Color(0xFFF5C33B), Color(0xFF5CC98C), Color(0xFFA996F0), Color(0xFF7F8BA3))

    @Composable
    fun of(index: Int): Color =
        (if (VillaTheme.isDark) dark else light).let { it[minOf(index, it.lastIndex)] }
}

/** A text or icon colour with the tint behind it. Every pair has a contrast of at least 5:1. */
data class Tone(val content: Color, val container: Color)

/**
 * Hues of direction D. GREEN is the cashbox, ORANGE the manager's own money (the sun yellow of the
 * boards), VIOLET what the owner pays directly, AMBER a warning.
 */
enum class Tones(private val light: Tone, private val dark: Tone) {
    GREEN(Tone(Color(0xFF0F4D26), Color(0xFFD5F0DE)), Tone(Color(0xFFB8F0CB), Color(0xFF173A28))),
    ORANGE(Tone(Color(0xFF6B4A00), Color(0xFFFFE08A)), Tone(Color(0xFFFFE08A), Color(0xFF43340D))),
    VIOLET(Tone(Color(0xFF3B2480), Color(0xFFE7DEFB)), Tone(Color(0xFFDCCFFF), Color(0xFF33245C))),
    BLUE(Tone(Color(0xFF1550A8), Color(0xFFDCE6F7)), Tone(Color(0xFFB9CEFF), Color(0xFF1D315F))),
    AMBER(Tone(Color(0xFF8A4B00), Color(0xFFFDE7C8)), Tone(Color(0xFFFFC98A), Color(0xFF45290F))),
    TEAL(Tone(Color(0xFF0B5E57), Color(0xFFD6F1ED)), Tone(Color(0xFF7CD9CD), Color(0xFF12393A)));

    val current: Tone @Composable get() = if (VillaTheme.isDark) dark else light
}
