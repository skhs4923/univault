package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.StudyMaterial
import com.example.data.repository.StudyMaterialRepository
import com.example.util.DocumentStorageUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

private enum class AttachmentViewerKind {
    IMAGE,
    PDF,
    TEXT,
    EXTERNAL_ONLY
}

private sealed interface AttachmentLoadState {
    data object Loading : AttachmentLoadState
    data class Ready(val file: File, val kind: AttachmentViewerKind) : AttachmentLoadState
    data class Error(val message: String) : AttachmentLoadState
}

private const val MAX_PREVIEW_IMAGE_DIMENSION = 2048
private const val MAX_PDF_RENDER_WIDTH = 1600
private const val MAX_TEXT_PREVIEW_BYTES = 180_000

private fun detectAttachmentKind(file: File, material: StudyMaterial): AttachmentViewerKind {
    val name = (material.fileName.ifBlank { file.name }).lowercase()
    val mime = DocumentStorageUtil.resolveMimeType(name, material.mimeType).lowercase()
    return when {
        mime.startsWith("image/") ||
            name.endsWith(".jpg") || name.endsWith(".jpeg") ||
            name.endsWith(".png") || name.endsWith(".webp") ||
            name.endsWith(".gif") || name.endsWith(".bmp") -> AttachmentViewerKind.IMAGE

        mime.contains("pdf") || name.endsWith(".pdf") -> AttachmentViewerKind.PDF

        mime.startsWith("text/") ||
            mime.contains("json") || mime.contains("xml") ||
            name.endsWith(".txt") || name.endsWith(".md") ||
            name.endsWith(".csv") || name.endsWith(".json") ||
            name.endsWith(".kt") || name.endsWith(".java") ||
            name.endsWith(".py") -> AttachmentViewerKind.TEXT

        else -> AttachmentViewerKind.EXTERNAL_ONLY
    }
}

private fun decodeSampledBitmapSafely(file: File, maxDimension: Int = MAX_PREVIEW_IMAGE_DIMENSION): Bitmap? {
    return try {
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOptions)
        val rawWidth = boundsOptions.outWidth
        val rawHeight = boundsOptions.outHeight
        if (rawWidth <= 0 || rawHeight <= 0) return null

        var sampleSize = 1
        while ((rawWidth / sampleSize) > maxDimension || (rawHeight / sampleSize) > maxDimension) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
    } catch (_: OutOfMemoryError) {
        try {
            val fallbackOptions = BitmapFactory.Options().apply {
                inSampleSize = 4
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, fallbackOptions)
        } catch (_: Throwable) {
            null
        }
    } catch (_: Exception) {
        null
    }
}

private fun readBoundedTextPreview(file: File): Pair<String, Boolean> {
    return try {
        val length = file.length()
        val truncated = length > MAX_TEXT_PREVIEW_BYTES
        val bytesToRead = length.coerceAtMost(MAX_TEXT_PREVIEW_BYTES.toLong()).toInt().coerceAtLeast(0)
        val buffer = ByteArray(bytesToRead)
        FileInputStream(file).use { input ->
            var offset = 0
            while (offset < bytesToRead) {
                val read = input.read(buffer, offset, bytesToRead - offset)
                if (read <= 0) break
                offset += read
            }
            Pair(String(buffer, 0, offset, Charsets.UTF_8), truncated)
        }
    } catch (e: Exception) {
        Pair("Unable to read text file: ${e.localizedMessage ?: "Unknown error"}", false)
    }
}

