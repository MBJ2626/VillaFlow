package tn.villaflow.app.ui.reports

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import tn.villaflow.app.R
import tn.villaflow.app.domain.MonthTotal
import tn.villaflow.app.ui.LocalMoney
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.isLargeText
import tn.villaflow.app.ui.label
import tn.villaflow.app.ui.shortName

private const val MOST_LABELS = 6
private const val MOST_LABELS_LARGE = 3

/** Spending month after month. A tap on a month shows its amount; screen readers hear them all. */
@Composable
fun MonthsChart(months: List<MonthTotal>) {
    var selected by remember(months) { mutableIntStateOf(months.lastIndex) }
    val resources = LocalResources.current
    val money = LocalMoney.current
    val said =
        months.joinToString(". ") {
            resources.getString(R.string.report_month_amount, it.month.label(), money.full(it.amount))
        }
    Column(
        Modifier.clearAndSetSemantics { contentDescription = said },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val shown = months[selected]
        Explanation(
            stringResource(
                R.string.report_month_amount,
                shown.month.label().replaceFirstChar(Char::uppercase),
                money.full(shown.amount)
            )
        )
        Line(months, selected) { selected = it }
        val step = months.size / (if (isLargeText()) MOST_LABELS_LARGE else MOST_LABELS) + 1
        Row(Modifier.fillMaxWidth()) {
            months.forEachIndexed { index, (month) ->
                // Every label keeps the width of its column, so that it stays under its point.
                val isNamed = (months.lastIndex - index) % step == 0
                Text(
                    if (isNamed) month.shortName() else "",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (index == selected) FontWeight.Bold else null,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun Line(months: List<MonthTotal>, selected: Int, onSelect: (Int) -> Unit) {
    val stroke = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surfaceContainerLowest
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(132.dp)
            .pointerInput(months) {
                detectTapGestures { tap ->
                    onSelect((tap.x / size.width * months.size).toInt().coerceIn(months.indices))
                }
            }
    ) {
        val edge = 8.dp.toPx()
        val bottom = size.height - edge
        val highest = months.maxOf { it.amount.dinars.toFloat() }.coerceAtLeast(1f)
        // Positions, not amounts: the rounding of a Float does not matter here.
        val points =
            months.mapIndexed { index, month ->
                val share = month.amount.dinars.toFloat() / highest
                Offset((index + 0.5f) * size.width / months.size, bottom - share * (bottom - edge))
            }
        listOf(edge, (edge + bottom) / 2, bottom).forEach { y ->
            drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        val path =
            Path().apply {
                points.forEachIndexed { index, point ->
                    if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
                }
            }
        val area =
            Path().apply {
                addPath(path)
                lineTo(points.last().x, bottom)
                lineTo(points.first().x, bottom)
                close()
            }
        drawPath(
            area,
            Brush.verticalGradient(listOf(stroke.copy(alpha = 0.2f), Color.Transparent), edge, bottom)
        )
        drawPath(
            path,
            stroke,
            style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        points.forEachIndexed { index, point ->
            drawCircle(surface, 6.dp.toPx(), point)
            drawCircle(stroke, 5.dp.toPx(), point)
            if (index != selected) drawCircle(surface, 3.dp.toPx(), point)
        }
    }
}
