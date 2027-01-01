package tn.villaflow.app.ui.theme

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * The arch of the doors of Sidi Bou Saïd, signature of direction D: a dome over straight sides, rounded
 * corners at the bottom. The dome never takes more than [rise] of the height, so the text below it keeps
 * its room.
 */
class ArchShape(private val corner: Dp = 16.dp, private val rise: Float = 0.42f) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val bottom = with(density) { corner.toPx() }
        val dome = minOf(size.width / 2, size.height * rise)
        if (dome <= bottom) {
            return Outline.Rounded(RoundRect(Rect(0f, 0f, size.width, size.height), CornerRadius(bottom)))
        }
        val path =
            Path().apply {
                moveTo(0f, dome)
                arcTo(Rect(0f, 0f, size.width, dome * 2), 180f, 180f, false)
                lineTo(size.width, size.height - bottom)
                arcTo(
                    Rect(size.width - 2 * bottom, size.height - 2 * bottom, size.width, size.height),
                    0f,
                    90f,
                    false
                )
                lineTo(bottom, size.height)
                arcTo(Rect(0f, size.height - 2 * bottom, 2 * bottom, size.height), 90f, 90f, false)
                close()
            }
        return Outline.Generic(path)
    }
}
