package tn.villaflow.app.ui.stocks

import androidx.annotation.DrawableRes
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale
import tn.villaflow.app.R
import tn.villaflow.app.domain.StockLevel
import tn.villaflow.app.domain.StockReason
import tn.villaflow.app.domain.StockUnit
import tn.villaflow.app.ui.theme.Tones

/** Counted units take a plural ("12 rouleaux"); litres and kilograms a symbol ("2,5 kg"). */
private data class UnitWords(
    @StringRes val name: Int,
    @PluralsRes val count: Int?,
    @StringRes val symbol: Int?
)

private val StockUnit.words: UnitWords
    get() = when (this) {
        StockUnit.UNIT -> UnitWords(R.string.stock_unit_unit, R.plurals.stock_count_unit, null)
        StockUnit.ROLL -> UnitWords(R.string.stock_unit_roll, R.plurals.stock_count_roll, null)
        StockUnit.PACK -> UnitWords(R.string.stock_unit_pack, R.plurals.stock_count_pack, null)
        StockUnit.BOTTLE -> UnitWords(R.string.stock_unit_bottle, R.plurals.stock_count_bottle, null)
        StockUnit.BOX -> UnitWords(R.string.stock_unit_box, R.plurals.stock_count_box, null)
        StockUnit.BAG -> UnitWords(R.string.stock_unit_bag, R.plurals.stock_count_bag, null)
        StockUnit.LITER -> UnitWords(R.string.stock_unit_liter, null, R.string.stock_symbol_liter)
        StockUnit.KG -> UnitWords(R.string.stock_unit_kg, null, R.string.stock_symbol_kg)
    }

@get:StringRes
val StockUnit.label: Int get() = words.name

/** "kg" or "L" next to a quantity field; counted units need none. */
@Composable
fun StockUnit.symbolOrNull(): String? = words.symbol?.let { stringResource(it) }

/** 1 234,5 in French, at most three decimals. */
fun BigDecimal.quantityNumber(): String = NumberFormat.getNumberInstance(Locale.FRANCE)
    .apply { maximumFractionDigits = 3 }
    .format(this)

@Composable
fun quantityText(quantity: BigDecimal, unit: StockUnit): String {
    val resources = LocalResources.current
    val number = quantity.quantityNumber()
    val words = unit.words
    return if (words.count != null) {
        resources.getQuantityString(words.count, quantity.toInt(), number)
    } else {
        resources.getString(R.string.stock_quantity_symbol, number, resources.getString(words.symbol!!))
    }
}

/** A level never shows by its colour alone: icon and words go with it. */
data class LevelVisual(@StringRes val label: Int, @DrawableRes val icon: Int, val tone: Tones)

val StockLevel.visual: LevelVisual
    get() = when (this) {
        StockLevel.AVAILABLE -> LevelVisual(R.string.stock_level_available, R.drawable.ic_check, Tones.GREEN)
        StockLevel.LOW -> LevelVisual(R.string.stock_level_low, R.drawable.ic_warning, Tones.AMBER)
        StockLevel.OUT -> LevelVisual(R.string.stock_level_out, R.drawable.ic_close, Tones.ORANGE)
    }

@Composable
fun LevelBadge(level: StockLevel) {
    val visual = level.visual
    val tone = visual.tone.current
    Row(
        Modifier
            .background(tone.container, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            painterResource(visual.icon),
            contentDescription = null,
            tint = tone.content,
            modifier = Modifier.size(14.dp)
        )
        Text(
            stringResource(visual.label),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = tone.content
        )
    }
}

@get:StringRes
val StockReason.label: Int
    get() = when (this) {
        StockReason.INITIAL -> R.string.stock_reason_initial
        StockReason.PURCHASE -> R.string.stock_reason_purchase
        StockReason.RESTOCK -> R.string.stock_reason_restock
        StockReason.RETURN -> R.string.stock_reason_return
        StockReason.CONSUMPTION -> R.string.stock_reason_consumption
        StockReason.DAMAGED -> R.string.stock_reason_damaged
        StockReason.OTHER -> R.string.stock_reason_other
        StockReason.COUNT -> R.string.stock_reason_count
        StockReason.ENTRY_ERROR -> R.string.stock_reason_entry_error
        StockReason.DIFFERENCE -> R.string.stock_reason_difference
        StockReason.REVERSAL -> R.string.stock_reason_reversal
    }
