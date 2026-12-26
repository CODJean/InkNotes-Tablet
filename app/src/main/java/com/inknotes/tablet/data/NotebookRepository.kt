package com.inknotes.tablet.data

import com.inknotes.tablet.model.CoverStyle
import com.inknotes.tablet.model.FolderHierarchy
import com.inknotes.tablet.model.FolderItem
import com.inknotes.tablet.model.InkStroke
import com.inknotes.tablet.model.LibraryIndex
import com.inknotes.tablet.model.NotePage
import com.inknotes.tablet.model.NotebookBundleManifest
import com.inknotes.tablet.model.NotebookMeta
import com.inknotes.tablet.model.PageOrientation
import com.inknotes.tablet.model.PaperSize
import com.inknotes.tablet.model.PaperTemplate
import com.inknotes.tablet.model.PaperTone
import com.inknotes.tablet.model.PenTool
import com.inknotes.tablet.model.StrokePoint
import com.inknotes.tablet.model.TextBoxElement
import com.inknotes.tablet.model.newId
import com.inknotes.tablet.security.ByteCipher
import com.inknotes.tablet.security.VaultCryptoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class NotebookRepository(
    private val rootDir: File,
    private val cipher: ByteCipher = VaultCryptoManager.defaultCipher()
) {

    val isHardwareVaultActive: Boolean get() = cipher.isHardwareBacked()

    val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val indexFile: File get() = File(rootDir, "library_index.json")
    private val notebooksDir: File get() = File(rootDir, "notebooks")

    init {
        rootDir.mkdirs()
        notebooksDir.mkdirs()
    }

    fun notebookDir(notebookId: String): File = File(notebooksDir, notebookId).also { it.mkdirs() }
    fun pagesDir(notebookId: String): File = File(notebookDir(notebookId), "pages").also { it.mkdirs() }
    fun assetsDir(notebookId: String): File = File(notebookDir(notebookId), "assets").also { it.mkdirs() }
    fun pageFile(notebookId: String, pageId: String): File = File(pagesDir(notebookId), "page_$pageId.json")
    fun sourcePdfFile(notebookId: String): File = File(notebookDir(notebookId), "source.pdf")
    fun assetFile(notebookId: String, fileName: String): File = File(assetsDir(notebookId), fileName)

    private fun atomicWriteBytes(target: File, rawBytes: ByteArray) {
        target.parentFile?.mkdirs()
        val encrypted = cipher.encrypt(rawBytes)
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeBytes(encrypted)
        if (target.exists() && !tmp.renameTo(target)) {
            target.writeBytes(encrypted)
            tmp.delete()
        } else if (!target.exists() && !tmp.renameTo(target)) {
            target.writeBytes(encrypted)
            tmp.delete()
        }
    }

    private fun atomicWriteText(target: File, content: String) {
        atomicWriteBytes(target, content.toByteArray(Charsets.UTF_8))
    }

    private fun readDecryptedText(file: File): String {
        val raw = file.readBytes()
        return VaultCryptoManager.decryptOrPlaintext(cipher, raw).toString(Charsets.UTF_8)
    }

    suspend fun loadLibraryIndex(): LibraryIndex = withContext(Dispatchers.IO) {
        if (!indexFile.exists()) {
            val empty = LibraryIndex()
            saveLibraryIndexInternal(empty)
            return@withContext empty
        }
        runCatching {
            json.decodeFromString<LibraryIndex>(readDecryptedText(indexFile))
        }.getOrElse {
            LibraryIndex()
        }
    }

    private fun saveLibraryIndexInternal(index: LibraryIndex) {
        atomicWriteText(indexFile, json.encodeToString(index))
    }

    suspend fun saveLibraryIndex(index: LibraryIndex) = withContext(Dispatchers.IO) {
        saveLibraryIndexInternal(index)
    }

    suspend fun ensureSeeded(): LibraryIndex = withContext(Dispatchers.IO) {
        val current = loadLibraryIndex()
        if (current.notebooks.isNotEmpty() || current.folders.isNotEmpty()) {
            migrateLegacyWelcomeHeaderIfNeeded(current)
            return@withContext current
        }
        val studyFolder = FolderItem(name = "Universidad", colorHex = 0xFF2563EB)
        val welcomeMeta = createWelcomeNotebookInternal(studyFolder.id)
        val updated = LibraryIndex(
            folders = listOf(studyFolder),
            notebooks = listOf(welcomeMeta)
        )
        saveLibraryIndexInternal(updated)
        updated
    }

    private suspend fun migrateLegacyWelcomeHeaderIfNeeded(index: LibraryIndex) {
        index.notebooks.filter { it.title == "Guía de InkNotes" }.forEach { meta ->
            val pages = loadPages(meta.id)
            val page1 = pages.firstOrNull() ?: return@forEach
            var changed = false
            val newTextBoxes = page1.textBoxes.map { tb ->
                if (tb.y == 95f && tb.text.startsWith("Bienvenido a InkNotes")) {
                    changed = true
                    tb.copy(x = 56f, y = 44f, width = 880f, fontSizeSp = 24f)
                } else tb
            }
            val newStrokes = page1.strokes.map { st ->
                if (st.isHighlighter && st.points.isNotEmpty() && st.points.all { it.y == 122f }) {
                    changed = true
                    st.copy(
                        points = st.points.mapIndexed { idx, pt ->
                            pt.copy(x = 52f + idx * 28f, y = 68f)
                        }
                    )
                } else st
            }
            if (changed) {
                writePageInternal(meta.id, page1.copy(textBoxes = newTextBoxes, strokes = newStrokes))
            }
        }
    }

    private fun createWelcomeNotebookInternal(folderId: String): NotebookMeta {
        val nbId = newId()
        val page1 = NotePage(
            id = newId(),
            pageNumber = 1,
            template = PaperTemplate.CORNELL,
            tone = PaperTone.GOODNOTES_CREAM,
            width = PageOrientation.PORTRAIT.widthUnits,
            height = PageOrientation.PORTRAIT.heightUnits,
            textBoxes = listOf(
                TextBoxElement(
                    x = 56f,
                    y = 44f,
                    width = 880f,
                    text = "Bienvenido a InkNotes\nTu cuaderno inteligente estilo GoodNotes para tablet",
                    fontSizeSp = 24f,
                    colorArgb = 0xFF1E3A8A
                ),
                TextBoxElement(
                    x = 300f,
                    y = 260f,
                    width = 620f,
                    text = "• Escritura ultra fluida: usa el botón \"Escritura: ON/OFF\" arriba para alternar entre escribir y leer/navegar sin trazos accidentales.\n\n" +
                        "• Zoom hasta 950%: pellizca o usa el botón de zoom. En cualquier foto o captura, toca \"Enfocar foto\" para calibrar el 100%–950% sobre el tamaño total de la foto.\n\n" +
                        "• PDFs + IA Gemini: importa cualquier PDF, anota encima y pulsa el botón IA para resumirlo con Gemini e insertar el resumen como página.\n\n" +
                        "• Fotos y capturas: toma fotos con la cámara, elige de galería o usa \"Capturar área\" para recortar cualquier zona de tus apuntes.\n\n" +
                        "• Google Drive: vincula una carpeta de Drive (sin configurar nada) o usa tu token OAuth en Ajustes para sincronizar en la nube.",
                    fontSizeSp = 19f,
                    colorArgb = 0xFF1F2937
                ),
                TextBoxElement(
                    x = 60f,
                    y = 260f,
                    width = 185f,
                    text = "TIPS RÁPIDOS\n\n1. Activa \"Solo Stylus\" para apoyar la palma.\n\n2. Abre varios cuadernos a la vez con las pestañas superiores.\n\n3. Exporta a PDF vectorial cuando termines.",
                    fontSizeSp = 15f,
                    colorArgb = 0xFF374151
                )
            ),
            strokes = listOf(
                InkStroke(
                    tool = PenTool.HIGHLIGHTER,
                    colorArgb = 0xFFFDE047,
                    baseWidth = 28f,
                    isHighlighter = true,
                    points = (0..12).map { i ->
                        StrokePoint(
                            x = 52f + i * 28f,
                            y = 68f,
                            pressure = 0.7f
                        )
                    }
                ),
                InkStroke(
                    tool = PenTool.FOUNTAIN_PEN,
                    colorArgb = 0xFF1B4FD8,
                    baseWidth = 5.5f,
                    points = listOf(
                        StrokePoint(300f, 1020f, 0.35f),
                        StrokePoint(350f, 995f, 0.55f),
                        StrokePoint(405f, 1025f, 0.75f),
                        StrokePoint(460f, 990f, 0.65f),
                        StrokePoint(515f, 1020f, 0.50f),
                        StrokePoint(575f, 998f, 0.70f),
                        StrokePoint(635f, 1018f, 0.45f)
                    )
                )
            )
        )
        val page2 = NotePage(
            id = newId(),
            pageNumber = 2,
            template = PaperTemplate.GRID,
            tone = PaperTone.PURE_WHITE,
            width = PageOrientation.PORTRAIT.widthUnits,
            height = PageOrientation.PORTRAIT.heightUnits,
            textBoxes = listOf(
                TextBoxElement(
                    x = 80f,
                    y = 90f,
                    width = 820f,
                    text = "Página de práctica en cuadrícula — prueba la pluma, el subrayador, las formas y el zoom de hasta 950%.",
                    fontSizeSp = 22f,
                    colorArgb = 0xFF334155
                )
            )
        )
        val meta = NotebookMeta(
            id = nbId,
            title = "Guía de InkNotes",
            folderId = folderId,
            isFavorite = true,
            coverStyle = CoverStyle.CLASSIC_NAVY,
            defaultTemplate = PaperTemplate.CORNELL,
            defaultTone = PaperTone.GOODNOTES_CREAM,
            orientation = PageOrientation.PORTRAIT,
            pageCount = 2
        )
        writeNotebookMetaInternal(meta)
        writePageInternal(nbId, page1)
        writePageInternal(nbId, page2)
        writePageOrderInternal(nbId, listOf(page1.id, page2.id))
        return meta
    }

    private fun metaFile(notebookId: String): File = File(notebookDir(notebookId), "meta.json")
    private fun pageOrderFile(notebookId: String): File = File(notebookDir(notebookId), "page_order.json")

    private fun writeNotebookMetaInternal(meta: NotebookMeta) {
        atomicWriteText(metaFile(meta.id), json.encodeToString(meta))
    }

    private fun writePageOrderInternal(notebookId: String, pageIds: List<String>) {
        atomicWriteText(pageOrderFile(notebookId), json.encodeToString(pageIds))
    }

    private fun writePageInternal(notebookId: String, page: NotePage) {
        atomicWriteText(pageFile(notebookId, page.id), json.encodeToString(page))
    }

    suspend fun createNotebook(
        title: String,
        folderId: String?,
        coverStyle: CoverStyle,
        template: PaperTemplate,
        tone: PaperTone,
        orientation: PageOrientation,
        paperSize: PaperSize = PaperSize.A4,
        initialPages: List<NotePage>? = null,
        hasSourcePdf: Boolean = false,
        sourcePdfName: String? = null,
        fixedId: String? = null
    ): NotebookMeta = withContext(Dispatchers.IO) {
        val nbId = fixedId ?: newId()
        val (pageW, pageH) = paperSize.dimensionsFor(orientation)
        val pages = initialPages ?: listOf(
            NotePage(
                id = newId(),
                pageNumber = 1,
                template = template,
                tone = tone,
                paperSize = paperSize,
                isInfiniteBoard = paperSize.isInfinite,
                width = pageW,
                height = pageH
            )
        )
        val normalizedPages = pages.mapIndexed { idx, p -> p.copy(pageNumber = idx + 1) }
        val meta = NotebookMeta(
            id = nbId,
            title = title.trim().ifBlank { "Cuaderno sin título" },
            folderId = folderId,
            coverStyle = coverStyle,
            defaultTemplate = template,
            defaultTone = tone,
            defaultPaperSize = paperSize,
            orientation = orientation,
            pageCount = normalizedPages.size,
            hasSourcePdf = hasSourcePdf,
            sourcePdfName = sourcePdfName
        )
        writeNotebookMetaInternal(meta)
        normalizedPages.forEach { writePageInternal(nbId, it) }
        writePageOrderInternal(nbId, normalizedPages.map { it.id })

        val index = loadLibraryIndex()
        saveLibraryIndexInternal(index.copy(notebooks = listOf(meta) + index.notebooks))
        meta
    }

    suspend fun createFolder(
        name: String,
        colorHex: Long = 0xFF2563EB,
        parentFolderId: String? = null
    ): FolderItem =
        withContext(Dispatchers.IO) {
            val index = loadLibraryIndex()
            val validParent = parentFolderId?.takeIf { pid -> index.folders.any { it.id == pid } }
            val folder = FolderItem(
                name = name.trim().ifBlank { "Nueva Carpeta" },
                parentFolderId = validParent,
                colorHex = colorHex
            )
            saveLibraryIndexInternal(index.copy(folders = index.folders + folder))
            folder
        }

    suspend fun deleteFolder(folderId: String) = withContext(Dispatchers.IO) {
        val index = loadLibraryIndex()
        val target = index.folders.firstOrNull { it.id == folderId } ?: return@withContext
        val replacementParentId = target.parentFolderId
        val updatedFolders = index.folders
            .filterNot { it.id == folderId }
            .map { f -> if (f.parentFolderId == folderId) f.copy(parentFolderId = replacementParentId) else f }
        val now = System.currentTimeMillis()
        val updatedNotebooks = index.notebooks.map { nb ->
            if (nb.folderId == folderId) {
                val moved = nb.copy(folderId = replacementParentId, updatedAt = now)
                writeNotebookMetaInternal(moved)
                moved
            } else nb
        }
        saveLibraryIndexInternal(
            index.copy(
                folders = updatedFolders,
                notebooks = updatedNotebooks
            )
        )
    }

    suspend fun moveFolder(folderId: String, targetParentId: String?): Boolean =
        withContext(Dispatchers.IO) {
            val index = loadLibraryIndex()
            if (index.folders.none { it.id == folderId }) return@withContext false
            if (targetParentId != null && index.folders.none { it.id == targetParentId }) {
                return@withContext false
            }
            if (!FolderHierarchy.canMoveFolderTo(index.folders, folderId, targetParentId)) {
                return@withContext false
            }
            val updatedFolders = index.folders.map { f ->
                if (f.id == folderId) f.copy(parentFolderId = targetParentId) else f
            }
            saveLibraryIndexInternal(index.copy(folders = updatedFolders))
            true
        }

    suspend fun moveNotebookToFolder(notebookId: String, targetFolderId: String?): NotebookMeta? =
        withContext(Dispatchers.IO) {
            val index = loadLibraryIndex()
            if (targetFolderId != null && index.folders.none { it.id == targetFolderId }) {
                return@withContext null
            }
            val meta = loadNotebookMeta(notebookId) ?: return@withContext null
            val updated = meta.copy(folderId = targetFolderId, updatedAt = System.currentTimeMillis())
            writeNotebookMetaInternal(updated)
            saveLibraryIndexInternal(
                index.copy(notebooks = index.notebooks.map { if (it.id == updated.id) updated else it })
            )
            updated
        }

    suspend fun toggleFolderFavorite(folderId: String): FolderItem? = withContext(Dispatchers.IO) {
        val index = loadLibraryIndex()
        var updatedItem: FolderItem? = null
        val updatedFolders = index.folders.map { f ->
            if (f.id == folderId) {
                f.copy(isFavorite = !f.isFavorite).also { updatedItem = it }
            } else f
        }
        saveLibraryIndexInternal(index.copy(folders = updatedFolders))
        updatedItem
    }

    suspend fun setFolderLocked(folderId: String, locked: Boolean): FolderItem? = withContext(Dispatchers.IO) {
        val index = loadLibraryIndex()
        var updatedItem: FolderItem? = null
        val updatedFolders = index.folders.map { f ->
            if (f.id == folderId) {
                f.copy(isLocked = locked).also { updatedItem = it }
            } else f
        }
        saveLibraryIndexInternal(index.copy(folders = updatedFolders))
        updatedItem
    }

    suspend fun setNotebookLocked(notebookId: String, locked: Boolean): NotebookMeta? =
        withContext(Dispatchers.IO) {
            val meta = loadNotebookMeta(notebookId) ?: return@withContext null
            val updated = meta.copy(isLocked = locked, updatedAt = System.currentTimeMillis())
            writeNotebookMetaInternal(updated)
            val index = loadLibraryIndex()
            saveLibraryIndexInternal(
                index.copy(notebooks = index.notebooks.map { if (it.id == updated.id) updated else it })
            )
            updated
        }

    suspend fun updateNotebookMeta(meta: NotebookMeta) = withContext(Dispatchers.IO) {
        val touched = meta.copy(updatedAt = System.currentTimeMillis())
        writeNotebookMetaInternal(touched)
        val index = loadLibraryIndex()
        val updatedList = index.notebooks.map { if (it.id == touched.id) touched else it }
        saveLibraryIndexInternal(index.copy(notebooks = updatedList))
    }

    suspend fun deleteNotebook(notebookId: String) = withContext(Dispatchers.IO) {
        val index = loadLibraryIndex()
        saveLibraryIndexInternal(index.copy(notebooks = index.notebooks.filterNot { it.id == notebookId }))
        notebookDir(notebookId).deleteRecursively()
    }

    suspend fun loadNotebookMeta(notebookId: String): NotebookMeta? = withContext(Dispatchers.IO) {
        val file = metaFile(notebookId)
        if (!file.exists()) return@withContext null
        runCatching { json.decodeFromString<NotebookMeta>(readDecryptedText(file)) }.getOrNull()
    }

    suspend fun loadPages(notebookId: String): List<NotePage> = withContext(Dispatchers.IO) {
        val orderFile = pageOrderFile(notebookId)
        val orderedIds = if (orderFile.exists()) {
            runCatching { json.decodeFromString<List<String>>(readDecryptedText(orderFile)) }
                .getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val loaded = mutableListOf<NotePage>()
        if (orderedIds.isNotEmpty()) {
            orderedIds.forEachIndexed { idx, pid ->
                val f = pageFile(notebookId, pid)
                if (f.exists()) {
                    runCatching { json.decodeFromString<NotePage>(readDecryptedText(f)) }
                        .getOrNull()?.let { loaded.add(it.copy(pageNumber = idx + 1)) }
                }
            }
        }
        if (loaded.isEmpty()) {
            val allFiles = pagesDir(notebookId).listFiles { f ->
                f.isFile && f.name.startsWith("page_") && f.name.endsWith(".json")
            }?.sortedBy { it.name }.orEmpty()
            allFiles.forEachIndexed { idx, f ->
                runCatching { json.decodeFromString<NotePage>(readDecryptedText(f)) }
                    .getOrNull()?.let { loaded.add(it.copy(pageNumber = idx + 1)) }
            }
            if (loaded.isNotEmpty()) {
                writePageOrderInternal(notebookId, loaded.map { it.id })
            }
        }
        loaded
    }

    suspend fun savePage(notebookId: String, page: NotePage) = withContext(Dispatchers.IO) {
        writePageInternal(notebookId, page)
        loadNotebookMeta(notebookId)?.let { meta ->
            val updated = meta.copy(updatedAt = System.currentTimeMillis())
            writeNotebookMetaInternal(updated)
            val index = loadLibraryIndex()
            saveLibraryIndexInternal(
                index.copy(notebooks = index.notebooks.map { if (it.id == updated.id) updated else it })
            )
        }
    }

    suspend fun savePageOrder(notebookId: String, pages: List<NotePage>) = withContext(Dispatchers.IO) {
        val renumbered = pages.mapIndexed { i, p -> p.copy(pageNumber = i + 1) }
        writePageOrderInternal(notebookId, renumbered.map { it.id })
        renumbered.forEach { writePageInternal(notebookId, it) }
        loadNotebookMeta(notebookId)?.let { meta ->
            val updated = meta.copy(pageCount = renumbered.size, updatedAt = System.currentTimeMillis())
            writeNotebookMetaInternal(updated)
            val index = loadLibraryIndex()
            saveLibraryIndexInternal(
                index.copy(notebooks = index.notebooks.map { if (it.id == updated.id) updated else it })
            )
        }
    }

    suspend fun deletePageFile(notebookId: String, pageId: String) = withContext(Dispatchers.IO) {
        val f = pageFile(notebookId, pageId)
        if (f.exists()) f.delete()
    }

    suspend fun saveAssetBytes(notebookId: String, extension: String = "jpg", bytes: ByteArray): String =
        withContext(Dispatchers.IO) {
            val fileName = "img_${newId()}.$extension"
            val target = assetFile(notebookId, fileName)
            atomicWriteBytes(target, bytes)
            fileName
        }

    fun readAssetBytes(notebookId: String, fileName: String): ByteArray? {
        val f = assetFile(notebookId, fileName)
        if (!f.exists()) return null
        return runCatching {
            VaultCryptoManager.decryptOrPlaintext(cipher, f.readBytes())
        }.getOrNull()
    }

    /**
     * Packages an entire notebook (manifest, metadata, pages, decrypted portable assets, optional source.pdf)
     * into a single `.inknotes.zip` archive suitable for Google Drive sync or backup.
     * When [backupPassphrase] is non-blank, wraps the entire ZIP inside an **INKE2E1** AES-256-GCM
     * envelope derived via PBKDF2-HMAC-SHA256 (120,000 iterations) for true zero-knowledge E2EE cloud backups.
     */
    suspend fun exportNotebookBundleZip(
        notebookId: String,
        outputStream: OutputStream,
        backupPassphrase: String? = null
    ) = withContext(Dispatchers.IO) {
        val meta = loadNotebookMeta(notebookId)
            ?: throw IllegalStateException("Cuaderno no encontrado: $notebookId")
        val pages = loadPages(notebookId)
        val manifest = NotebookBundleManifest(
            meta = meta,
            pageIds = pages.map { it.id }
        )
        val rawZipBytes = ByteArrayOutputStream().use { bos ->
            ZipOutputStream(BufferedOutputStream(bos)).use { zos ->
                fun putBytes(entryName: String, bytes: ByteArray) {
                    val entry = ZipEntry(entryName)
                    zos.putNextEntry(entry)
                    zos.write(bytes)
                    zos.closeEntry()
                }

                fun putFile(entryName: String, file: File) {
                    if (!file.exists()) return
                    zos.putNextEntry(ZipEntry(entryName))
                    file.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }

                putBytes("manifest.json", json.encodeToString(manifest).toByteArray(Charsets.UTF_8))
                putBytes("meta.json", json.encodeToString(meta).toByteArray(Charsets.UTF_8))
                putBytes("page_order.json", json.encodeToString(pages.map { it.id }).toByteArray(Charsets.UTF_8))

                pages.forEach { page ->
                    putBytes(
                        "pages/page_${page.id}.json",
                        json.encodeToString(page).toByteArray(Charsets.UTF_8)
                    )
                }

                val pdf = sourcePdfFile(notebookId)
                if (pdf.exists()) {
                    putFile("source.pdf", pdf)
                }

                assetsDir(notebookId).listFiles()?.filter { it.isFile }?.forEach { asset ->
                    val plainAsset = readAssetBytes(notebookId, asset.name) ?: return@forEach
                    putBytes("assets/${asset.name}", plainAsset)
                }
            }
            bos.toByteArray()
        }

        val finalBytes = if (!backupPassphrase.isNullOrBlank()) {
            VaultCryptoManager.encryptWithPassphrase(rawZipBytes, backupPassphrase)
        } else {
            rawZipBytes
        }
        outputStream.write(finalBytes)
        outputStream.flush()
    }

    /**
     * Imports a `.inknotes.zip` bundle (supporting both plain and `"INKE2E1"` E2EE backups)
     * and encrypts every stored JSON & asset on disk with the local Android Keystore AES-256-GCM key.
     */
    suspend fun importNotebookBundleZip(
        inputStream: InputStream,
        createCopyIfExists: Boolean = true,
        backupPassphrase: String? = null
    ): NotebookMeta = withContext(Dispatchers.IO) {
        val rawInput = inputStream.readBytes()
        val zipBytes = if (VaultCryptoManager.isPassphraseEncrypted(rawInput)) {
            require(!backupPassphrase.isNullOrBlank()) {
                "Este respaldo está cifrado (E2EE). Configura tu contraseña E2EE en Seguridad."
            }
            VaultCryptoManager.decryptWithPassphrase(rawInput, backupPassphrase)
        } else {
            rawInput
        }

        val stagingDir = File(rootDir, "import_staging_${newId()}").apply { mkdirs() }
        val canonicalRoot = stagingDir.canonicalPath + File.separator
        val maxEntries = 2000
        val maxTotalBytes = 250L * 1024L * 1024L // 250 MB zip-bomb cap
        val buffer = ByteArray(16 * 1024)
        var entryCount = 0
        var totalBytes = 0L

        try {
            ZipInputStream(BufferedInputStream(ByteArrayInputStream(zipBytes))).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    entryCount++
                    require(entryCount <= maxEntries) { "Archivo ZIP rechazado: demasiadas entradas." }
                    if (!entry.isDirectory) {
                        val safeName = entry.name.replace("\\", "/")
                        val outFile = File(stagingDir, safeName)
                        val outCanonical = outFile.canonicalPath
                        require(outCanonical.startsWith(canonicalRoot)) {
                            "Entrada ZIP insegura bloqueada (Zip-Slip)."
                        }
                        outFile.parentFile?.mkdirs()
                        outFile.outputStream().use { out ->
                            while (true) {
                                val read = zis.read(buffer)
                                if (read == -1) break
                                totalBytes += read
                                require(totalBytes <= maxTotalBytes) {
                                    "Archivo ZIP rechazado: excede el tamaño seguro permitido (250 MB)."
                                }
                                out.write(buffer, 0, read)
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            val metaJsonFile = File(stagingDir, "meta.json")
            require(metaJsonFile.exists()) { "Archivo .inknotes inválido: falta meta.json" }
            val importedMeta = json.decodeFromString<NotebookMeta>(metaJsonFile.readText(Charsets.UTF_8))

            val existing = loadLibraryIndex().notebooks.any { it.id == importedMeta.id }
            val finalId = if (existing && createCopyIfExists) newId() else importedMeta.id
            val finalTitle = if (existing && createCopyIfExists) {
                "${importedMeta.title} (Importado)"
            } else {
                importedMeta.title
            }

            val targetDir = notebookDir(finalId)
            targetDir.deleteRecursively()
            targetDir.mkdirs()

            // Re-encrypt metadata, page order, pages, and image assets with the local hardware vault key
            val pdfSrc = File(stagingDir, "source.pdf")
            if (pdfSrc.exists()) {
                pdfSrc.copyTo(sourcePdfFile(finalId), overwrite = true)
            }
            val orderSrc = File(stagingDir, "page_order.json")
            if (orderSrc.exists()) {
                atomicWriteBytes(pageOrderFile(finalId), orderSrc.readBytes())
            }
            File(stagingDir, "pages").listFiles()?.filter { it.isFile }?.forEach { pf ->
                atomicWriteBytes(File(pagesDir(finalId), pf.name), pf.readBytes())
            }
            File(stagingDir, "assets").listFiles()?.filter { it.isFile }?.forEach { af ->
                atomicWriteBytes(File(assetsDir(finalId), af.name), af.readBytes())
            }

            val updatedMeta = importedMeta.copy(
                id = finalId,
                title = finalTitle,
                hasSourcePdf = sourcePdfFile(finalId).exists(),
                updatedAt = System.currentTimeMillis()
            )
            writeNotebookMetaInternal(updatedMeta)

            val index = loadLibraryIndex()
            val newNotebooks = if (index.notebooks.any { it.id == finalId }) {
                index.notebooks.map { if (it.id == finalId) updatedMeta else it }
            } else {
                listOf(updatedMeta) + index.notebooks
            }
            saveLibraryIndexInternal(index.copy(notebooks = newNotebooks))
            updatedMeta
        } finally {
            stagingDir.deleteRecursively()
        }
    }
}
