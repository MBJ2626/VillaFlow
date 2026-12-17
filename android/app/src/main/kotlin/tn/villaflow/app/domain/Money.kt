package tn.villaflow.app.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

const val EURO_DECIMALS = 2

/** What a person chose to read. The accounts are always in dinars. */
enum class Currency { TND, EUR }

/** [dinars] for one euro, as published on [date]. */
data class ExchangeRate(val dinars: BigDecimal, val date: LocalDate)

/** [euros] only exists to be shown. Null as long as no rate is known. */
data class Money(val dinars: BigDecimal, val euros: BigDecimal?) {
    /** Adds what is shown, so that a total is always the sum of its lines. */
    operator fun plus(other: Money) =
        Money(dinars + other.dinars, if (euros == null || other.euros == null) null else euros + other.euros)

    companion object {
        val ZERO = Money(ZERO_AMOUNT, BigDecimal.ZERO.setScale(EURO_DECIMALS))

        /** [rate] is in dinars for one euro. */
        fun of(dinars: BigDecimal, rate: BigDecimal?) =
            Money(dinars, rate?.let { dinars.divide(it, EURO_DECIMALS, RoundingMode.HALF_UP) })
    }
}

fun Iterable<Money>.sum(): Money = fold(Money.ZERO, Money::plus)

/** Where the choice is kept: on this phone, for each account. */
interface CurrencyChoices {
    fun of(userId: String): Currency

    fun choose(userId: String, currency: Currency)
}
