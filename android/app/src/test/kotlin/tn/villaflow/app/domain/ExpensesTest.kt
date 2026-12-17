package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tn.villaflow.app.expense

class ExpensesTest {
    private val gardener =
        expense("1", title = "Jardinier", amount = "95.500", day = 15, categoryId = "garden")
    private val power =
        expense(
            "2",
            title = "Facture électricité",
            amount = "312.480",
            day = 15,
            source = FundingSource.OWNER_DIRECT
        )
    private val paint =
        expense(
            "3",
            title = "Peinture",
            supplier = "Droguerie Slim",
            day = 12,
            source = FundingSource.MANAGER_PERSONAL
        )
    private val voided = expense("4", title = "Ampoules", amount = "18", day = 12, voided = true)
    private val all = listOf(gardener, power, paint, voided)

    private fun found(filter: ExpenseFilter) = all.matching(filter).map { it.id }

    @Test
    fun `no filter keeps everything, voided ones included`() =
        assertEquals(listOf("1", "2", "3", "4"), found(ExpenseFilter()))

    @Test
    fun `search ignores case, accents and surrounding spaces`() =
        assertEquals(listOf("2"), found(ExpenseFilter(query = " ELECTRICITE ")))

    @Test
    fun `search also looks at the supplier`() =
        assertEquals(listOf("3"), found(ExpenseFilter(query = "slim")))

    @Test
    fun `filters add up`() {
        assertEquals(listOf("2"), found(ExpenseFilter(source = FundingSource.OWNER_DIRECT)))
        assertEquals(listOf("1"), found(ExpenseFilter(categoryId = "garden")))
        assertEquals(
            emptyList<String>(),
            found(ExpenseFilter(source = FundingSource.OWNER_DIRECT, categoryId = "garden"))
        )
    }

    @Test
    fun `the total leaves voided expenses out`() {
        assertEquals(BigDecimal("457.980"), all.total().dinars)
        assertEquals("0,000", formatAmount(emptyList<Expense>().total().dinars))
    }

    @Test
    fun `days keep the order of the list`() = assertEquals(
        listOf(
            LocalDate.of(2026, 12, 15) to listOf("1", "2"),
            LocalDate.of(2026, 12, 12) to listOf("3", "4")
        ),
        all.byDay().map { (day, expenses) -> day to expenses.map { it.id } }
    )
}