/**
 * Safe full-screen attachment viewer for Study Vault files (images, multi-page PDFs, text/markdown,
 * and clean fallback for PPT/video/binary attachments). Handles chunked Firestore downloads on
 * Dispatchers.IO and downsampled bitmap decoding to avoid UI freezes or OOM on large files.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullScreenAttachmentViewerDialog(
    material: StudyMaterial,
    repository: StudyMaterialRepository,
    isDownloading: Boolean,
    onDownload: () -> Unit,
    onOpenExternal: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var loadState by remember(material.id) { mutableStateOf<AttachmentLoadState>(AttachmentLoadState.Loading) }
    var reloadKey by remember { mutableIntStateOf(0) }

    val mediaInfo = remember(material.fileName, material.mimeType) {
        getMediaTypeInfo(material.fileName, material.mimeType)
    }
    val formattedSize = remember(material.fileSize) {
        if (material.fileSize > 0L) Formatter.formatFileSize(context, material.fileSize) else ""
    }

    LaunchedEffect(material.id, reloadKey) {
        loadState = AttachmentLoadState.Loading
        try {
            val file = withContext(Dispatchers.IO) {
                DocumentStorageUtil.ensureLocalFile(context, material, repository)
            }
            if (file != null && file.exists() && file.length() > 0L) {
                val kind = detectAttachmentKind(file, material)
                loadState = AttachmentLoadState.Ready(file, kind)
            } else {
                loadState = AttachmentLoadState.Error(
                    "Attachment could not be loaded locally. Try opening externally or downloading it."
                )
            }
        } catch (e: Exception) {
            loadState = AttachmentLoadState.Error(
                e.localizedMessage ?: "Failed to load attachment preview."
            )
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler { onDismiss() }

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("fullscreen_attachment_viewer"),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("attachment_viewer_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Close attachment viewer"
                            )
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = material.fileName.ifBlank { material.title },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subtitle = buildList {
                                add(mediaInfo.label)
                                if (formattedSize.isNotBlank()) add(formattedSize)
                                if (material.hasChunks || material.totalChunks > 1) {
                                    add("${material.totalChunks.coerceAtLeast(1)} chunks")
                                }
                            }.joinToString(" • ")
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onDownload,
                            enabled = !isDownloading,
                            modifier = Modifier.testTag("attachment_viewer_download_btn")
                        ) {
                            if (isDownloading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = "Save to Downloads"
                                )
                            }
                        }
                        IconButton(
                            onClick = onOpenExternal,
                            modifier = Modifier.testTag("attachment_viewer_open_external_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenInNew,
                                contentDescription = "Open in external app"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (val state = loadState) {
                    is AttachmentLoadState.Loading -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator()
                            Text(
                                text = if (material.hasChunks || material.totalChunks > 1) {
                                    "Preparing large attachment (${material.totalChunks} synced chunks)..."
                                } else {
                                    "Loading attachment preview..."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center
                            )
                            if (formattedSize.isNotBlank()) {
                                Text(
                                    text = "File size: $formattedSize",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    is AttachmentLoadState.Error -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = "Preview Unavailable",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { reloadKey++ }) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Retry")
                                }
                                Button(onClick = onOpenExternal) {
                                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Open Externally")
                                }
                            }
                        }
                    }

                    is AttachmentLoadState.Ready -> {
                        when (state.kind) {
                            AttachmentViewerKind.IMAGE -> {
                                ZoomableImageAttachmentView(
                                    file = state.file,
                                    contentDescription = material.fileName.ifBlank { material.title },
                                    onOpenExternal = onOpenExternal
                                )
                            }

                            AttachmentViewerKind.PDF -> {
                                PdfAttachmentViewer(
                                    file = state.file,
                                    onOpenExternal = onOpenExternal
                                )
                            }

                            AttachmentViewerKind.TEXT -> {
                                TextAttachmentViewer(
                                    file = state.file,
                                    onOpenExternal = onOpenExternal
                                )
                            }

                            AttachmentViewerKind.EXTERNAL_ONLY -> {
                                ExternalOnlyAttachmentView(
                                    material = material,
                                    file = state.file,
                                    mediaInfo = mediaInfo,
                                    isDownloading = isDownloading,
                                    onDownload = onDownload,
                                    onOpenExternal = onOpenExternal
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomableImageAttachmentView(
    file: File,
    contentDescription: String,
    onOpenExternal: () -> Unit
) {
    var bitmap by remember(file.absolutePath) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(file.absolutePath) { mutableStateOf(false) }
    var scale by remember(file.absolutePath) { mutableFloatStateOf(1f) }
    var offset by remember(file.absolutePath) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(file.absolutePath) {
        val decoded = withContext(Dispatchers.IO) {
            decodeSampledBitmapSafely(file)
        }
        bitmap = decoded
        failed = decoded == null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
        contentAlignment = Alignment.Center
    ) {
        when {
            bitmap != null -> {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(file.absolutePath) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = newScale
                                offset = if (newScale > 1.02f) {
                                    offset + pan
                                } else {
                                    Offset.Zero
                                }
                            }
                        }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )

                if (scale > 1.05f) {
                    FilledTonalButton(
                        onClick = {
                            scale = 1f
                            offset = Offset.Zero
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 20.dp)
                            .testTag("attachment_viewer_reset_zoom_btn")
                    ) {
                        Icon(Icons.Default.ZoomOutMap, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reset Zoom (${(scale * 100).toInt()}%)")
                    }
                }
            }

            failed -> {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Could not decode image preview.", style = MaterialTheme.typography.titleSmall)
                    Button(onClick = onOpenExternal) {
                        Text("Open in Gallery / External App")
                    }
                }
            }

            else -> CircularProgressIndicator()
        }
    }
}

@Composable
private fun PdfAttachmentViewer(
    file: File,
    onOpenExternal: () -> Unit
) {
    var pageCount by remember(file.absolutePath) { mutableIntStateOf(0) }
    var currentPage by remember(file.absolutePath) { mutableIntStateOf(0) }
    var pageBitmap by remember(file.absolutePath) { mutableStateOf<Bitmap?>(null) }
    var isRenderingPage by remember(file.absolutePath) { mutableStateOf(true) }
    var renderError by remember(file.absolutePath) { mutableStateOf<String?>(null) }
    var scale by remember(file.absolutePath, currentPage) { mutableFloatStateOf(1f) }
    var offset by remember(file.absolutePath, currentPage) { mutableStateOf(Offset.Zero) }

    val rendererHolder = remember(file.absolutePath) {
        try {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            Pair(pfd, renderer)
        } catch (e: Exception) {
            renderError = "Unable to render PDF in-app: ${e.localizedMessage ?: "Unsupported PDF format"}"
            null
        }
    }

    DisposableEffect(rendererHolder) {
        if (rendererHolder != null) {
            pageCount = rendererHolder.second.pageCount
        }
        onDispose {
            try {
                rendererHolder?.second?.close()
            } catch (_: Exception) {
            }
            try {
                rendererHolder?.first?.close()
            } catch (_: Exception) {
            }
        }
    }

    LaunchedEffect(rendererHolder, currentPage) {
        val renderer = rendererHolder?.second ?: return@LaunchedEffect
        if (renderer.pageCount <= 0) {
            renderError = "This PDF document has no renderable pages."
            isRenderingPage = false
            return@LaunchedEffect
        }
        isRenderingPage = true
        renderError = null
        val safeIndex = currentPage.coerceIn(0, renderer.pageCount - 1)
        val rendered = withContext(Dispatchers.IO) {
            try {
                renderer.openPage(safeIndex).use { page ->
                    val targetWidth = (page.width * 2).coerceIn(600, MAX_PDF_RENDER_WIDTH)
                    val targetHeight = (targetWidth.toFloat() * page.height / page.width.coerceAtLeast(1))
                        .toInt()
                        .coerceIn(400, 2400)
                    val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    canvas.drawColor(AndroidColor.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            } catch (e: Exception) {
                renderError = "Could not render page ${safeIndex + 1}: ${e.localizedMessage ?: "Error"}"
                null
            }
        }
        pageBitmap = rendered
        isRenderingPage = false
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
            contentAlignment = Alignment.Center
        ) {
            when {
                renderError != null -> {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = renderError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )
                        Button(onClick = onOpenExternal) {
                            Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open in PDF App")
                        }
                    }
                }

                isRenderingPage && pageBitmap == null -> {
                    CircularProgressIndicator()
                }

                pageBitmap != null -> {
                    Image(
                        bitmap = pageBitmap!!.asImageBitmap(),
                        contentDescription = "PDF page ${currentPage + 1} of $pageCount",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                            .pointerInput(currentPage) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val newScale = (scale * zoom).coerceIn(1f, 4f)
                                    scale = newScale
                                    offset = if (newScale > 1.02f) offset + pan else Offset.Zero
                                }
                            }
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            }
                    )
                    if (isRenderingPage) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(16.dp)
                                .size(24.dp),
                            strokeWidth = 2.dp
                        )
                    }
                }
            }
        }

        if (pageCount > 0) {
            Surface(
                tonalElevation = 3.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    OutlinedButton(
                        onClick = { if (currentPage > 0) currentPage-- },
                        enabled = currentPage > 0,
                        modifier = Modifier.testTag("pdf_prev_page_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null)
                        Text("Prev")
                    }

                    Text(
                        text = "Page ${currentPage + 1} of $pageCount",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )

                    OutlinedButton(
                        onClick = { if (currentPage < pageCount - 1) currentPage++ },
                        enabled = currentPage < pageCount - 1,
                        modifier = Modifier.testTag("pdf_next_page_btn")
                    ) {
                        Text("Next")
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }
        }
    }
}

@Composable
private fun TextAttachmentViewer(
    file: File,
    onOpenExternal: () -> Unit
) {
    var previewText by remember(file.absolutePath) { mutableStateOf<String?>(null) }
    var isTruncated by remember(file.absolutePath) { mutableStateOf(false) }

    LaunchedEffect(file.absolutePath) {
        val (text, truncated) = withContext(Dispatchers.IO) {
            readBoundedTextPreview(file)
        }
        previewText = text
        isTruncated = truncated
    }

    if (previewText == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isTruncated) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Large file preview capped at 180 KB for smooth viewing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        FilledTonalButton(onClick = onOpenExternal) {
                            Text("Open Full", fontSize = 12.sp)
                        }
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                SelectionContainer {
                    Text(
                        text = previewText.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        lineHeight = 22.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ExternalOnlyAttachmentView(
    material: StudyMaterial,
    file: File,
    mediaInfo: MediaTypeInfo,
    isDownloading: Boolean,
    onDownload: () -> Unit,
    onOpenExternal: () -> Unit
) {
    val context = LocalContext.current
    val sizeLabel = remember(file.length(), material.fileSize) {
        val bytes = if (file.length() > 0L) file.length() else material.fileSize
        if (bytes > 0L) Formatter.formatFileSize(context, bytes) else "Unknown size"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = mediaInfo.icon,
                    contentDescription = null,
                    tint = mediaInfo.color,
                    modifier = Modifier.size(56.dp)
                )
                Text(
                    text = material.fileName.ifBlank { material.title },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "${mediaInfo.label} • $sizeLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "This file format opens best in a dedicated viewer app on your device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onOpenExternal,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open in External App")
                }
                OutlinedButton(
                    onClick = onDownload,
                    enabled = !isDownloading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isDownloading) "Saving to Downloads..." else "Save to Downloads")
                }
            }
        }
    }
}
