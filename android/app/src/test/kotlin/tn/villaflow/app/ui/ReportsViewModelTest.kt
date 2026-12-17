package tn.villaflow.app.ui

import androidx.lifecycle.SavedStateHandle
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import tn.villaflow.app.Phone
import tn.villaflow.app.clockAt
import tn.villaflow.app.domain.Currency
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.Period
import tn.villaflow.app.domain.ReportExports
import tn.villaflow.app.domain.ReportSource
import tn.villaflow.app.expense
import tn.villaflow.app.snapshot
import tn.villaflow.app.ui.reports.ExportFormat
import tn.villaflow.app.ui.reports.ReportsViewModel
import tn.villaflow.app.ui.reports.Span

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(MainDispatcher::class)
class ReportsViewModelTest {
    private val phone = Phone()
    private var written: ReportSource? = null
    private var diskIsFull = false
    private val exports =
        object : ReportExports {
            override suspend fun csv(source: ReportSource): List<File> {
                if (diskIsFull) throw IOException("No space left on device")
                written = source
                return listOf(File("operations.csv"), File("caisse.csv"))
            }

            override suspend fun pdf(source: ReportSource): File {
                written = source
                return File("rapport.pdf")
            }
        }

    private fun TestScope.model(month: String? = null, currency: Currency = Currency.TND): ReportsViewModel {
        phone.store.holds(snapshot(expenses = listOf(expense("e"))))
        val app = with(phone) { open() }
        app.currency.choose(currency)
        val saved = SavedStateHandle(mapOf(ReportsViewModel.MONTH to month))
        val clock = clockAt("2026-12-16T09:00:00Z")
        return ReportsViewModel(app.villa, app.sync, app.session, exports, app.currency, clock, saved)
            .also { advanceUntilIdle() }
    }

    @Test
    fun `each choice gives its dates`() = runTest {
        val model = model()
        fun period(span: Span): Period {
            model.show(span)
            return model.state.value.period
        }
        assertEquals(Period.of(YearMonth.of(2026, 11)), period(Span.PREVIOUS_MONTH))
        assertEquals(Period.of(YearMonth.of(2026, 12)), period(Span.THIS_MONTH))
        assertEquals(Period.of(YearMonth.of(2026, 10), YearMonth.of(2026, 12)), period(Span.THREE_MONTHS))
        assertEquals(Period(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)), period(Span.YEAR))
    }

    @Test
    fun `a notification opens its month`() = runTest {
        assertEquals(Span.PREVIOUS_MONTH, model("2026-11").state.value.span)
        val older = model("2026-06").state.value
        assertEquals(Span.CUSTOM to Period.of(YearMonth.of(2026, 6)), older.span to older.period)
    }

    @Test
    fun `what is exported is what is on screen`() = runTest {
        val model = model()
        model.filter { copy(source = FundingSource.OWNER_DIRECT) }
        model.export(ExportFormat.CSV)
        assertEquals(ExportFormat.CSV, model.state.value.exporting)
        advanceUntilIdle()
        assertEquals(model.state.value.report, written?.report)
        assertEquals(2, model.state.value.export?.files?.size)
        model.onShared()
        assertNull(model.state.value.export)
    }

    @Test
    fun `an export is in the currency of the screen`() = runTest {
        model(currency = Currency.EUR).export(ExportFormat.PDF)
        advanceUntilIdle()
        assertEquals(Currency.EUR, written?.currency)
    }

    @Test
    fun `a file that cannot be written is said, and can be tried again`() = runTest {
        val model = model()
        diskIsFull = true
        model.export(ExportFormat.CSV)
        advanceUntilIdle()
        assertTrue(model.state.value.exportFailed)
        model.export(ExportFormat.PDF)
        advanceUntilIdle()
        assertEquals("rapport.pdf", model.state.value.export?.files?.single()?.name)
    }
}
