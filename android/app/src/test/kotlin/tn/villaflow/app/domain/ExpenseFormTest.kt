package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExpenseFormTest {
    private val filled =
        ExpenseForm(
            operationId = "op",
            date = "2026-12-16",
            amount = "1 250,5",
            title = "  Produits piscine ",
            categoryId = "pool"
        )

    @Test
    fun `a filled form becomes clean content`() = assertEquals(
        ExpenseContent(
            title = "Produits piscine",
            categoryId = "pool",
            amount = BigDecimal("1250.500"),
            date = LocalDate.of(2026, 12, 16),
            source = FundingSource.CASHBOX,
            supplier = null,
            paymentMethod = null,
            description = null
        ),
        filled.copy(supplier = "  ", description = "").content()
    )

    @Test
    fun `each missing field has its own error`() {
        val empty = ExpenseForm(operationId = "op", date = "2026-12-16")
        assertEquals(
            mapOf(
                OperationField.AMOUNT to AppError.AMOUNT_INVALID,
                OperationField.TITLE to AppError.TITLE_REQUIRED,
                OperationField.CATEGORY to AppError.CATEGORY_REQUIRED
            ),
            empty.errors()
        )
        assertNull(empty.content())
        assertTrue(filled.errors().isEmpty())
    }

    @Test
    fun `zero and a fourth decimal are refused, never rounded`() {
        listOf("0", "0,000", "12,3456", "-5").forEach {
            assertEquals(
                AppError.AMOUNT_INVALID,
                filled.copy(amount = it).errors()[OperationField.AMOUNT],
                it
            )
        }
    }

    @Test
    fun `editing starts from the saved content`() {
        val content = filled.copy(supplier = "Azur", paymentMethod = PaymentMethod.CARD).content()!!
        assertEquals(content, ExpenseForm.of(content, "other").content())
    }

    @Test
    fun `an expense fits in the cash it already took`() {
        val balance = BigDecimal("10.000")
        assertTrue(filled.copy(amount = "10,001").exceedsCash(balance, original = null))
        assertEquals(false, filled.copy(amount = "10").exceedsCash(balance, original = null))
        val original = filled.copy(amount = "50").content()
        assertEquals(false, filled.copy(amount = "60").exceedsCash(balance, original))
        assertTrue(filled.copy(amount = "60,001").exceedsCash(balance, original))
        val personal = original!!.copy(source = FundingSource.MANAGER_PERSONAL)
        assertTrue(filled.copy(amount = "60").exceedsCash(balance, personal))
        assertEquals(
            false,
            filled.copy(amount = "999", source = FundingSource.OWNER_DIRECT).exceedsCash(balance, null)
        )
    }
}
