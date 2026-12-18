package tn.villaflow.app.ui.stocks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import tn.villaflow.app.R
import tn.villaflow.app.domain.Direction
import tn.villaflow.app.domain.StockMovement
import tn.villaflow.app.domain.StockUnit
import tn.villaflow.app.ui.components.Explanation

private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.FRANCE)

/** Reason, date and author, then the signed quantity. An undone movement is struck through. */
@Composable
fun StockMovementRow(
    movement: StockMovement,
    unit: StockUnit,
    reversed: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(0.dp)
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val decoration = if (reversed) TextDecoration.LineThrough else null
    Row(
        modifier
            .fillMaxWidth()
            .then(
                if (onClick !=
                    null
                ) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                }
            )
            .heightIn(min = 48.dp)
            .padding(padding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(movement.reason.label),
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = decoration,
                color = if (reversed) muted else MaterialTheme.colorScheme.onSurface
            )
            Explanation(
                stringResource(R.string.stock_movement_by, movement.date.format(dateFormat), movement.author)
            )
            movement.comment?.let { Explanation(it) }
            when {
                movement.local != null -> Explanation(stringResource(R.string.stock_movement_waiting))
                reversed -> Explanation(stringResource(R.string.stock_movement_reversed))
            }
        }
        val sign = if (movement.direction == Direction.IN) "+" else "−"
        Column(horizontalAlignment = Alignment.End) {
            Text(
                sign + quantityText(movement.quantity, unit),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textDecoration = decoration,
                color = if (reversed) muted else MaterialTheme.colorScheme.onSurface
            )
            Explanation(stringResource(R.string.stock_move_after, quantityText(movement.after, unit)))
        }
    }
}
