package tn.villaflow.app.export

import android.content.res.Resources
import java.io.OutputStream
import java.time.Instant
import tn.villaflow.app.R
import tn.villaflow.app.domain.ListedOperation
import tn.villaflow.app.domain.LocalState
import tn.villaflow.app.domain.Money
import tn.villaflow.app.domain.ReportSource
import tn.villaflow.app.ui.MoneyText
import tn.villaflow.app.ui.cash.title
import tn.villaflow.app.ui.expenses.visual
import tn.villaflow.app.ui.formatRate
import tn.villaflow.app.ui.label
import tn.villaflow.app.ui.reports.label
import tn.villaflow.app.ui.reports.words

/** The report of a period, ready to print on A4. */
class PdfReport(
    private val resources: Resources,
    private val source: ReportSource,
    private val writtenAt: Instant
) {
    private val report = source.report
    private val money = MoneyText(resources, source.currency, source.data.rate)
    private val categories = source.data.categories.associate { it.id to it.name }

    /** Laid out twice: the first time only counts the pages. */
    fun write(output: OutputStream) {
        val pages = layOut(null).close()
        layOut(pages).save(output)
    }

    private fun layOut(pages: Int?): PdfPages = PdfPages { page ->
        text(R.string.pdf_page, page, pages ?: page)
    }.apply {
        head()
        totals()
        expenses()
        cash()
        advances()
        reimbursements()
        receipts()
    }

    private fun PdfPages.head() {
        title(source.villa.name)
        source.villa.address?.let { muted(it) }
        title(text(R.string.pdf_title, report.period.label(resources)))
        if (report.filter.isPartial || report.filter.includeVoided) {
            val filters = report.filter.words(resources, source.data).joinToString(", ")
            muted(text(R.string.pdf_filters, filters))
        }
        muted(text(R.string.pdf_written, writtenAt.label()))
        val rate = money.rate
        if (money.isEuro && rate != null) {
            muted(text(R.string.pdf_rate, rate.date.label(), formatRate(rate.dinars)))
        }
    }

    private fun PdfPages.totals() {
        heading(text(R.string.report_spent))
        figure(full(report.spent))
        muted(
            resources.getQuantityString(R.plurals.home_count, report.expenseCount, report.expenseCount)
        )
        val sources =
            report.sources.map {
                listOf(text(it.source.visual.label), amount(it.amount), percent(it.percent))
            }
        shares(R.string.report_by_source, R.string.export_source, sources)
        val byCategory =
            report.categories.map {
                val name = it.category?.name ?: text(R.string.home_other_categories)
                listOf(name, amount(it.amount), percent(it.percent))
            }
        shares(R.string.report_by_category, R.string.category_label, byCategory)
    }

    private fun PdfPages.shares(title: Int, label: Int, rows: List<List<String>>) {
        if (rows.isEmpty()) return
        heading(text(title))
        table(
            listOf(
                PdfColumn(text(label), 5f),
                PdfColumn(text(R.string.pdf_amount, money.symbol), 2f, isAmount = true),
                PdfColumn(text(R.string.pdf_share), 1f, isAmount = true)
            ),
            rows.map { PdfRow(it) }
        )
    }

    private fun PdfPages.expenses() {
        val expenses = report.operations.filterIsInstance<ListedOperation.OfExpense>().reversed()
        heading(text(R.string.pdf_expenses))
        if (expenses.isEmpty()) return muted(text(R.string.report_no_expense))
        table(
            listOf(
                PdfColumn(text(R.string.export_date), 1.7f),
                PdfColumn(text(R.string.title_label), 4f),
                PdfColumn(text(R.string.category_label), 2.6f),
                PdfColumn(text(R.string.export_source), 1.8f),
                PdfColumn(text(R.string.entered_by), 1.6f),
                PdfColumn(text(R.string.pdf_amount, money.symbol), 1.8f, isAmount = true)
            ),
            expenses.map { (expense) ->
                val content = expense.content
                PdfRow(
                    listOf(
                        content.date.label(),
                        content.title,
                        categories[content.categoryId].orEmpty(),
                        text(content.source.visual.label),
                        expense.authorName,
                        amount(expense.money)
                    ),
                    detail = listOfNotNull(
                        content.supplier,
                        money.original(expense.money, expense.rate),
                        remark(expense.voiding?.reason, expense.local)
                    ),
                    isStruck = expense.voiding != null
                )
            } +
                PdfRow(
                    listOf("", text(R.string.list_total), "", "", "", amount(report.spent)),
                    isTotal = true
                )
        )
    }

    private fun PdfPages.cash() {
        val cash = report.cash
        heading(text(R.string.cash_title))
        facts(
            text(R.string.report_cash_opening) to full(cash.opening),
            text(R.string.cash_in) to full(cash.totals.moneyIn),
            text(R.string.cash_out) to full(cash.totals.moneyOut),
            text(R.string.report_cash_closing) to full(cash.closing)
        )
        if (report.filter.isPartial) muted(text(R.string.report_cash_partial))
        if (cash.lines.isEmpty()) return
        table(
            listOf(
                PdfColumn(text(R.string.export_date), 1.7f),
                PdfColumn(text(R.string.export_movement), 5f),
                PdfColumn(text(R.string.entered_by), 1.6f),
                PdfColumn(text(R.string.pdf_amount, money.symbol), 2f, isAmount = true),
                PdfColumn(text(R.string.pdf_balance, money.symbol), 2f, isAmount = true)
            ),
            cash.lines.reversed().map { (movement, balance) ->
                PdfRow(
                    listOf(
                        movement.content.date.label(),
                        movement.title(resources),
                        movement.authorName,
                        movement.signedSymbol + amount(movement.money),
                        balance?.let(::amount).orEmpty()
                    ),
                    detail = listOfNotNull(
                        movement.content.note,
                        money.original(movement.money, movement.rate),
                        remark(movement.voidReason, movement.local)
                    ),
                    isStruck = movement.isVoided
                )
            }
        )
    }

    private fun PdfPages.advances() {
        heading(text(R.string.advances_title))
        facts(
            text(R.string.report_advanced) to full(report.advanced),
            text(R.string.report_reimbursed) to full(report.reimbursed),
            text(R.string.report_remaining) to full(report.remaining)
        )
        if (report.advances.isEmpty()) return
        table(
            listOf(
                PdfColumn(text(R.string.export_date), 1.7f),
                PdfColumn(text(R.string.title_label), 5f),
                PdfColumn(text(R.string.advances_advanced), 2f, isAmount = true),
                PdfColumn(text(R.string.advances_reimbursed), 2f, isAmount = true),
                PdfColumn(text(R.string.advances_due), 2f, isAmount = true)
            ),
            report.advances.map {
                PdfRow(
                    listOf(
                        it.date.label(),
                        it.title,
                        amount(it.money),
                        amount(Money.of(it.reimbursed, it.rate)),
                        amount(money.today(it.remaining))
                    )
                )
            }
        )
    }

    private fun PdfPages.reimbursements() {
        val all = report.operations.filterIsInstance<ListedOperation.OfReimbursement>().reversed()
        if (all.isEmpty()) return
        heading(text(R.string.advances_tab_reimbursements))
        table(
            listOf(
                PdfColumn(text(R.string.export_date), 1.7f),
                PdfColumn(text(R.string.reimbursement_parts), 5f),
                PdfColumn(text(R.string.reimbursement_source), 2f),
                PdfColumn(text(R.string.pdf_amount, money.symbol), 2f, isAmount = true)
            ),
            all.map { (reimbursement) ->
                PdfRow(
                    listOf(
                        reimbursement.content.date.label(),
                        reimbursement.parts.joinToString { it.title },
                        text(reimbursement.content.source.visual.label),
                        amount(reimbursement.money)
                    ),
                    detail = listOfNotNull(
                        money.original(reimbursement.money, reimbursement.rate),
                        remark(reimbursement.voidReason, reimbursement.local)
                    ),
                    isStruck = reimbursement.voidReason != null
                )
            }
        )
    }

    private fun PdfPages.receipts() {
        val withReceipts = report.operations.reversed().filter { source.receiptNames(it.id).isNotEmpty() }
        heading(text(R.string.detail_receipts))
        if (withReceipts.isEmpty()) return muted(text(R.string.pdf_no_receipt))
        table(
            listOf(
                PdfColumn(text(R.string.export_date), 1.7f),
                PdfColumn(text(R.string.pdf_operation), 4f),
                PdfColumn(text(R.string.pdf_files), 6f)
            ),
            withReceipts.map { operation ->
                val name =
                    when (operation) {
                        is ListedOperation.OfExpense -> operation.expense.content.title
                        is ListedOperation.OfMovement -> operation.movement.title(resources)
                        is ListedOperation.OfReimbursement -> text(R.string.reimbursement_title)
                    }
                PdfRow(listOf(operation.date.label(), name, source.receiptNames(operation.id)))
            }
        )
    }

    private fun remark(voidReason: String?, local: LocalState?) = when {
        voidReason != null -> text(R.string.voided_reason, voidReason)
        local == LocalState.WAITING -> text(R.string.waiting)
        else -> null
    }

    private fun amount(value: Money) = money.bare(value)

    private fun full(value: Money) = money.full(value)

    private fun percent(value: Int) = text(R.string.percent, value)

    private fun text(id: Int, vararg values: Any) = resources.getString(id, *values)
}
