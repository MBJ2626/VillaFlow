package tn.villaflow.app.ui.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tn.villaflow.app.R
import tn.villaflow.app.domain.Dashboard
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.PrepSession
import tn.villaflow.app.domain.SourceShare
import tn.villaflow.app.domain.StockLevel
import tn.villaflow.app.domain.TrackedItem
import tn.villaflow.app.domain.progress
import tn.villaflow.app.ui.LocalMoney
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.isLargeText
import tn.villaflow.app.ui.expenses.visual
import tn.villaflow.app.ui.monthName
import tn.villaflow.app.ui.operations.OperationTile
import tn.villaflow.app.ui.preparation.checkinText
import tn.villaflow.app.ui.preparation.checkoutText
import tn.villaflow.app.ui.preparation.countdown
import tn.villaflow.app.ui.theme.ArchShape
import tn.villaflow.app.ui.theme.OutlineWidth
import tn.villaflow.app.ui.theme.Tones
import tn.villaflow.app.ui.theme.VillaTheme
import tn.villaflow.app.ui.theme.bold
import tn.villaflow.app.ui.theme.boldFrame

/*
 * The cards of the two home screens, in direction D. The blue arch and the yellow arch keep their
 * colours in the dark theme, as on the boards; their texts have a contrast of at least 5:1.
 */

private val track = Color(0x40FFFFFF)

/** The three sources on the blue arch, light enough to read next to white text. */
private val FundingSource.onArch: Color
    get() = when (this) {
        FundingSource.CASHBOX -> Color(0xFF8FE3AE)
        FundingSource.MANAGER_PERSONAL -> Color(0xFFF5C33B)
        FundingSource.OWNER_DIRECT -> Color(0xFFCDB8FF)
    }

/** A card in ink and shadow that opens something. */
@Composable
fun BoldCard(
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    content: @Composable () -> Unit
) {
    val shape = MaterialTheme.shapes.large
    val colors = CardDefaults.cardColors(containerColor = container)
    if (onClick == null) {
        Card(shape = shape, colors = colors, modifier = modifier.bold(shape)) { content() }
    } else {
        Card(onClick = onClick, shape = shape, colors = colors, modifier = modifier.bold(shape)) { content() }
    }
}

/** The month on the blue arch: what was spent, how many expenses, the month before and the sources. */
@Composable
fun MonthArch(board: Dashboard, onReports: () -> Unit) {
    val villa = VillaTheme.colors
    val money = LocalMoney.current
    val arch = ArchShape()
    Column(
        Modifier
            .fillMaxWidth()
            .bold(arch)
            .clip(arch)
            .background(villa.arch)
            .clickable(role = Role.Button, onClick = onReports)
            .padding(start = 20.dp, end = 20.dp, top = 48.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            Modifier.semantics(mergeDescendants = true) {},
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                stringResource(R.string.home_spent, board.month.monthName()),
                style = MaterialTheme.typography.bodyLarge,
                color = villa.onArchMuted
            )
            Text(
                money.full(board.spent),
                style = MaterialTheme.typography.displaySmall,
                color = villa.onArch,
                textAlign = TextAlign.Center
            )
            val before = board.month.minusMonths(1).monthName().replaceFirstChar(Char::uppercase)
            Text(
                pluralStringResource(R.plurals.home_count, board.count, board.count) + " · " +
                    stringResource(R.string.home_previous, before, money.full(board.previous)),
                style = MaterialTheme.typography.bodyMedium,
                color = villa.onArchMuted,
                textAlign = TextAlign.Center
            )
        }
        if (board.sources.isNotEmpty()) ArchSources(board.sources)
    }
}

@Composable
private fun ArchSources(sources: List<SourceShare>) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(CircleShape)
            .background(track)
            .clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        sources.forEach { share ->
            // Under one percent, still visible.
            Box(
                Modifier
                    .weight(share.percent.coerceAtLeast(1).toFloat())
                    .fillMaxHeight()
                    .background(share.source.onArch)
            )
        }
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        sources.forEach { share ->
            Row(
                Modifier.semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    painterResource(share.source.visual.icon),
                    null,
                    Modifier.size(16.dp),
                    share.source.onArch
                )
                Text(
                    stringResource(
                        R.string.home_share,
                        stringResource(share.source.visual.label),
                        share.percent
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = VillaTheme.colors.onArch
                )
            }
        }
    }
}

