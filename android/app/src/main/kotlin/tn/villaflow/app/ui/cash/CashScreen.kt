package tn.villaflow.app.ui.cash

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.math.BigDecimal
import java.time.LocalDate
import tn.villaflow.app.R
import tn.villaflow.app.domain.CashLine
import tn.villaflow.app.domain.CashMovement
import tn.villaflow.app.domain.CashTotals
import tn.villaflow.app.domain.Direction
import tn.villaflow.app.domain.MovementType
import tn.villaflow.app.ui.LocalMoney
import tn.villaflow.app.ui.RateNote
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.VillaButton
import tn.villaflow.app.ui.components.VillaOutlinedButton
import tn.villaflow.app.ui.components.isLargeText
import tn.villaflow.app.ui.home.InkOnSun
import tn.villaflow.app.ui.label
import tn.villaflow.app.ui.operations.MonthMenu
import tn.villaflow.app.ui.operations.OperationRow
import tn.villaflow.app.ui.operations.RefreshableScreen
import tn.villaflow.app.ui.operations.cardRows
import tn.villaflow.app.ui.relativeTo
import tn.villaflow.app.ui.sync.WaitingBadge
import tn.villaflow.app.ui.theme.ArchShape
import tn.villaflow.app.ui.theme.Tones
import tn.villaflow.app.ui.theme.VillaTheme
import tn.villaflow.app.ui.theme.boldFrame

@Composable
fun CashScreen(
    onAdd: (MovementType) -> Unit,
    onOpen: (CashMovement) -> Unit,
    model: CashViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val reading by model.reading.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        model.onShown()
        onPauseOrDispose {}
    }
    val balance = state.balance
    RefreshableScreen(
        stringResource(R.string.cash_title),
        reading,
        model::refresh
    ) {
        if (balance == null) return@RefreshableScreen
        item(key = "balance") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Balance(balance, state.lowThreshold.takeIf { state.isLow })
                RateNote(Modifier.padding(horizontal = 4.dp))
                Actions(onAdd)
            }
        }
        item(key = "month") {
            Column(Modifier.padding(top = 20.dp, bottom = 8.dp)) {
                FlowRow(
                    Modifier.fillMaxWidth().padding(start = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    SectionTitle(stringResource(R.string.cash_movements))
                    MonthMenu(state.month, state.today, model::show)
                }
                if (state.lines.isNotEmpty()) Totals(state.totals)
            }
        }
        if (state.lines.isEmpty()) {
            item(key = "empty") {
                val month = state.month
                EmptyState(
                    R.drawable.ic_wallet,
                    if (month == null || state.movements.isNullOrEmpty()) {
                        stringResource(R.string.cash_empty)
                    } else {
                        stringResource(R.string.cash_empty_month, month.label())
                    }
                )
            }
        }
        cardRows(state.lines, key = { it.movement.id }) { line ->
            MovementRow(line, state.today) { onOpen(line.movement) }
        }
    }
}

/** The balance on the yellow arch, as on the boards of direction D: the same in both themes. */
@Composable
private fun Balance(balance: BigDecimal, lowThreshold: BigDecimal?) {
    val money = LocalMoney.current
    val arch = ArchShape()
    Column(
        Modifier
            .fillMaxWidth()
            .boldFrame(arch, InkOnSun, VillaTheme.colors.shadow)
            .clip(arch)
            .background(VillaTheme.colors.sun)
            .padding(start = 20.dp, end = 20.dp, top = 44.dp, bottom = 20.dp)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            stringResource(R.string.cash_balance),
            style = MaterialTheme.typography.bodyLarge,
            color = InkOnSun
        )
        Text(
            money.full(money.today(balance)),
            style = MaterialTheme.typography.displaySmall,
            color = InkOnSun,
            textAlign = TextAlign.Center
        )
        if (lowThreshold != null) {
            Row(
                Modifier
                    .background(Color.White, MaterialTheme.shapes.small)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(painterResource(R.drawable.ic_warning), null, Modifier.size(18.dp), LowOnSun)
                Text(
                    stringResource(R.string.cash_low, money.full(money.today(lowThreshold))),
                    style = MaterialTheme.typography.labelLarge,
                    color = LowOnSun
                )
            }
        }
    }
}

/** The warning on the yellow arch, on white: contrast above 6:1. */
private val LowOnSun = Color(0xFF8A4B00)

@Composable
private fun Actions(onAdd: (MovementType) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VillaButton(
            onClick = { onAdd(MovementType.TOP_UP) },
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
        ) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.size(20.dp))
            Text(
                stringResource(R.string.cash_top_up),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
        val others =
            listOf(
                MovementType.OTHER_INCOME to R.string.cash_other_income,
                MovementType.ADJUSTMENT to R.string.cash_adjustment
            )
        if (isLargeText()) {
            others.forEach { (type, label) -> OtherAction(label, Modifier.fillMaxWidth()) { onAdd(type) } }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                others.forEach { (type, label) -> OtherAction(label, Modifier.weight(1f)) { onAdd(type) } }
            }
        }
    }
}

@Composable
private fun OtherAction(@StringRes label: Int, modifier: Modifier, onClick: () -> Unit) {
    VillaOutlinedButton(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.heightIn(min = 48.dp)
    ) { Text(stringResource(label), fontWeight = FontWeight.SemiBold) }
}

/** Of the month shown, unlike the balance above. */
@Composable
private fun Totals(totals: CashTotals) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Total(R.string.cash_in, signedAmount(Direction.IN, totals.moneyIn), Tones.GREEN.current.content)
        Total(
            R.string.cash_out,
            signedAmount(Direction.OUT, totals.moneyOut),
            MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun Total(label: Int, amount: String, color: Color) {
    Row(
        Modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Explanation(stringResource(label))
        Text(
            amount,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

@Composable
fun MovementRow(line: CashLine, today: LocalDate, onClick: () -> Unit) {
    val (movement, balance) = line
    val content = movement.content
    val meta =
        stringResource(R.string.cash_line_meta, content.date.relativeTo(today), movement.authorName)
    val reason = movement.voidReason?.let { stringResource(R.string.movement_voided, it) }
    OperationRow(
        icon = movement.icon,
        tone = movement.tone,
        title = movement.title(),
        details = listOfNotNull(meta, reason ?: content.note),
        amount = signedAmount(content.direction, movement.money),
        onClick = onClick,
        voided = movement.isVoided,
        amountColor =
        if (content.direction == Direction.IN) {
            Tones.GREEN.current.content
        } else {
            MaterialTheme.colorScheme.onSurface
        }
    ) {
        if (balance !=
            null
        ) {
            Explanation(stringResource(R.string.cash_line_balance, LocalMoney.current.short(balance)))
        }
        WaitingBadge(movement.local)
    }
}
