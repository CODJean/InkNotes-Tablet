package com.inknotes.tablet.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.inknotes.tablet.canvas.PaperRenderer
import com.inknotes.tablet.canvas.ZoomController
import com.inknotes.tablet.data.NotebookRepository
import com.inknotes.tablet.model.CoverStyle
import com.inknotes.tablet.model.FolderHierarchy
import com.inknotes.tablet.model.FolderItem
import com.inknotes.tablet.model.NotePage
import com.inknotes.tablet.model.NotebookMeta
import com.inknotes.tablet.model.PageOrientation
import com.inknotes.tablet.model.PaperTemplate
import com.inknotes.tablet.model.PaperTone
import com.inknotes.tablet.model.PhotoElement
import com.inknotes.tablet.model.newId
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Handles PDF importing, high-DPI zoomed viewport tile rendering (so PDFs stay crisp
 * up to 950% zoom without allocating giant bitmaps), text extraction for Gemini AI,
 * JPEG rendering for scanned PDFs, and full vector PDF export.
 */
class PdfImportExportManager(
    private val context: Context,
    private val repository: NotebookRepository
) {
    private val rendererMutex = Mutex()
    private var openNotebookId: String? = null
    private var openPfd: ParcelFileDescriptor? = null
    private var openRenderer: PdfRenderer? = null

    private fun closeOpenRendererLocked() {
        runCatching { openRenderer?.close() }
        runCatching { openPfd?.close() }
        openRenderer = null
        openPfd = null
        openNotebookId = null
    }

    private fun ensureRendererLocked(notebookId: String): PdfRenderer? {
        if (openNotebookId == notebookId && openRenderer != null) return openRenderer
        closeOpenRendererLocked()
        val pdfFile = repository.sourcePdfFile(notebookId)
        if (!pdfFile.exists() || pdfFile.length() == 0L) return null
        return runCatching {
            val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            openPfd = pfd
            openRenderer = renderer
            openNotebookId = notebookId
            renderer
        }.getOrNull()
    }

    fun close() {
        runCatching { openRenderer?.close() }
        runCatching { openPfd?.close() }
        openRenderer = null
        openPfd = null
        openNotebookId = null
    }

    fun queryDisplayName(uri: Uri): String {
        val fallback = "Documento PDF"
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getString(0)?.removeSuffix(".pdf")?.removeSuffix(".PDF") ?: fallback
                    } else fallback
                } ?: fallback
        }.getOrDefault(fallback)
    }

    /**
     * Copies [pdfUri] into a new notebook and creates one editable [NotePage] per PDF page.
     */
    suspend fun importPdfAsNewNotebook(
        pdfUri: Uri,
        folderId: String? = null,
        customTitle: String? = null,
        coverStyle: CoverStyle = CoverStyle.TERRACOTTA
    ): NotebookMeta = withContext(Dispatchers.IO) {
        val nbId = newId()
        val targetPdf = repository.sourcePdfFile(nbId)
        targetPdf.parentFile?.mkdirs()
        context.contentResolver.openInputStream(pdfUri)?.use { input ->
            targetPdf.outputStream().use { output ->
                input.copyTo(output)
            }
        } ?: throw IllegalStateException("No se pudo abrir el archivo PDF seleccionado.")

        val displayName = customTitle?.takeIf { it.isNotBlank() } ?: queryDisplayName(pdfUri)
        val pages = mutableListOf<NotePage>()

        ParcelFileDescriptor.open(targetPdf, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                require(renderer.pageCount > 0) { "El PDF no contiene páginas." }
                for (i in 0 until renderer.pageCount) {
                    renderer.openPage(i).use { page ->
                        val ratio = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.414f
                        val logicalW = if (page.width > page.height) 1414f else 1000f
                        val logicalH = (logicalW * ratio).coerceIn(400f, 2400f)
                        pages.add(
                            NotePage(
                                id = newId(),
                                pageNumber = i + 1,
                                template = PaperTemplate.BLANK,
                                tone = PaperTone.PURE_WHITE,
                                width = logicalW,
                                height = logicalH,
                                pdfPageIndex = i
                            )
                        )
                    }
                }
            }
        }

        val firstOrientation = if ((pages.firstOrNull()?.width ?: 1000f) > (pages.firstOrNull()?.height ?: 1414f)) {
            PageOrientation.LANDSCAPE
        } else {
            PageOrientation.PORTRAIT
        }

        repository.createNotebook(
            title = displayName,
            folderId = folderId,
            coverStyle = coverStyle,
            template = PaperTemplate.BLANK,
            tone = PaperTone.PURE_WHITE,
            orientation = firstOrientation,
            initialPages = pages,
            hasSourcePdf = true,
            sourcePdfName = "$displayName.pdf",
            fixedId = nbId
        )
    }

    /**
     * Renders a base PDF page bitmap at comfortable display resolution (`maxDim` <= 1800px).
     */
    suspend fun renderBasePageBitmap(
        notebookId: String,
        pdfPageIndex: Int,
        maxDimensionPx: Int = 1600
    ): Bitmap? = withContext(Dispatchers.IO) {
        rendererMutex.withLock {
            val renderer = ensureRendererLocked(notebookId) ?: return@withLock null
            if (pdfPageIndex !in 0 until renderer.pageCount) return@withLock null
            runCatching {
                renderer.openPage(pdfPageIndex).use { page ->
                    val scale = maxDimensionPx.toFloat() / max(page.width, page.height).coerceAtLeast(1)
                    val w = (page.width * scale).roundToInt().coerceIn(64, maxDimensionPx)
                    val h = (page.height * scale).roundToInt().coerceIn(64, maxDimensionPx)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }.getOrNull()
        }
    }

    /**
     * Renders ONLY the visible world rectangle of a PDF page into a screen-sized tile bitmap.
     * This keeps PDF text, formulas, and diagrams razor-sharp even at **950% zoom**
     * while capping memory to the screen resolution!
     */
    suspend fun renderVisiblePdfTile(
        notebookId: String,
        pdfPageIndex: Int,
        pageWidthUnits: Float,
        pageHeightUnits: Float,
        visibleWorldLeft: Float,
        visibleWorldTop: Float,
        visibleWorldRight: Float,
        visibleWorldBottom: Float,
        outputMaxPx: Int = 1600
    ): Pair<Bitmap, android.graphics.RectF>? = withContext(Dispatchers.IO) {
        rendererMutex.withLock {
            val renderer = ensureRendererLocked(notebookId) ?: return@withLock null
            if (pdfPageIndex !in 0 until renderer.pageCount) return@withLock null

            val left = visibleWorldLeft.coerceIn(0f, pageWidthUnits)
            val top = visibleWorldTop.coerceIn(0f, pageHeightUnits)
            val right = visibleWorldRight.coerceIn(0f, pageWidthUnits)
            val bottom = visibleWorldBottom.coerceIn(0f, pageHeightUnits)
            val visW = right - left
            val visH = bottom - top
            if (visW < 10f || visH < 10f) return@withLock null

            val aspect = visW / visH
            val outW: Int
            val outH: Int
            if (aspect >= 1f) {
                outW = outputMaxPx.coerceAtMost(1800)
                outH = (outW / aspect).roundToInt().coerceIn(64, 1800)
            } else {
                outH = outputMaxPx.coerceAtMost(1800)
                outW = (outH * aspect).roundToInt().coerceIn(64, 1800)
            }

            runCatching {
                renderer.openPage(pdfPageIndex).use { page ->
                    val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)

                    val worldToPdfX = page.width.toFloat() / pageWidthUnits
                    val worldToPdfY = page.height.toFloat() / pageHeightUnits

                    val scaleX = outW.toFloat() / (visW * worldToPdfX)
                    val scaleY = outH.toFloat() / (visH * worldToPdfY)

                    val matrix = Matrix().apply {
                        postTranslate(-left * worldToPdfX, -top * worldToPdfY)
                        postScale(scaleX, scaleY)
                    }

                    page.render(
                        bmp,
                        Rect(0, 0, outW, outH),
                        matrix,
                        PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                    )
                    bmp to android.graphics.RectF(left, top, right, bottom)
                }
            }.getOrNull()
        }
    }

    /**
     * Extracts text for 1-based inclusive page range `[startPage1Based, endPage1Based]`
     * using PDFBox-Android. Returns a map of 1-based PDF page number -> extracted text.
     */
    suspend fun extractPdfText(
        notebookId: String,
        startPage1Based: Int,
        endPage1Based: Int
    ): Map<Int, String> = withContext(Dispatchers.IO) {
        val pdfFile = repository.sourcePdfFile(notebookId)
        if (!pdfFile.exists()) return@withContext emptyMap()
        val result = linkedMapOf<Int, String>()
        runCatching {
            PDDocument.load(pdfFile).use { doc ->
                val maxPage = doc.numberOfPages
                val s = startPage1Based.coerceIn(1, maxPage)
                val e = endPage1Based.coerceIn(s, maxPage)
                val stripper = PDFTextStripper()
                for (p in s..e) {
                    stripper.startPage = p
                    stripper.endPage = p
                    result[p] = stripper.getText(doc).orEmpty().trim()
                }
            }
        }
        result
    }

    /**
     * Renders selected 0-based PDF pages to compact JPEG bytes for Gemini multimodal
     * summarization when a PDF consists of scanned images or slides.
     */
    suspend fun renderPagesAsJpegBytes(
        notebookId: String,
        pdfPageIndices: List<Int>,
        maxDimensionPx: Int = 1280,
        quality: Int = 80
    ): List<Pair<Int, ByteArray>> = withContext(Dispatchers.IO) {
        val out = mutableListOf<Pair<Int, ByteArray>>()
        for (idx in pdfPageIndices.take(8)) {
            val bmp = renderBasePageBitmap(notebookId, idx, maxDimensionPx) ?: continue
            val bytes = ByteArrayOutputStream().use { bos ->
                bmp.compress(Bitmap.CompressFormat.JPEG, quality, bos)
                bos.toByteArray()
            }
            bmp.recycle()
            out.add((idx + 1) to bytes)
        }
        out
    }

    /**
     * Exports a complete notebook (paper templates or base PDF pages + photos +
     * vector handwriting + highlighter + shapes + text boxes) into a crisp PDF file.
     */
    suspend fun exportNotebookToPdf(
        notebookId: String,
        outputStream: OutputStream
    ): Int = withContext(Dispatchers.IO) {
        val pages = repository.loadPages(notebookId)
        require(pages.isNotEmpty()) { "El cuaderno no tiene páginas para exportar." }

        val pdfDoc = PdfDocument()
        try {
            val photoCache = mutableMapOf<String, Bitmap?>()
            fun loadPhoto(photo: PhotoElement): Bitmap? {
                return photoCache.getOrPut(photo.assetFileName) {
                    val bytes = repository.readAssetBytes(notebookId, photo.assetFileName) ?: return@getOrPut null
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            }

            pages.forEachIndexed { index, page ->
                val isInfinite = page.isInfiniteBoard || page.paperSize.isInfinite
                if (isInfinite) {
                    val bounds = ZoomController.computeInfiniteContentBounds(page, minPadding = 80f)
                    val minX = bounds.first.first
                    val minY = bounds.first.second
                    val maxX = bounds.second.first
                    val maxY = bounds.second.second
                    val contentW = (maxX - minX).coerceAtLeast(600f)
                    val contentH = (maxY - minY).coerceAtLeast(600f)
                    val targetScale = min(842f / contentW, 842f / contentH)
                        .takeIf { it.isFinite() && it > 0f } ?: 0.5f
                    val outW = (contentW * targetScale).roundToInt().coerceAtLeast(240)
                    val outH = (contentH * targetScale).roundToInt().coerceAtLeast(240)

                    val pageInfo = PdfDocument.PageInfo.Builder(outW, outH, index + 1).create()
                    val pdfPage = pdfDoc.startPage(pageInfo)
                    val canvas: Canvas = pdfPage.canvas
                    canvas.save()
                    canvas.scale(outW / contentW, outH / contentH)
                    canvas.translate(-minX, -minY)
                    PaperRenderer.drawPageBackground(
                        canvas = canvas,
                        page = page,
                        pdfBaseBitmap = null,
                        visibleWorldRect = android.graphics.RectF(minX, minY, minX + contentW, minY + contentH)
                    )
                    PaperRenderer.drawPageElements(
                        canvas = canvas,
                        page = page,
                        photoProvider = ::loadPhoto
                    )
                    canvas.restore()
                    pdfDoc.finishPage(pdfPage)
                } else {
                    // Print-quality PDF size (A4 scale around 1000 x 1414 -> 595 x 842 pt)
                    val targetScale = min(595f / page.width, 842f / page.height)
                        .takeIf { it.isFinite() && it > 0f } ?: 0.595f
                    val outW = (page.width * targetScale).roundToInt().coerceAtLeast(200)
                    val outH = (page.height * targetScale).roundToInt().coerceAtLeast(200)

                    val pageInfo = PdfDocument.PageInfo.Builder(outW, outH, index + 1).create()
                    val pdfPage = pdfDoc.startPage(pageInfo)
                    val canvas: Canvas = pdfPage.canvas
                    canvas.save()
                    canvas.scale(outW / page.width, outH / page.height)

                    val basePdfBmp = page.pdfPageIndex?.let { pdfIdx ->
                        renderBasePageBitmap(notebookId, pdfIdx, maxDimensionPx = 2048)
                    }

                    PaperRenderer.drawPageBackground(canvas, page, basePdfBmp)
                    PaperRenderer.drawPageElements(
                        canvas = canvas,
                        page = page,
                        photoProvider = ::loadPhoto
                    )

                    canvas.restore()
                    pdfDoc.finishPage(pdfPage)
                    basePdfBmp?.recycle()
                }
            }

            photoCache.values.forEach { it?.recycle() }
            pdfDoc.writeTo(outputStream)
            pages.size
        } finally {
            pdfDoc.close()
        }
    }

    /**
     * Generates a safe export filename like `Calculo_II.pdf`.
     */
    fun safeFileName(title: String, extension: String): String {
        val cleaned = sanitizeBaseName(title)
        return "$cleaned.$extension"
    }

    /**
     * Exports every notebook inside [folder] as an individual vector PDF packaged inside
     * a single `.zip` archive. Uses deduplicated entry names so identical notebook titles
     * never collide.
     */
    suspend fun exportFolderAsPdfZip(
        folder: FolderItem,
        notebooksInFolder: List<NotebookMeta>,
        outputStream: OutputStream,
        allFolders: List<FolderItem> = emptyList()
    ): Int = withContext(Dispatchers.IO) {
        require(notebooksInFolder.isNotEmpty()) {
            "La carpeta \"${folder.name}\" está vacía; no hay PDFs para exportar."
        }
        val usedNames = mutableSetOf<String>()
        var exportedCount = 0
        val tempPdfDir = File(context.cacheDir, "shared").apply { mkdirs() }

        ZipOutputStream(BufferedOutputStream(outputStream)).use { zos ->
            notebooksInFolder.forEach { nb ->
                val relSegments = if (allFolders.isNotEmpty()) {
                    FolderHierarchy.relativeSubpathSegments(allFolders, folder.id, nb.folderId)
                } else {
                    emptyList()
                }
                val entryName = buildUniqueZipEntryPath(relSegments, nb.title, "pdf", usedNames)
                val tempPdf = File(tempPdfDir, "tmp_${newId()}.pdf")
                try {
                    tempPdf.outputStream().use { fos ->
                        exportNotebookToPdf(nb.id, fos)
                    }
                    zos.putNextEntry(ZipEntry(entryName))
                    tempPdf.inputStream().use { fis ->
                        fis.copyTo(zos)
                    }
                    zos.closeEntry()
                    exportedCount++
                } finally {
                    runCatching { tempPdf.delete() }
                }
            }
        }
        exportedCount
    }

    companion object {
        fun sanitizeBaseName(title: String): String {
            return title
                .replace(Regex("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑ _-]"), "")
                .trim()
                .replace(Regex("\\s+"), "_")
                .ifBlank { "Cuaderno" }
        }

        fun buildUniqueZipEntryName(
            title: String,
            extension: String,
            usedNames: MutableSet<String>
        ): String = buildUniqueZipEntryPath(emptyList(), title, extension, usedNames)

        fun buildUniqueZipEntryPath(
            relativeFolderSegments: List<String>,
            title: String,
            extension: String,
            usedNames: MutableSet<String>
        ): String {
            val prefix = relativeFolderSegments
                .map { sanitizeBaseName(it) }
                .filter { it.isNotBlank() }
                .joinToString("/")
            val base = sanitizeBaseName(title)
            val dirPrefix = if (prefix.isNotEmpty()) "$prefix/" else ""
            var candidate = "$dirPrefix$base.$extension"
            var counter = 2
            while (!usedNames.add(candidate.lowercase())) {
                candidate = "${dirPrefix}${base}_$counter.$extension"
                counter++
            }
            return candidate
        }
    }
}