/** A balance in a small card: the cashbox or what is due. */
@Composable
fun StatTile(
    label: String,
    amount: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: @Composable () -> Unit = {}
) {
    BoldCard(onClick, modifier) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Explanation(label)
            Text(amount, style = MaterialTheme.typography.titleLarge)
            detail()
        }
    }
}

@Composable
fun LowCash(threshold: String) {
    val tone = Tones.AMBER.current
    Row(
        Modifier
            .padding(top = 4.dp)
            .background(tone.container, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(painterResource(R.drawable.ic_warning), null, Modifier.size(16.dp), tone.content)
        Text(
            stringResource(R.string.home_cash_low, threshold),
            style = MaterialTheme.typography.labelMedium,
            color = tone.content
        )
    }
}

/** The arrival being prepared, first of what the manager has to handle. */
@Composable
fun PrepHero(session: PrepSession, state: HomeState, onOpen: (String) -> Unit) {
    val villa = VillaTheme.colors
    val tasks = state.prep.tasksOf(session.id)
    val progress = tasks.progress()
    val flagged = tasks.count { it.isFlagged }
    val dealt = tasks.count { it.isResolved }
    val shape = MaterialTheme.shapes.extraLarge
    Column(
        Modifier
            .fillMaxWidth()
            .bold(shape)
            .clip(shape)
            .background(villa.arch)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            Modifier.semantics(mergeDescendants = true) {
            },
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(painterResource(R.drawable.ic_calendar), null, Modifier.size(18.dp), villa.onArch)
                Text(
                    stringResource(R.string.home_arrival, session.countdown(state.today)),
                    style = MaterialTheme.typography.labelLarge,
                    color = villa.onArch
                )
            }
            Text(
                session.checkinText().replaceFirstChar(Char::uppercase),
                style = MaterialTheme.typography.headlineSmall,
                color = villa.onArch
            )
            session.checkoutText()?.let { departure ->
                Text(
                    stringResource(R.string.home_departure, departure.replaceFirstChar(Char::lowercase)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = villa.onArchMuted
                )
            }
        }
        val fraction = progress.fraction
        if (fraction != null) {
            Bar(fraction, villa.sun, track, Modifier.clearAndSetSemantics {})
            Text(
                pluralStringResource(R.plurals.prep_progress, progress.total, progress.done, progress.total),
                style = MaterialTheme.typography.bodyMedium,
                color = villa.onArchMuted
            )
        }
        val points = listOfNotNull(
            pluralStringResource(R.plurals.prep_flagged_count, flagged, flagged).takeIf { flagged > 0 },
            pluralStringResource(R.plurals.prep_dealt_count, dealt, dealt).takeIf { dealt > 0 }
        )
        if (points.isNotEmpty()) {
            Text(
                points.joinToString(" · "),
                style = MaterialTheme.typography.labelLarge,
                color = villa.sun
            )
        }
        SunButton(stringResource(R.string.home_resume_prep), { onOpen(session.id) })
    }
}

/** The arrival being prepared, in one line, for the owner. */
@Composable
fun PrepRow(session: PrepSession, state: HomeState, onOpen: (String) -> Unit) {
    val progress = state.prep.tasksOf(session.id).progress()
    LinkCard(
        R.drawable.ic_calendar,
        Tones.BLUE,
        stringResource(R.string.home_arrival, session.checkinText().replaceFirstChar(Char::lowercase)),
        pluralStringResource(R.plurals.prep_progress, progress.total, progress.done, progress.total)
    ) { onOpen(session.id) }
}

/** Products low or run out, named, leading to the stock. */
@Composable
fun RestockCard(items: List<TrackedItem>, onClick: () -> Unit) {
    if (items.isEmpty()) return
    val names = items.take(NAMED).map {
        stringResource(
            if (it.level == StockLevel.OUT) R.string.home_restock_out else R.string.home_restock_low,
            it.item.name
        )
    }
    val more = if (items.size > NAMED) "…" else ""
    LinkCard(
        R.drawable.ic_warning,
        Tones.AMBER,
        pluralStringResource(R.plurals.home_restock, items.size, items.size),
        names.joinToString(", ") + more,
        onClick
    )
}

