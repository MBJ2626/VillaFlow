package tn.villaflow.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import tn.villaflow.app.data.receipts.LocalReceiptFiles
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.DraftReceipt
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.Receipt
import tn.villaflow.app.domain.ReceiptStorage

/** Pictures need the real Android decoder. */
@RunWith(AndroidJUnit4::class)
class LocalReceiptFilesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = LocalReceiptFiles(context, NoStorage)

    @Test
    fun aCameraPictureIsReducedAndTurnedUpright() = runBlocking {
        val address = files.newPhoto()
        val picture = createBitmap(4000, 3000)
        picture.eraseColor(Color.BLUE)
        // The left half is red: upright, it must end at the top.
        for (x in 0 until 2000 step 500) {
            val stripe = IntArray(500 * 3000) { Color.RED }
            picture.setPixels(stripe, 0, 500, x, 0, 500, 3000)
        }
        context.contentResolver.openOutputStream(address.toUri())!!.use {
            picture.compress(Bitmap.CompressFormat.JPEG, 95, it)
        }
        context.contentResolver.openFileDescriptor(address.toUri(), "rw")!!.use {
            ExifInterface(it.fileDescriptor).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, "${ExifInterface.ORIENTATION_ROTATE_90}")
                saveAttributes()
            }
        }

        val receipt = files.import(address)

        val kept = BitmapFactory.decodeFile(files.draft(receipt).path)
        assertEquals("image/jpeg", receipt.mimeType)
        assertEquals("recu.jpg", receipt.fileName)
        assertEquals(1500 to 2000, kept.width to kept.height)
        assertTrue(Color.red(kept[750, 200]) > 200)
        assertTrue(Color.blue(kept[750, 1800]) > 200)
        files.discard(receipt)
        assertFalse(files.draft(receipt).exists())
    }

    @Test
    fun aFileThatIsNoPictureIsRefused() = runBlocking {
        val file = File(context.cacheDir, "fake.jpg").apply { writeText("not a picture") }
        try {
            files.import(file.toUri().toString())
            fail("accepted")
        } catch (e: AppException) {
            assertEquals(AppError.FILE_UNREADABLE, e.error)
        } finally {
            file.delete()
        }
        Unit
    }

    private object NoStorage : ReceiptStorage {
        override suspend fun upload(
            villaId: String,
            operation: OperationRef,
            receipt: DraftReceipt,
            bytes: ByteArray
        ) = Unit

        override suspend fun uploadTaskPhoto(
            villaId: String,
            taskId: String,
            photo: DraftReceipt,
            bytes: ByteArray
        ) = Unit

        override suspend fun link(receipt: Receipt) = ""
    }
}
