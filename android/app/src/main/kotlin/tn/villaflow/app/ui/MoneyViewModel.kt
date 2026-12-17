package tn.villaflow.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import tn.villaflow.app.domain.Currency
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.DisplayCurrency
import tn.villaflow.app.domain.ExchangeRate

data class MoneyState(val currency: Currency, val rate: ExchangeRate?)

@HiltViewModel
class MoneyViewModel @Inject constructor(private val display: DisplayCurrency, villa: CurrentVilla) :
    ViewModel() {
    val state: StateFlow<MoneyState> =
        combine(display.chosen, villa.data) { currency, data -> MoneyState(currency, data?.rate) }
            .stateIn(
                viewModelScope,
                SharingStarted.Eagerly,
                MoneyState(display.chosen.value, villa.data.value?.rate)
            )

    fun choose(currency: Currency) = display.choose(currency)
}
