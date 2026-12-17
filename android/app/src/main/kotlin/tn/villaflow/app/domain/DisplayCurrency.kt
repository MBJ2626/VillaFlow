package tn.villaflow.app.domain

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/** The currency the signed-in person reads. It changes nothing for the other member. */
@Singleton
class DisplayCurrency @Inject constructor(
    private val session: SessionStore,
    private val choices: CurrencyChoices,
    scope: CoroutineScope
) {
    private val choicesMade = MutableStateFlow(0)

    val chosen: StateFlow<Currency> =
        combine(session.state, choicesMade) { state, _ ->
            (state as? SessionState.Ready)?.let { choices.of(it.me.userId) } ?: Currency.TND
        }.stateIn(scope, SharingStarted.Eagerly, Currency.TND)

    fun choose(currency: Currency) {
        val me = session.me ?: return
        choices.choose(me.userId, currency)
        choicesMade.update { it + 1 }
    }
}
