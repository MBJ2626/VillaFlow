package tn.villaflow.app.ui.operations

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import tn.villaflow.app.R
import tn.villaflow.app.ui.label

private const val MONTHS_OFFERED = 12L

/** One of the last months, or every date. */
@Composable
fun MonthMenu(month: YearMonth?, today: LocalDate, onShow: (YearMonth?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val all = stringResource(R.string.list_all_dates)
    Box {
        TextButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_calendar), contentDescription = null, Modifier.size(18.dp))
            Text(
                month?.label()?.replaceFirstChar(Char::uppercase) ?: all,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            Icon(painterResource(R.drawable.ic_expand), contentDescription = null, Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val current = YearMonth.from(today)
            val choices = listOf<YearMonth?>(null) + (0 until MONTHS_OFFERED).map(current::minusMonths)
            choices.forEach { choice ->
                DropdownMenuItem(
                    text = {
                        Text(
                            choice?.label()?.replaceFirstChar(Char::uppercase) ?: all,
                            fontWeight = if (choice == month) FontWeight.Bold else null
                        )
                    },
                    onClick = {
                        open = false
                        onShow(choice)
                    }
                )
            }
        }
    }
}
