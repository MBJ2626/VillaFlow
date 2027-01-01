package tn.villaflow.app.ui.operations

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tn.villaflow.app.R
import tn.villaflow.app.domain.DraftReceipt
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.VillaButton
import tn.villaflow.app.ui.components.VillaOutlinedButton

private const val PDF = "application/pdf"
private const val MAX_ZOOM = 5f
private const val PDF_PAGE_WIDTH = 2000
private val thumbnail = 88.dp

/**
 * [prominent] where the receipt is what people start with, as for an expense. Without [documents], photos
 * only: no PDF.
 */
@Composable
fun ReceiptPicker(
    receipts: List<DraftReceipt>,
    drafts: ReceiptDrafts,
    prominent: Boolean = true,
    documents: Boolean = true,
    takeText: String = stringResource(R.string.receipt_take)
) {
    val (importing, error) = drafts.state.collectAsStateWithLifecycle().value
    // Kept across a restart: Android may close the app while the camera is open.
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    val camera =
        rememberLauncherForActivityResult(TakePicture()) { taken ->
            if (taken) drafts.add(listOfNotNull(photo))
        }
    val gallery =
        rememberLauncherForActivityResult(PickMultipleVisualMedia()) { uris ->
            drafts.add(uris.map { it.toString() })
        }
    val pdfs =
        rememberLauncherForActivityResult(OpenMultipleDocuments()) { uris ->
            drafts.add(uris.map { it.toString() })
        }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (receipts.isNotEmpty()) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                receipts.forEach { receipt ->
                    Box {
                        ReceiptThumbnail(drafts.fileOf(receipt), receipt.mimeType, receipt.fileName)
                        IconButton(
                            onClick = { drafts.remove(receipt) },
                            colors =
                            IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                            ),
                            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(32.dp)
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_close),
                                stringResource(R.string.receipt_remove, receipt.fileName),
                                Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
        val takePhoto = {
            val address = drafts.newPhoto()
            photo = address
            try {
                camera.launch(address.toUri())
            } catch (_: ActivityNotFoundException) {
                drafts.noCamera()
            }
        }
        val cameraButton = Modifier.fillMaxWidth().heightIn(min = if (prominent) 52.dp else 48.dp)
        if (prominent) {
            VillaButton(takePhoto, cameraButton, !importing, MaterialTheme.shapes.medium) {
                IconAndText(R.drawable.ic_camera, takeText)
            }
        } else {
            VillaOutlinedButton(takePhoto, cameraButton, !importing, MaterialTheme.shapes.medium) {
                IconAndText(R.drawable.ic_camera, takeText)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VillaOutlinedButton(
                onClick = { gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                enabled = !importing,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) { IconAndText(R.drawable.ic_image, stringResource(R.string.receipt_gallery)) }
            if (documents) {
                VillaOutlinedButton(
                    onClick = { pdfs.launch(arrayOf(PDF)) },
                    enabled = !importing,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) { IconAndText(R.drawable.ic_document, stringResource(R.string.receipt_pdf)) }
            }
        }
        if (importing) {
            Text(stringResource(R.string.receipt_preparing), style = MaterialTheme.typography.bodySmall)
        }
        ErrorMessage(error)
    }
}

@Composable
private fun IconAndText(@DrawableRes icon: Int, text: String) {
    Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp))
    Text(text, modifier = Modifier.padding(start = 8.dp), fontWeight = FontWeight.SemiBold)
}

