package tn.villaflow.app.ui.cash

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import tn.villaflow.app.R
import tn.villaflow.app.domain.CashMovement
import tn.villaflow.app.domain.Direction
import tn.villaflow.app.domain.Voiding
import tn.villaflow.app.domain.voiding
import tn.villaflow.app.ui.LocalMoney
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.label
import tn.villaflow.app.ui.operations.Fact
import tn.villaflow.app.ui.operations.OperationDetailScreen
import tn.villaflow.app.ui.operations.VoidTexts
import tn.villaflow.app.ui.operations.Voided
import tn.villaflow.app.ui.signed

@Composable
fun MovementDetailScreen(
    onBack: () -> Unit,
    onEdit: () -> Unit,
    model: MovementDetailViewModel = hiltViewModel()
) {
    val resources = LocalResources.current
    val money = LocalMoney.current
    OperationDetailScreen(
        title = stringResource(R.string.movement_detail),
        editLabel = stringResource(R.string.movement_edit),
        model = model,
        texts = { movement ->
            val text =
                if (movement.content.direction == Direction.IN) {
                    R.string.movement_void_in
                } else {
                    R.string.movement_void_out
                }
            VoidTexts(
                R.string.movement_void_action,
                R.string.movement_void_title,
                resources.getString(text, money.full(movement.money)),
                R.string.movement_void_keep
            )
        },
        // A generated movement only changes with its expense or reimbursement.
        isActive = { !it.isVoided && it.origin == null },
        onBack = onBack,
        onEdit = onEdit,
        rate = { it.rate }
    ) { details -> Summary(details.operation, details.history.voiding()) }
}

@Composable
private fun Summary(movement: CashMovement, voiding: Voiding?) {
    val (_, direction, _, date, note) = movement.content
    val money = LocalMoney.current
    val decoration = if (movement.isVoided) TextDecoration.LineThrough else null
    Text(
        movement.title(),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        textDecoration = decoration
    )
    Text(
        LocalResources.current.signed(direction, money.full(movement.money)),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        textDecoration = decoration
    )
    money.original(movement.money, movement.rate)?.let { Explanation(it) }
    if (voiding != null) Voided(voiding)
    Fact(R.string.date_label, date.label())
    Fact(R.string.note_label, note)
    Fact(R.string.entered_by, movement.authorName)
}
