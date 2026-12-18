package tn.villaflow.app.ui.reports

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.DisplayCurrency
import tn.villaflow.app.domain.Period
import tn.villaflow.app.domain.Report
import tn.villaflow.app.domain.ReportExports
import tn.villaflow.app.domain.ReportFilter
import tn.villaflow.app.domain.ReportSource
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.StockReport
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.VillaData
import tn.villaflow.app.domain.authors
import tn.villaflow.app.domain.report
import tn.villaflow.app.domain.stockReport
import tn.villaflow.app.ui.VillaListViewModel

private const val MONTHS_BEFORE = 2L

enum class Span { PREVIOUS_MONTH, THIS_MONTH, THREE_MONTHS, YEAR, CUSTOM }

enum class ExportFormat(val mimeType: String) { CSV("text/csv"), PDF("application/pdf") }

data class ReadyExport(val files: List<File>, val format: ExportFormat)

data class ReportsState(
    val today: LocalDate,
    val span: Span = Span.THIS_MONTH,
    /** For [Span.CUSTOM]. */
    val chosen: Period? = null,
    val filter: ReportFilter = ReportFilter(),
    val data: VillaData? = null,
    /** Being written. */
    val exporting: ExportFormat? = null,
    /** Written, and not offered to other apps yet. */
    val export: ReadyExport? = null,
    val exportFailed: Boolean = false
) {
    private val month get() = YearMonth.from(today)
    val period: Period =
        when (span) {
            Span.PREVIOUS_MONTH -> Period.of(month.minusMonths(1))
            Span.THIS_MONTH -> Period.of(month)
            Span.THREE_MONTHS -> Period.of(month.minusMonths(MONTHS_BEFORE), month)
            Span.YEAR -> Period.of(month.withMonth(1), month.withMonth(12))
            Span.CUSTOM -> chosen ?: Period.of(month)
        }
    val report: Report? by lazy { data?.report(period, filter, today) }

    /** Not filtered: a movement of stock has no category, source or amount of its own. */
    val stock: StockReport? by lazy { data?.stockReport(period)?.takeUnless { it.isEmpty } }
    val authors: List<Pair<String, String>> get() = data?.authors().orEmpty()
}

@HiltViewModel
class ReportsViewModel @Inject constructor(
    villa: CurrentVilla,
    sync: Synchronizer,
    private val session: SessionStore,
    private val exports: ReportExports,
    private val currency: DisplayCurrency,
    private val clock: Clock,
    saved: SavedStateHandle
) : VillaListViewModel(villa, sync) {
    private val mutableState = MutableStateFlow(ReportsState(LocalDate.now(clock)))
    val state: StateFlow<ReportsState> = mutableState.asStateFlow()

    init {
        // A notification opens the month it is about.
        saved.get<String>(MONTH)?.let { show(Period.of(YearMonth.parse(it))) }
        follow { data -> mutableState.update { it.copy(data = data) } }
    }

    fun onShown() = mutableState.update { it.copy(today = LocalDate.now(clock)) }

    fun show(span: Span) = mutableState.update { it.copy(span = span, exportFailed = false) }

    fun show(period: Period) = mutableState.update { before ->
        val known = Span.entries.firstOrNull { it != Span.CUSTOM && before.copy(span = it).period == period }
        before.copy(span = known ?: Span.CUSTOM, chosen = period, exportFailed = false)
    }

    fun filter(change: ReportFilter.() -> ReportFilter) =
        mutableState.update { it.copy(filter = it.filter.change(), exportFailed = false) }

    /** What is shared is what is on screen. */
    fun export(format: ExportFormat) {
        val shown = state.value
        val villa = session.villa ?: return
        val source = ReportSource(villa, shown.data ?: return, shown.report ?: return, currency.chosen.value)
        if (shown.exporting != null) return
        mutableState.update { it.copy(exporting = format, exportFailed = false) }
        viewModelScope.launch {
            val files =
                try {
                    when (format) {
                        ExportFormat.CSV -> exports.csv(source)
                        ExportFormat.PDF -> listOf(exports.pdf(source))
                    }
                } catch (_: IOException) {
                    null
                }
            mutableState.update {
                it.copy(
                    exporting = null,
                    export = files?.let { written -> ReadyExport(written, format) },
                    exportFailed = files == null
                )
            }
        }
    }

    fun onShared() = mutableState.update { it.copy(export = null) }

    companion object {
        const val MONTH = "month"
    }
}
