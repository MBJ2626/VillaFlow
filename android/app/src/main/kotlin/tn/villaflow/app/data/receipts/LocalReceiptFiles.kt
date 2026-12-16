package tn.villaflow.app.data.receipts

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.core.graphics.scale
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URL
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tn.villaflow.app.data.serverCall
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.DraftReceipt
import tn.villaflow.app.domain.Receipt
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptStorage

private const val PDF = "application/pdf"
private const val JPEG = "image/jpeg"

/**
 * - `cache/receipts/drafts`: picked but not saved yet
 * - `files/uploads`: saved, waiting for the network. Android never cleans this one.
 * - `cache/receipts/seen`: downloaded copies
 */
@Singleton
class LocalReceiptFiles @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val storage: ReceiptStorage
) : ReceiptFiles {
    private val cache = File(context.cacheDir, "receipts")

    override suspend fun import(uri: String): DraftReceipt = withContext(Dispatchers.IO) {
        val source = uri.toUri()
        try {
            if (context.contentResolver.getType(source) == PDF) importPdf(source) else importPhoto(source)
        } catch (e: IOException) {
            throw AppException(AppError.FILE_UNREADABLE, e)
        } catch (e: SecurityException) {
            throw AppException(AppError.FILE_UNREADABLE, e)
        }
    }

    /** A receipt whose operation waits has already moved to the uploads. */
    override fun draft(receipt: DraftReceipt): File =
        upload(receipt).takeIf { it.exists() } ?: directory("drafts", cache).resolve(receipt.storedName())

    override fun keep(receipts: List<DraftReceipt>) = receipts.forEach { draft(it).renameTo(upload(it)) }

    override fun discard(receipt: DraftReceipt) {
        draft(receipt).delete()
    }

    override suspend fun open(receipt: Receipt): File = serverCall {
        withContext(Dispatchers.IO) {
            val copy = directory("seen", cache).resolve(receipt.path.substringAfterLast('/'))
            if (!copy.exists()) {
                val partial = File.createTempFile("download", null, copy.parentFile)
                try {
                    URL(storage.link(receipt)).openStream().use { input ->
                        partial.outputStream().use(input::copyTo)
                    }
                    if (!partial.renameTo(copy)) throw IOException("Cannot keep ${copy.name}")
                } finally {
                    partial.delete()
                }
            }
            copy
        }
    }

    /** The only place other apps can be given access to. */
    override fun newPhoto(): String {
        val file = directory("photos", cache).resolve("${UUID.randomUUID()}.jpg")
        return FileProvider.getUriForFile(context, "${context.packageName}.files", file).toString()
    }

    fun upload(receipt: DraftReceipt) = directory("uploads", context.filesDir).resolve(receipt.storedName())

    /** Receipts are private: nothing already seen stays after signing out. Pending uploads do. */
    fun clearCache() {
        cache.deleteRecursively()
    }

    private fun importPdf(source: Uri): DraftReceipt {
        val receipt = newDraft(nameOf(source) ?: "document.pdf", PDF)
        val file = draft(receipt)
        val copied = open(source).use { input ->
            file.outputStream().use { input.copyAtMost(it, MAX_PDF_BYTES) }
        }
        val isPdf = file.inputStream().use { it.readText(PDF_HEADER.length) } == PDF_HEADER
        if (copied && isPdf) return receipt
        file.delete()
        throw AppException(if (copied) AppError.FILE_UNREADABLE else AppError.FILE_TOO_LARGE)
    }

    private fun importPhoto(source: Uri): DraftReceipt {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(source).use { BitmapFactory.decodeStream(it, null, bounds) }
        val longest = max(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) throw AppException(AppError.FILE_UNREADABLE)

        // Decoding at a reduced size first: a full camera picture can exceed the memory of the phone.
        val options =
            BitmapFactory.Options().apply {
                inSampleSize = 1
                while (longest / (inSampleSize * 2) >= MAX_SIDE) inSampleSize *= 2
            }
        val decoded =
            open(source).use { BitmapFactory.decodeStream(it, null, options) }
                ?: throw AppException(AppError.FILE_UNREADABLE)
        val turn = open(source).use { ExifInterface(it).rotationDegrees }

        val receipt = newDraft(photoName(source), JPEG)
        draft(receipt).outputStream().use {
            decoded.fitted().turned(turn).compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it)
        }
        if (source.isOurs()) context.contentResolver.delete(source, null, null)
        return receipt
    }

    private fun Bitmap.fitted(): Bitmap {
        val ratio = MAX_SIDE.toFloat() / max(width, height)
        return if (ratio >= 1) this else scale((width * ratio).roundToInt(), (height * ratio).roundToInt())
    }

    private fun Bitmap.turned(degrees: Int): Bitmap {
        if (degrees == 0) return this
        val turn = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(this, 0, 0, width, height, turn, true)
    }

    private fun open(uri: Uri): InputStream =
        context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")

    private fun newDraft(name: String, type: String) = DraftReceipt(UUID.randomUUID().toString(), name, type)

    /** A picture from our own camera address has a technical name that means nothing to anyone. */
    private fun photoName(uri: Uri): String {
        val name = nameOf(uri)?.takeUnless { uri.isOurs() } ?: "recu"
        return name.substringBeforeLast('.') + ".jpg"
    }

    private fun Uri.isOurs() = authority == "${context.packageName}.files"

    private fun nameOf(uri: Uri): String? = context.contentResolver
        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }

    private fun directory(name: String, parent: File) = File(parent, name).apply { mkdirs() }

    private fun DraftReceipt.storedName() = id + if (mimeType == PDF) ".pdf" else ".jpg"

    private companion object {
        const val MAX_SIDE = 2000
        const val JPEG_QUALITY = 80
        const val MAX_PDF_BYTES = 10L * 1024 * 1024
        const val PDF_HEADER = "%PDF-"
    }
}

/** False when there was more than [limit] bytes. */
private fun InputStream.copyAtMost(output: OutputStream, limit: Long): Boolean {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    while (true) {
        val read = read(buffer)
        if (read < 0) return true
        total += read
        if (total > limit) return false
        output.write(buffer, 0, read)
    }
}

private fun InputStream.readText(count: Int): String {
    val bytes = ByteArray(count)
    val read = read(bytes)
    return String(bytes, 0, max(read, 0), Charsets.ISO_8859_1)
}
