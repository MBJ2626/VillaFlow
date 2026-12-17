package tn.villaflow.app.domain

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tn.villaflow.app.Phone

@OptIn(ExperimentalCoroutinesApi::class)
class DisplayCurrencyTest {
    @Test
    fun `dinars until the person chooses, then their choice comes back with them`() = runTest {
        val phone = Phone()
        val app = with(phone) { open() }
        advanceUntilIdle()
        assertEquals(Currency.TND, app.currency.chosen.value)
        app.currency.choose(Currency.EUR)
        advanceUntilIdle()
        assertEquals(Currency.EUR, app.currency.chosen.value)

        val reopened = with(phone) { open() }
        advanceUntilIdle()
        assertEquals(Currency.EUR, reopened.currency.chosen.value)
        assertEquals(Currency.TND, phone.currencies.of("someone else"))
    }
}
