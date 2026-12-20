package tn.villaflow.app.ui.operations

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tn.villaflow.app.R
import tn.villaflow.app.ui.Reading
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.isLargeText
import tn.villaflow.app.ui.components.villaTopBarColors
import tn.villaflow.app.ui.theme.Tones
import tn.villaflow.app.ui.theme.boldSlice

private val listWidth = 560.dp

/** A tab that reads everything, refreshes when pulled, and says when it cannot. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshableScreen(
    title: String,
    reading: Reading,
    onRefresh: () -> Unit,
    /** Takes the place of the title. */
    search: (@Composable () -> Unit)? = null,
    /** Null for a tab. */
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingAction: (@Composable () -> Unit)? = null,
    bottomBar: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit
) {
    Scaffold(
        floatingActionButton = { floatingAction?.invoke() },
        bottomBar = bottomBar,
        topBar = {
            TopAppBar(
                colors = villaTopBarColors(),
                title = {
                    if (search == null) {
                        Text(
                            title,
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() }
                        )
                    } else {
                        search()
                    }
                },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
                        }
                    }
                },
                actions = actions
            )
        }
    ) { insets ->
        PullToRefreshBox(
            isRefreshing = reading.refreshing,
            onRefresh = onRefresh,
            modifier = Modifier.padding(insets).fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier.widthIn(max = listWidth).fillMaxSize(),
                contentPadding =
                PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    // The last row must stay reachable above the button.
                    bottom = if (floatingAction == null) 24.dp else 96.dp
                )
            ) {
                if (reading.error != null) {
                    item(key = "error") {
                        ErrorMessage(reading.error)
                        TextButton(onClick = onRefresh) { Text(stringResource(R.string.retry)) }
                    }
                } else if (!reading.loaded) {
                    item(key = "loading") { LoadingRow() }
                }
                if (reading.loaded) content()
            }
        }
    }
}

/** Rows that look like one card, however many there are. */
fun <T> LazyListScope.cardRows(rows: List<T>, key: (T) -> String, row: @Composable (T) -> Unit) {
    itemsIndexed(rows, key = { _, item -> key(item) }) { index, item ->
        val corners = MaterialTheme.shapes.large
        val square = CornerSize(0.dp)
        val top = if (index == 0) corners.topStart else square
        val bottom = if (index == rows.lastIndex) corners.bottomStart else square
        Surface(
            shape = corners.copy(top, top, bottom, bottom),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier.fillMaxWidth().boldSlice(first = index == 0, last = index == rows.lastIndex)
        ) {
            Column {
                if (index > 0) {
                    HorizontalDivider(
                        Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                }
                row(item)
            }
        }
    }
}

/** An icon in its colour. [tone] is null for what no longer counts. */
@Composable
fun OperationTile(@DrawableRes icon: Int, tone: Tones?) {
    val colors = tone?.current
    Box(
        Modifier
            .size(40.dp)
            .background(colors?.container ?: Color.Transparent, MaterialTheme.shapes.small),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = colors?.content ?: MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
    }
}

/** One operation of a list. A cancelled one is struck through and grey. */
@Composable
fun OperationRow(
    @DrawableRes icon: Int,
    tone: Tones,
    title: String,
    details: List<String>,
    amount: String,
    onClick: () -> Unit,
    voided: Boolean = false,
    amountColor: Color = MaterialTheme.colorScheme.onSurface,
    amountDetail: @Composable () -> Unit = {}
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val decoration = if (voided) TextDecoration.LineThrough else null
    val figures = @Composable {
        Text(
            amount,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (voided) muted else amountColor,
            textDecoration = decoration
        )
        amountDetail()
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OperationTile(if (voided) R.drawable.ic_void else icon, tone.takeUnless { voided })
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (voided) muted else MaterialTheme.colorScheme.onSurface,
                textDecoration = decoration
            )
            details.forEach { Explanation(it) }
            if (isLargeText()) figures()
        }
        if (!isLargeText()) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) { figures() }
        }
    }
}