/** A photo, or the name of a PDF. A null [file] is still on its way. */
@Composable
fun ReceiptThumbnail(file: File?, mimeType: String, name: String, modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier.size(thumbnail)
    ) {
        if (mimeType == PDF) {
            Column(
                Modifier.padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(painterResource(R.drawable.ic_document), contentDescription = null)
                Text(
                    name,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            AsyncImage(model = file, contentDescription = name, contentScale = ContentScale.Crop)
        }
    }
}

/** Full screen. [open] gives null when the file cannot be fetched now. */
@Composable
fun ReceiptViewer(name: String, mimeType: String, open: suspend () -> File?, onClose: () -> Unit) {
    val file by produceState<Result<File?>?>(null) { value = Result.success(open()) }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(end = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White)
                ) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close)) }
                Text(name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.fillMaxSize().clipToBounds(), Alignment.Center) {
                val loaded = file
                val content = loaded?.getOrNull()
                when {
                    loaded == null -> CircularProgressIndicator(color = Color.White)
                    content == null -> Unreadable()
                    mimeType == PDF -> PdfPages(content)
                    else -> ZoomablePhoto(content, name)
                }
            }
        }
    }
}

@Composable
private fun Unreadable() {
    Text(
        stringResource(R.string.receipt_unavailable),
        color = Color.White,
        modifier = Modifier.padding(24.dp)
    )
}

@Composable
private fun ZoomablePhoto(file: File, name: String) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    AsyncImage(
        model = file,
        contentDescription = name,
        contentScale = ContentScale.Fit,
        modifier =
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, change, _ ->
                    zoom = (zoom * change).coerceIn(1f, MAX_ZOOM)
                    // The photo never leaves the screen completely.
                    val room = Offset(size.width * (zoom - 1) / 2, size.height * (zoom - 1) / 2)
                    val moved = offset + pan
                    offset = Offset(moved.x.coerceIn(-room.x, room.x), moved.y.coerceIn(-room.y, room.y))
                }
            }.graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                translationX = offset.x
                translationY = offset.y
            }
    )
}

@Composable
private fun PdfPages(file: File) {
    val count by produceState<Int?>(null, file) {
        value =
            withContext(Dispatchers.IO) {
                try {
                    file.renderer().use { it.pageCount }
                } catch (_: IOException) {
                    0
                } catch (_: SecurityException) {
                    // Protected by a password.
                    0
                }
            }
    }
    when (val pages = count) {
        null -> CircularProgressIndicator(color = Color.White)
        0 -> Unreadable()
        else -> {
            var zoom by remember { mutableFloatStateOf(1f) }
            // One finger scrolls, two fingers enlarge.
            BoxWithConstraints(Modifier.fillMaxSize().onPinch { zoom = (zoom * it).coerceIn(1f, MAX_ZOOM) }) {
                val width = maxWidth * zoom
                Box(Modifier.horizontalScroll(rememberScrollState())) {
                    LazyColumn(
                        Modifier.width(width).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items((0 until pages).toList()) { PdfPage(file, it) }
                    }
                }
            }
        }
    }
}

/** Sees two fingers before the lists inside, which would otherwise take them for a scroll. */
private fun Modifier.onPinch(onZoom: (Float) -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } > 1) {
                onZoom(event.calculateZoom())
                event.changes.forEach { it.consume() }
            }
        } while (event.changes.any { it.pressed })
    }
}

@Composable
private fun PdfPage(file: File, index: Int) {
    val page by produceState<Bitmap?>(null, file, index) {
        value = withContext(Dispatchers.IO) { file.renderPage(index) }
    }
    val bitmap = page
    if (bitmap == null) {
        Box(Modifier.fillMaxWidth().heightIn(min = 400.dp))
    } else {
        Image(
            bitmap.asImageBitmap(),
            contentDescription = stringResource(R.string.receipt_page, index + 1),
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun File.renderer() =
    PdfRenderer(ParcelFileDescriptor.open(this, ParcelFileDescriptor.MODE_READ_ONLY))

/** Each page opens the file again: the renderer accepts one page at a time. */
private fun File.renderPage(index: Int): Bitmap = renderer().use { renderer ->
    renderer.openPage(index).use { page ->
        createBitmap(PDF_PAGE_WIDTH, PDF_PAGE_WIDTH * page.height / page.width).also {
            it.eraseColor(android.graphics.Color.WHITE)
            page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        }
    }
}
