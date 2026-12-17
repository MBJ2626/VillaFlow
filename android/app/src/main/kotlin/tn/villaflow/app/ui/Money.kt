package tn.villaflow.app.ui

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import java.math.BigDecimal
import java.math.RoundingMode
import tn.villaflow.app.R
import tn.villaflow.app.domain.AMOUNT_DECIMALS
import tn.villaflow.app.domain.Currency
import tn.villaflow.app.domain.Direction
import tn.villaflow.app.domain.EURO_DECIMALS
import tn.villaflow.app.domain.ExchangeRate
import tn.villaflow.app.domain.Money
import tn.villaflow.app.domain.formatAmount
import tn.villaflow.app.ui.components.Explanation

private const val RATE_DECIMALS = 4

/** Writes amounts in the currency a person chose. Without any known [rate], they stay in dinars. */
class MoneyText(private val resources: Resources, chosen: Currency, val rate: ExchangeRate?) {
    val isEuro = chosen == Currency.EUR && rate != null

    /** `DT` or `€`, for a column. */
    val symbol: String = resources.getString(if (isEuro) R.string.currency_euro else R.string.currency)

    /** What is true today, such as a balance, has the last published rate. */
    fun today(dinars: BigDecimal): Money = Money.of(dinars, rate?.dinars)

    /** For a computation, with its own number of decimals. */
    fun value(money: Money): BigDecimal =
        money.euros?.takeIf { isEuro } ?: money.dinars.setScale(AMOUNT_DECIMALS)

    /** `1 250,500` or `372,24`, under a title that names the currency. */
    fun bare(money: Money): String =
        formatAmount(value(money), if (isEuro && money.euros != null) EURO_DECIMALS else AMOUNT_DECIMALS)

    fun full(money: Money): String = resources.getString(
        if (isEuro && money.euros != null) R.string.amount_in_euros else R.string.amount_with_currency,
        bare(money)
    )

    /** For a list: dinars go without saying, euros never do. */
    fun short(money: Money): String = if (isEuro) full(money) else bare(money)

    /** What was really paid, and the rate used. Null when that is already what is shown. */
    fun original(money: Money, rate: BigDecimal?): String? = if (isEuro && rate != null) {
        resources.getString(R.string.rate_original, formatAmount(money.dinars), formatRate(rate))
    } else {
        null
    }
}

fun formatRate(rate: BigDecimal): String =
    formatAmount(rate.setScale(RATE_DECIMALS, RoundingMode.HALF_UP), RATE_DECIMALS)

/** Given by the root of the villa. */
val LocalMoney = compositionLocalOf<MoneyText> { error("No currency outside a villa") }

/** With its sign: the colour is never the only clue. */
fun Resources.signed(direction: Direction, amount: String): String =
    getString(if (direction == Direction.IN) R.string.cash_amount_in else R.string.cash_amount_out, amount)

/** Says how the amounts above were converted. Nothing in dinars. */
@Composable
fun RateNote(modifier: Modifier = Modifier, balances: Boolean = true) {
    val money = LocalMoney.current
    val rate = money.rate
    if (!money.isEuro || rate == null) return
    val operations = stringResource(R.string.rate_operations)
    Explanation(
        if (balances) {
            stringResource(R.string.rate_balances, rate.date.label(), formatRate(rate.dinars)) +
                " " + operations + " " + stringResource(R.string.rate_gap)
        } else {
            operations
        },
        modifier
    )
}
