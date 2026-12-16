package tn.villaflow.app.ui

import android.graphics.pdf.PdfDocument
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import tn.villaflow.app.MainActivity
import tn.villaflow.app.ui.operations.ReceiptViewer

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ReceiptViewerTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun twoFingersEnlargeAPdf() {
        val file = File(compose.activity.cacheDir, "viewer.pdf")
        PdfDocument().apply {
            finishPage(startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create()))
            file.outputStream().use(::writeTo)
            close()
        }
        compose.runOnUiThread {
            compose.activity.setContent { ReceiptViewer("facture.pdf", "application/pdf", { file }, {}) }
        }
        compose.waitUntilAtLeastOneExists(hasContentDescription("Page 1"), 5_000)
        val page = compose.onNodeWithContentDescription("Page 1")
        val before = page.fetchSemanticsNode().size.width
        page.performTouchInput {
            pinch(
                start0 = center - Offset(60f, 0f),
                end0 = center - Offset(240f, 0f),
                start1 = center + Offset(60f, 0f),
                end1 = center + Offset(240f, 0f)
            )
        }
        compose.waitForIdle()
        assertTrue(page.fetchSemanticsNode().size.width > before * 2)
        file.delete()
    }
}