private const val NAMED = 3

/** A tile, a title, a line, and the chevron that says it opens. */
@Composable
fun LinkCard(@DrawableRes icon: Int, tone: Tones, title: String, detail: String?, onClick: () -> Unit) {
    BoldCard(onClick, Modifier.fillMaxWidth()) {
        Row(
            Modifier.heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OperationTile(icon, tone)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                detail?.let { Explanation(it) }
            }
            Icon(
                painterResource(R.drawable.ic_chevron),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Four ways to start what the manager does most, the expense in the sun. */
@Composable
fun QuickActions(state: HomeState, actions: HomeActions) {
    val open = state.prep.open
    val tiles: List<@Composable (Modifier) -> Unit> = listOf(
        {
            val described = stringResource(R.string.expense_add_description)
            QuickTile(
                R.drawable.ic_add,
                R.string.home_action_expense,
                true,
                it.semantics { contentDescription = described },
                actions.onAddExpense
            )
        },
        { QuickTile(R.drawable.ic_wallet, R.string.home_action_cash, false, it, actions.onCash) },
        { QuickTile(R.drawable.ic_cart, R.string.home_action_shopping, false, it, actions.onShopping) },
        {
            QuickTile(R.drawable.ic_checklist, R.string.home_action_prepare, false, it) {
                if (open != null) actions.onPreparation(open.id) else actions.onNewPreparation()
            }
        }
    )
    val rows = if (isLargeText()) tiles.chunked(2) else listOf(tiles)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { tile -> tile(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun QuickTile(
    @DrawableRes icon: Int,
    label: Int,
    sun: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val villa = VillaTheme.colors
    val content = if (sun) villa.onSun else MaterialTheme.colorScheme.onSurface
    BoldCard(onClick, modifier, if (sun) villa.sun else MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
        ) {
            Icon(painterResource(icon), null, Modifier.size(24.dp), content)
            Text(
                stringResource(label),
                style = MaterialTheme.typography.labelLarge,
                color = content,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** A filled bar. Only a drawing: the words next to it say the same. */
@Composable
fun Bar(fraction: Float, fill: Color, track: Color, modifier: Modifier = Modifier, height: Dp = 10.dp) {
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(track)
    ) {
        if (fraction > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(fill)
            )
        }
    }
}

/** A bar with a tick where the threshold sits, as on the owner's cashbox. */
@Composable
fun ThresholdBar(filled: Float, threshold: Float, fill: Color) {
    val ink = VillaTheme.colors.ink
    BoxWithConstraints(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .border(1.5.dp, ink, CircleShape)
        ) {
            if (filled > 0f) {
                Box(
                    Modifier
                        .fillMaxWidth(filled.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(fill)
                )
            }
        }
        val at = (maxWidth - OutlineWidth) * threshold.coerceIn(0f, 1f)
        Box(
            Modifier
                .offset(x = at, y = (-3).dp)
                .width(OutlineWidth)
                .height(18.dp)
                .background(ink)
        )
    }
}

/** The main action of a dark or blue card: sun yellow, framed in ink. */
@Composable
fun SunButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val villa = VillaTheme.colors
    val shape = MaterialTheme.shapes.medium
    Button(
        onClick = onClick,
        shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = villa.sun, contentColor = villa.onSun),
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp).bold(shape)
    ) { Text(text, style = MaterialTheme.typography.titleSmall) }
}

/** The main action on the yellow arch: door blue, framed in ink. */
@Composable
fun ArchButton(text: String, @DrawableRes icon: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val villa = VillaTheme.colors
    val shape = MaterialTheme.shapes.medium
    Button(
        onClick = onClick,
        shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = villa.arch, contentColor = villa.onArch),
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp).boldInk(shape)
    ) {
        Icon(painterResource(icon), null, Modifier.size(20.dp))
        Box(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.titleSmall)
    }
}

/** On the yellow arch the outline stays ink black, whatever the theme. */
private fun Modifier.boldInk(shape: Shape): Modifier = boldFrame(shape, InkOnSun, InkOnSun)

/** The ink of what sits on the sun yellow, the same in both themes. */
val InkOnSun = Color(0xFF141414)
