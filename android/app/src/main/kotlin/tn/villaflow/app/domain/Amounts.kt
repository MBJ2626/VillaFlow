package tn.villaflow.app.domain

import java.math.BigDecimal
import java.math.RoundingMode

private val typedAmount = Regex("""\d*[.,]?\d{0,3}""")
private val amountLimit = BigDecimal("1000000000")
const val AMOUNT_DECIMALS = 3
private const val GROUP_SEPARATOR = " "

/** Reads a typed dinar amount. Null when it is not one, or has more than 3 decimals: never rounded. */
fun parseAmount(text: String): BigDecimal? {
    val compact = text.filterNot { it.isWhitespace() || it == ' ' || it == ' ' }
    if (!typedAmount.matches(compact) || compact.none(Char::isDigit)) return null
    return compact.replace(',', '.').toBigDecimalOrNull()?.takeIf { it < amountLimit }
}

/** An amount the server accepts, with its 3 decimals. Null when it is not one, or is zero. */
fun parsePositiveAmount(text: String): BigDecimal? =
    parseAmount(text)?.takeIf { it.signum() > 0 }?.setScale(AMOUNT_DECIMALS)

val ZERO_AMOUNT: BigDecimal = BigDecimal.ZERO.setScale(AMOUNT_DECIMALS)

fun Iterable<BigDecimal>.total(): BigDecimal = fold(ZERO_AMOUNT, BigDecimal::add)

/** `1 250,500`, without the currency. */
fun formatAmount(amount: BigDecimal, decimals: Int = AMOUNT_DECIMALS): String {
    val plain = amount.setScale(decimals, RoundingMode.UNNECESSARY).abs().toPlainString()
    val grouped = plain.substringBefore('.').reversed().chunked(3).joinToString(GROUP_SEPARATOR).reversed()
    return (if (amount.signum() < 0) "-" else "") + grouped + "," + plain.substringAfter('.')
}
