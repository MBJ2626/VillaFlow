package tn.villaflow.app.domain

import java.io.File

/** What an export needs besides the figures: names and receipts. */
data class ReportSource(
    val villa: Villa,
    val data: VillaData,
    val report: Report,
    val currency: Currency = Currency.TND
)

/** Writes on this phone the files a person shares. */
interface ReportExports {
    /** The operations, and the cashbox with its running balance. */
    suspend fun csv(source: ReportSource): List<File>

    suspend fun pdf(source: ReportSource): File
}
