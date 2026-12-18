package tn.villaflow.app.ui.stocks

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tn.villaflow.app.R
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.TitledScreen

/** The stock tab. The list, its indicators and the shopping list come with the next lots. */
@Composable
fun StocksScreen() {
    TitledScreen(stringResource(R.string.stocks_title)) {
        EmptyState(R.drawable.ic_inventory, stringResource(R.string.stocks_empty))
    }
}
