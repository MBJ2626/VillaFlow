package tn.villaflow.app.data.local

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import tn.villaflow.app.domain.Currency
import tn.villaflow.app.domain.CurrencyChoices

/** Survives signing out: the same person finds their choice again. */
class SavedCurrencyChoices @Inject constructor(@ApplicationContext context: Context) : CurrencyChoices {
    private val preferences = context.getSharedPreferences("currency", Context.MODE_PRIVATE)

    override fun of(userId: String): Currency =
        Currency.entries.firstOrNull { it.name == preferences.getString(userId, null) } ?: Currency.TND

    override fun choose(userId: String, currency: Currency) =
        preferences.edit { putString(userId, currency.name) }
}
