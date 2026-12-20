package tn.villaflow.app.ui.stocks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import tn.villaflow.app.R
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.PurchaseLine
import tn.villaflow.app.domain.StockData
import tn.villaflow.app.domain.searchable
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.VillaOutlinedButton

/** The products a purchase brings in, each with its quantity, and a way to add one more. */
@Composable
fun PurchaseLinesEditor(
    lines: List<PurchaseLine>,
    stock: StockData,
    error: AppError?,
    onChange: (List<PurchaseLine>) -> Unit
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        lines.forEachIndexed { index, line ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        line.itemName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Explanation(
                        stringResource(
                            R.string.stock_in_stock_now,
                            quantityText(stock.quantity(line.itemId), line.unit)
                        )
                    )
                }
                FormField(
                    line.quantity,
                    { value ->
                        onChange(
                            lines.mapIndexed { i, it ->
                                if (i ==
                                    index
                                ) {
                                    it.copy(quantity = value)
                                } else {
                                    it
                                }
                            }
                        )
                    },
                    stringResource(R.string.purchase_quantity),
                    modifier = Modifier.width(132.dp),
                    keyboardType =
                    if (line.unit.allowsDecimals) KeyboardType.Decimal else KeyboardType.Number,
                    suffix = line.unit.symbolOrNull()
                )
                IconButton(onClick = { onChange(lines.filterIndexed { i, _ -> i != index }) }) {
                    Icon(
                        painterResource(R.drawable.ic_close),
                        stringResource(R.string.purchase_remove, line.itemName)
                    )
                }
            }
        }
        ErrorMessage(error)
        VillaOutlinedButton(
            onClick = { choosing = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Icon(
                painterResource(R.drawable.ic_add),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Text(stringResource(R.string.purchase_add_product), Modifier.padding(start = 8.dp))
        }
    }
    if (choosing) {
        ProductPicker(
            stock,
            chosen = lines.map {
                it.itemId
            }.toSet(),
            onDismiss = { choosing = false }
        ) { item ->
            choosing = false
            onChange(lines + PurchaseLine(item.id, item.name, item.content.unit))
        }
    }
}

@Composable
private fun ProductPicker(
    stock: StockData,
    chosen: Set<String>,
    onDismiss: () -> Unit,
    onPick: (tn.villaflow.app.domain.StockItem) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val words = query.trim().searchable()
    val offered =
        stock.items
            .filter { !it.isArchived && it.id !in chosen && words in it.name.searchable() }
            .sortedBy { it.name.searchable() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.purchase_pick_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FormField(query, { query = it }, stringResource(R.string.stocks_search))
                if (offered.isEmpty()) {
                    Explanation(
                        stringResource(
                            if (stock.items.none {
                                    !it.isArchived
                                }
                            ) {
                                R.string.purchase_no_product
                            } else {
                                R.string.stocks_no_match
                            }
                        )
                    )
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(offered, key = { it.id }) { item ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) { onPick(item) }
                                .heightIn(min = 52.dp)
                                .padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(item.name, style = MaterialTheme.typography.bodyLarge)
                            Explanation(
                                stringResource(
                                    R.string.stock_in_stock_now,
                                    quantityText(stock.quantity(item.id), item.content.unit)
                                )
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
