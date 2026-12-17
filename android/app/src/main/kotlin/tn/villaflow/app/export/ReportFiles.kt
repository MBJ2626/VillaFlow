package tn.villaflow.app.export

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.Clock
import java.time.Duration
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tn.villaflow.app.R
import tn.villaflow.app.domain.Period
import tn.villaflow.app.domain.ReportExports
import tn.villaflow.app.domain.ReportSource

/** The app that receives a file may still be reading it. */
private val KEPT = Duration.ofHours(1)

/** Also named in res/xml/file_paths.xml. */
private const val FOLDER = "exports"

class ReportFiles @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: Clock
) : ReportExports {
    private val folder get() = File(context.cacheDir, FOLDER)

    override suspend fun csv(source: ReportSource): List<File> = withContext(Dispatchers.IO) {
        val tables = ReportTables(context.resources, source)
        listOf(
            R.string.export_file_operations to tables.operations(),
            R.string.export_file_cash to tables.cash()
        ).map { (name, text) -> newFile(name, source.report.period, "csv").apply { writeText(text) } }
    }

    override suspend fun pdf(source: ReportSource): File = withContext(Dispatchers.IO) {
        newFile(R.string.export_file_report, source.report.period, "pdf").also { file ->
            file.outputStream().use { PdfReport(context.resources, source, clock.instant()).write(it) }
        }
    }

    /** Nothing of the villa stays after signing out. */
    fun clear() {
        folder.deleteRecursively()
    }

    private fun newFile(name: Int, period: Period, extension: String): File {
        folder.mkdirs()
        val oldest = clock.millis() - KEPT.toMillis()
        folder.listFiles().orEmpty().filter { it.lastModified() < oldest }.forEach { it.delete() }
        return File(folder, "${context.getString(name, period.fileName())}.$extension")
    }

    private fun Period.fileName() = month?.toString() ?: "${from}_$to"
}
