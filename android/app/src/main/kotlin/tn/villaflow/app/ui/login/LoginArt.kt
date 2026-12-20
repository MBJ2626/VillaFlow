package tn.villaflow.app.ui.login

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import tn.villaflow.app.ui.theme.ArchShape
import tn.villaflow.app.ui.theme.OutlineWidth
import tn.villaflow.app.ui.theme.VillaTheme
import tn.villaflow.app.ui.theme.bold

/*
 * The drawings of the sign-in screen, in the colours of direction D. Decoration only: screen readers
 * skip them.
 */

private val sea = Color(0xFF7FB0E6)
private val wall = Color(0xFFFFFFFF)

/** A door of Sidi Bou Saïd: the arch in blue, the door inside it, its knob. */
@Composable
fun ArchLogo(modifier: Modifier = Modifier) {
    val villa = VillaTheme.colors
    Canvas(modifier.size(56.dp, 64.dp).clearAndSetSemantics {}) {
        val w = size.width
        val h = size.height
        val stroke = OutlineWidth.toPx() * 1.5f
        val outer =
            Path().apply {
                moveTo(0f, h)
                lineTo(0f, w / 2)
                arcTo(Rect(0f, 0f, w, w), 180f, 180f, false)
                lineTo(w, h)
                close()
            }
        drawPath(outer, villa.arch)
        val inset = w * 0.22f
        val inner =
            Path().apply {
                moveTo(inset, h)
                lineTo(inset, w / 2)
                arcTo(Rect(inset, inset, w - inset, w - inset), 180f, 180f, false)
                lineTo(w - inset, h)
            }
        drawPath(inner, villa.sun, style = Stroke(stroke))
        drawCircle(villa.sun, radius = stroke, center = Offset(w * 0.62f, h * 0.7f))
    }
}

/** The sea, the sun and a white house, under the arch. */
@Composable
fun SeaArch(modifier: Modifier = Modifier) {
    val villa = VillaTheme.colors
    val arch = ArchShape(rise = 0.5f)
    Canvas(
        modifier
            .fillMaxWidth()
            .aspectRatio(1.6f)
            .bold(arch)
            .clip(arch)
            .clearAndSetSemantics {}
    ) {
        val w = size.width
        val h = size.height
        drawRect(villa.arch)
        drawCircle(villa.sun, radius = w * 0.07f, center = Offset(w * 0.72f, h * 0.34f))
        // The house, its arched door.
        val houseTop = h * 0.44f
        drawRect(wall, Offset(w * 0.22f, houseTop), Size(w * 0.3f, h * 0.36f))
        val door =
            Path().apply {
                val left = w * 0.3f
                val right = w * 0.38f
                moveTo(left, houseTop + h * 0.32f)
                lineTo(left, houseTop + h * 0.14f)
                arcTo(Rect(left, houseTop + h * 0.1f, right, houseTop + h * 0.18f), 180f, 180f, false)
                lineTo(right, houseTop + h * 0.32f)
                close()
            }
        drawPath(door, villa.arch)
        // Two waves.
        val wave =
            Path().apply {
                moveTo(0f, h * 0.8f)
                var x = 0f
                val step = w / 6
                while (x < w) {
                    quadraticTo(x + step / 2, h * 0.74f, x + step, h * 0.8f)
                    x += step
                }
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
        drawPath(wave, sea)
    }
}
