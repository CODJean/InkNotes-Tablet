package com.inknotes.tablet.drive

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.inknotes.tablet.data.NotebookRepository
import com.inknotes.tablet.model.NotebookMeta
import com.inknotes.tablet.pdf.PdfImportExportManager
import com.inknotes.tablet.security.NetworkGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

data class DriveRemoteFile(
    val id: String,
    val name: String,
    val mimeType: String,
    val modifiedTime: String,
    val sizeBytes: Long
)

data class DriveSyncReport(
    val message: String,
    val bundleFileId: String? = null,
    val pdfFileId: String? = null
)

/**
 * Dual Google Drive integration:
 *
 * 1. **Direct Android Google Drive SAF (Zero Cloud Setup)**: persists a folder chosen via
 *    `ACTION_OPEN_DOCUMENT_TREE` (e.g. a folder in Google Drive) and writes `.inknotes.zip`
 *    and `.pdf` files directly through Android's document provider.
 *
 * 2. **Google Drive REST API v3 (Cloud Sync)**: uses an OAuth Bearer access token to manage
 *    an `"InkNotes Cuadernos"` folder on Google Drive, upload/update bundles and PDFs, list
 *    remote notebooks, and download/restore them onto any tablet.
 */
class GoogleDriveManager(
    private val context: Context,
    private val repository: NotebookRepository,
    private val pdfManager: PdfImportExportManager,
    private val httpClient: OkHttpClient = NetworkGuard.buildHardenedHttpClient(
        connectTimeoutSec = 20,
        readTimeoutSec = 90,
        writeTimeoutSec = 90
    )
) {
    companion object {
        const val DRIVE_FOLDER_NAME = "InkNotes Cuadernos"
        const val BUNDLE_EXTENSION = "inknotes.zip"
        const val BUNDLE_MIME = "application/zip"
        const val PDF_MIME = "application/pdf"
    }

    // -------------------------------------------------------------------------
    // Method 1: Zero-setup SAF Folder Backup (Google Drive Provider / Device)
    // -------------------------------------------------------------------------

    fun resolveTreeDisplayName(treeUri: Uri): String {
        return runCatching {
            DocumentFile.fromTreeUri(context, treeUri)?.name ?: "Carpeta Google Drive"
        }.getOrDefault("Carpeta Google Drive")
    }

    suspend fun backupToLinkedFolder(
        treeUriString: String,
        meta: NotebookMeta,
        alsoExportPdf: Boolean = true,
        backupPassphrase: String? = null
    ): DriveSyncReport = withContext(Dispatchers.IO) {
        require(treeUriString.isNotBlank()) { "Primero vincula una carpeta de Google Drive." }
        val treeUri = Uri.parse(treeUriString)
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalStateException("No se pudo acceder a la carpeta vinculada. Vuelve a seleccionarla.")

        val bundleName = pdfManager.safeFileName(meta.title, BUNDLE_EXTENSION)
        writeOrReplaceDoc(rootDoc, bundleName, BUNDLE_MIME) { os ->
            repository.exportNotebookBundleZip(meta.id, os, backupPassphrase)
        }

        if (alsoExportPdf) {
            val pdfName = pdfManager.safeFileName(meta.title, "pdf")
            writeOrReplaceDoc(rootDoc, pdfName, PDF_MIME) { os ->
                pdfManager.exportNotebookToPdf(meta.id, os)
            }
        }

        repository.updateNotebookMeta(meta.copy(lastSyncedAt = System.currentTimeMillis()))
        val msg = if (alsoExportPdf) {
            "Guardado \"$bundleName\" y PDF en la carpeta vinculada."
        } else {
            "Guardado \"$bundleName\" en la carpeta vinculada."
        }
        DriveSyncReport(message = msg)
    }

    private suspend fun writeOrReplaceDoc(
        folder: DocumentFile,
        fileName: String,
        mimeType: String,
        writer: suspend (java.io.OutputStream) -> Unit
    ) {
        folder.findFile(fileName)?.delete()
        val created = folder.createFile(mimeType, fileName)
            ?: throw IllegalStateException("No se pudo crear \"$fileName\" en la carpeta.")
        context.contentResolver.openOutputStream(created.uri, "wt")?.use { os ->
            writer(os)
        } ?: throw IllegalStateException("No se pudo abrir el flujo de escritura para \"$fileName\".")
    }

    // -------------------------------------------------------------------------
    // Method 2: Google Drive REST API v3 Cloud Sync
    // -------------------------------------------------------------------------

    suspend fun ensureCloudFolder(accessToken: String, cachedFolderId: String): String =
        withContext(Dispatchers.IO) {
            val token = cleanToken(accessToken)
            if (cachedFolderId.isNotBlank()) {
                val checkReq = Request.Builder()
                    .url("https://www.googleapis.com/drive/v3/files/$cachedFolderId?fields=id,trashed")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                httpClient.newCall(checkReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val obj = JSONObject(resp.body?.string().orEmpty())
                        if (!obj.optBoolean("trashed", false)) return@withContext cachedFolderId
                    }
                }
            }

            val q = "name='$DRIVE_FOLDER_NAME' and mimeType='application/vnd.google-apps.folder' and trashed=false"
            val encodedQ = Uri.encode(q)
            val searchReq = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files?q=$encodedQ&fields=files(id,name)&pageSize=10")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            httpClient.newCall(searchReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                checkAuthOrThrow(resp.code, raw)
                val files = JSONObject(raw).optJSONArray("files")
                if (files != null && files.length() > 0) {
                    return@withContext files.getJSONObject(0).getString("id")
                }
            }

            val metadata = JSONObject()
                .put("name", DRIVE_FOLDER_NAME)
                .put("mimeType", "application/vnd.google-apps.folder")
            val createReq = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files?fields=id")
                .header("Authorization", "Bearer $token")
                .post(metadata.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(createReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                checkAuthOrThrow(resp.code, raw)
                JSONObject(raw).getString("id")
            }
        }

    suspend fun uploadNotebookToCloud(
        accessToken: String,
        cachedFolderId: String,
        meta: NotebookMeta,
        alsoUploadPdf: Boolean = true,
        backupPassphrase: String? = null
    ): Pair<String, DriveSyncReport> = withContext(Dispatchers.IO) {
        val token = cleanToken(accessToken)
        val folderId = ensureCloudFolder(token, cachedFolderId)

        val bundleBytes = ByteArrayOutputStream().use { bos ->
            repository.exportNotebookBundleZip(meta.id, bos, backupPassphrase)
            bos.toByteArray()
        }
        val bundleName = pdfManager.safeFileName(meta.title, BUNDLE_EXTENSION)
        val bundleFileId = uploadMultipartFile(
            token = token,
            existingFileId = meta.driveFileId,
            folderId = folderId,
            fileName = bundleName,
            mimeType = BUNDLE_MIME,
            data = bundleBytes
        )

        var pdfFileId = meta.drivePdfFileId
        if (alsoUploadPdf) {
            val pdfBytes = ByteArrayOutputStream().use { bos ->
                pdfManager.exportNotebookToPdf(meta.id, bos)
                bos.toByteArray()
            }
            val pdfName = pdfManager.safeFileName(meta.title, "pdf")
            pdfFileId = uploadMultipartFile(
                token = token,
                existingFileId = meta.drivePdfFileId,
                folderId = folderId,
                fileName = pdfName,
                mimeType = PDF_MIME,
                data = pdfBytes
            )
        }

        repository.updateNotebookMeta(
            meta.copy(
                driveFileId = bundleFileId,
                drivePdfFileId = pdfFileId,
                lastSyncedAt = System.currentTimeMillis()
            )
        )

        val report = DriveSyncReport(
            message = if (alsoUploadPdf) {
                "Cuaderno y PDF sincronizados en \"$DRIVE_FOLDER_NAME\"."
            } else {
                "Cuaderno sincronizado en \"$DRIVE_FOLDER_NAME\"."
            },
            bundleFileId = bundleFileId,
            pdfFileId = pdfFileId
        )
        folderId to report
    }

    private fun uploadMultipartFile(
        token: String,
        existingFileId: String?,
        folderId: String,
        fileName: String,
        mimeType: String,
        data: ByteArray
    ): String {
        val boundary = "inknotes_boundary_${System.currentTimeMillis()}"
        val metaJson = JSONObject().apply {
            put("name", fileName)
            if (existingFileId.isNullOrBlank()) {
                put("parents", JSONArray().put(folderId))
            }
        }
        val bos = ByteArrayOutputStream()
        val header1 = buildString {
            append("--$boundary\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(metaJson.toString())
            append("\r\n--$boundary\r\n")
            append("Content-Type: $mimeType\r\n\r\n")
        }
        bos.write(header1.toByteArray(Charsets.UTF_8))
        bos.write(data)
        bos.write("\r\n--$boundary--".toByteArray(Charsets.UTF_8))

        val url = if (!existingFileId.isNullOrBlank()) {
            "https://www.googleapis.com/upload/drive/v3/files/$existingFileId?uploadType=multipart&fields=id"
        } else {
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id"
        }

        val mediaType = "multipart/related; boundary=$boundary".toMediaType()
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
        val req = if (!existingFileId.isNullOrBlank()) {
            reqBuilder.patch(bos.toByteArray().toRequestBody(mediaType)).build()
        } else {
            reqBuilder.post(bos.toByteArray().toRequestBody(mediaType)).build()
        }

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            checkAuthOrThrow(resp.code, raw)
            return JSONObject(raw).getString("id")
        }
    }

    suspend fun listCloudNotebooks(accessToken: String, folderId: String): List<DriveRemoteFile> =
        withContext(Dispatchers.IO) {
            val token = cleanToken(accessToken)
            val targetFolderId = ensureCloudFolder(token, folderId)
            val q = "'$targetFolderId' in parents and trashed=false"
            val url = "https://www.googleapis.com/drive/v3/files?q=${Uri.encode(q)}" +
                "&fields=files(id,name,mimeType,modifiedTime,size)&orderBy=modifiedTime%20desc&pageSize=50"
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                checkAuthOrThrow(resp.code, raw)
                val files = JSONObject(raw).optJSONArray("files") ?: return@withContext emptyList()
                buildList {
                    for (i in 0 until files.length()) {
                        val obj = files.getJSONObject(i)
                        val name = obj.optString("name", "")
                        if (name.endsWith(".inknotes.zip", ignoreCase = true) ||
                            name.endsWith(".pdf", ignoreCase = true)
                        ) {
                            add(
                                DriveRemoteFile(
                                    id = obj.getString("id"),
                                    name = name,
                                    mimeType = obj.optString("mimeType", ""),
                                    modifiedTime = obj.optString("modifiedTime", ""),
                                    sizeBytes = obj.optString("size", "0").toLongOrNull() ?: 0L
                                )
                            )
                        }
                    }
                }
            }
        }

    suspend fun downloadAndImportBundle(
        accessToken: String,
        remoteFileId: String,
        backupPassphrase: String? = null
    ): NotebookMeta =
        withContext(Dispatchers.IO) {
            val token = cleanToken(accessToken)
            val req = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files/$remoteFileId?alt=media")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    checkAuthOrThrow(resp.code, resp.body?.string().orEmpty())
                }
                val stream = resp.body?.byteStream()
                    ?: throw IllegalStateException("La descarga de Google Drive vino vacía.")
                repository.importNotebookBundleZip(stream, createCopyIfExists = true, backupPassphrase = backupPassphrase)
            }
        }

    private fun cleanToken(token: String): String {
        val cleaned = token.trim().removePrefix("Bearer ").trim()
        require(cleaned.isNotEmpty()) {
            "Introduce un token OAuth de Google Drive en Ajustes (o usa el enlace directo de carpeta SAF)."
        }
        return cleaned
    }

    private fun checkAuthOrThrow(code: Int, rawBody: String) {
        if (code in 200..299) return
        val msg = runCatching {
            JSONObject(rawBody).optJSONObject("error")?.optString("message")
        }.getOrNull().orEmpty()
        val friendly = when (code) {
            401 -> "Token de Google Drive expirado o inválido (401). Genera uno nuevo en Ajustes."
            403 -> "Sin permisos en Google Drive (403). Asegúrate de incluir el scope drive.file."
            404 -> "Archivo o carpeta no encontrada en Google Drive (404)."
            else -> "Error HTTP $code de Google Drive."
        }
        throw IllegalStateException(if (msg.isNotBlank()) "$friendly\n$msg" else friendly)
    }
}
