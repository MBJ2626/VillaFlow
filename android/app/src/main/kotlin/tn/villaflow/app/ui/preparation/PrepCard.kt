package tn.villaflow.app.ui.preparation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import tn.villaflow.app.R
import tn.villaflow.app.domain.PrepData
import tn.villaflow.app.domain.progress
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.VillaButton
import tn.villaflow.app.ui.theme.Tones

/**
 * The way into "Préparer la villa" from the home screen. With a preparation in progress: its arrival,
 * where it stands and what is flagged. Without: a way to start one.
 */
@Composable
fun PrepCard(
    prep: PrepData,
    today: LocalDate,
    onOpen: (String) -> Unit,
    onStart: () -> Unit,
    onPast: () -> Unit
) {
    val open = prep.open
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SectionTitle(stringResource(R.string.prep_card_title)) }
            if (prep.past.isNotEmpty()) TextButton(onPast) { Text(stringResource(R.string.prep_past)) }
        }
        if (open == null) {
            Explanation(stringResource(R.string.prep_card_none))
            VillaButton(onClick = onStart, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.prep_new_title), fontWeight = FontWeight.SemiBold)
            }
            return@SectionCard
        }
        val tasks = prep.tasksOf(open.id)
        val flagged = tasks.count { it.isFlagged }
        val dealt = tasks.count { it.isResolved }
        Column(
            Modifier.semantics(mergeDescendants = true) {
            },
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(open.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.prep_card_arrival, open.checkinText(), open.countdown(today)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            open.checkoutText()?.let { departure ->
                Text(
                    stringResource(R.string.home_departure, departure.replaceFirstChar(Char::lowercase)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        ProgressLine(tasks.progress(), Modifier.padding(top = 4.dp))
        if (flagged > 0 || dealt > 0) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (flagged > 0) {
                    PrepBadge(
                        pluralStringResource(R.plurals.prep_flagged_count, flagged, flagged),
                        R.drawable.ic_flag,
                        Tones.AMBER
                    )
                }
                if (dealt > 0) {
                    PrepBadge(
                        pluralStringResource(R.plurals.prep_dealt_count, dealt, dealt),
                        R.drawable.ic_check,
                        Tones.GREEN
                    )
                }
            }
        }
        VillaButton(onClick = { onOpen(open.id) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.prep_resume), fontWeight = FontWeight.SemiBold)
        }
    }
}
