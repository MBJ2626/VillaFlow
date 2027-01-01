package tn.villaflow.app.ui.theme

import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** The outline of every frame of direction D. */
val OutlineWidth = 2.dp

/** How far the shadow of a card falls, towards the end and the bottom. */
val ShadowOffset = 3.dp

/** Towards the end of the line: the shadow follows the reading direction, as in Arabic. */
private fun DrawScope.endward(offset: Float) = if (layoutDirection == LayoutDirection.Rtl) -offset else offset

/** A frank outline and a shadow offset by [offset], drawn behind what follows in the chain. */
fun Modifier.boldFrame(shape: Shape, ink: Color, shadow: Color, offset: Dp = ShadowOffset): Modifier =
    drawBehind {
        if (offset > 0.dp) {
            val outline = shape.createOutline(size, layoutDirection, this)
            translate(endward(offset.toPx()), offset.toPx()) { drawOutline(outline, shadow) }
        }
    }.border(OutlineWidth, ink, shape)

/** [boldFrame] in the colours of the theme. */
@Composable
fun Modifier.bold(shape: Shape = MaterialTheme.shapes.large, offset: Dp = ShadowOffset): Modifier =
    boldFrame(shape, VillaTheme.colors.ink, VillaTheme.colors.shadow, offset)

/**
 * One row of a card cut into several items of a list: each draws its slice of the outline and of the
 * shadow, so that together they look like a single frame.
 */
@Composable
fun Modifier.boldSlice(first: Boolean, last: Boolean, radius: Dp = 16.dp): Modifier {
    val ink = VillaTheme.colors.ink
    val shadow = VillaTheme.colors.shadow
    return drawBehind {
        val r = radius.toPx()
        val off = ShadowOffset.toPx()
        // Beyond the item, where the neighbour carries on the same frame.
        val top = if (first) 0f else -2 * r
        val bottom = if (last) size.height else size.height + 2 * r
        val far = size.width + size.height
        clipRect(
            -far,
            if (first) -far else 0f,
            size.width + far,
            if (last) size.height + far else size.height
        ) {
            translate(endward(off), off) {
                drawRoundRect(shadow, Offset(0f, top), Size(size.width, bottom - top), CornerRadius(r))
            }
        }
    }.drawWithContent {
        drawContent()
        val r = radius.toPx()
        val width = OutlineWidth.toPx()
        val half = width / 2
        val top = if (first) 0f else -2 * r
        val bottom = if (last) size.height else size.height + 2 * r
        clipRect(-width, 0f, size.width + width, size.height) {
            drawRoundRect(
                ink,
                Offset(half, top + half),
                Size(size.width - width, bottom - top - width),
                CornerRadius(r - half),
                style = Stroke(width)
            )
        }
    }
}
