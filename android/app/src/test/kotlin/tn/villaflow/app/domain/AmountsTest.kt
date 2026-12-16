package tn.villaflow.app.domain

import java.math.BigDecimal
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

class AmountsTest {
    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "1500|1500",
            "1 250,500|1250.500",
            "1250.5|1250.5",
            "0|0",
            "0,001|0.001",
            ",5|0.5",
            "12,|12",
            "999999999,999|999999999.999"
        ]
    )
    fun `reads what people type`(typed: String, expected: String) {
        assertEquals(0, BigDecimal(expected).compareTo(parseAmount(typed)))
    }

    @Test
    fun `reads back its own formatting`() {
        val amount = BigDecimal("1250.500")
        assertEquals(0, amount.compareTo(parseAmount(formatAmount(amount))))
    }

    @ParameterizedTest
    @ValueSource(
        strings = ["", " ", ",", "1,2345", "-5", "1,2,3", "1.250,5", "1e3", "abc", "NaN", "1000000000"]
    )
    fun `refuses the rest without rounding`(typed: String) {
        assertNull(parseAmount(typed))
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "0|0,000",
            "185.5|185,500",
            "1250.5|1 250,500",
            "1234567.891|1 234 567,891",
            "-42.35|-42,350"
        ]
    )
    fun `always shows three decimals`(amount: String, expected: String) {
        assertEquals(expected, formatAmount(BigDecimal(amount)))
    }
}
