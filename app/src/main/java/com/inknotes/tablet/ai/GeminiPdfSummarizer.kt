package com.inknotes.tablet.ai

import com.inknotes.tablet.model.NotePage
import com.inknotes.tablet.pdf.PdfImportExportManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64
import java.util.concurrent.TimeUnit

enum class SummaryStyle(val label: String, val instruction: String) {
    STUDY_SUMMARY(
        label = "Resumen de estudio",
        instruction = "Redacta un resumen claro y estructurado en español para estudiar: título, resumen ejecutivo en 3-4 líneas, puntos clave con viñetas, fórmulas o datos importantes, y conclusión."
    ),
    CORNELL_NOTES(
        label = "Esquema Cornell",
        instruction = "Organiza el contenido usando el método Cornell en español: 1) PREGUNTAS E IDEAS CLAVE, 2) NOTAS DETALLADAS organizadas por tema, y 3) SÍNTESIS FINAL breve."
    ),
    KEY_CONCEPTS(
        label = "Flashcards / Conceptos",
        instruction = "Extrae los conceptos, definiciones y preguntas clave tipo flashcards (Pregunta -> Respuesta concisa) en español para repasar rápido antes de un examen."
    ),
    STEP_BY_STEP(
        label = "Explicación fácil",
        instruction = "Explica el tema paso a paso de forma didáctica y sencilla en español, con ejemplos cotidianos y advertencias sobre posibles confusiones comunes."
    )
}

enum class SummaryScope(val label: String) {
    CURRENT_PAGE("Página actual"),
    PAGE_RANGE("Rango de páginas"),
    FULL_DOCUMENT("Documento completo")
}

data class SummaryResult(
    val text: String,
    val usedVisionFallback: Boolean,
    val analyzedPageCount: Int,
    val modelUsed: String
)

/**
 * Integrates with Google Gemini REST API (`generateContent`) to summarize PDF documents
 * (both text-based via PDFBox extraction and scanned/visual PDFs via multimodal JPEG pages)
 * or even typed notes from a notebook.
 */
class GeminiPdfSummarizer(
    private val httpClient: OkHttpClient = defaultClient()
) {
    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()

        /**
         * Pure request builder (tested in unit tests without network calls).
         */
        fun buildRequestJson(
            promptText: String,
            imageJpegBase64List: List<String> = emptyList(),
            temperature: Double = 0.35
        ): JSONObject {
            val parts = JSONArray()
            parts.put(JSONObject().put("text", promptText))
            for (b64 in imageJpegBase64List) {
                val inlineData = JSONObject()
                    .put("mime_type", "image/jpeg")
                    .put("data", b64)
                parts.put(JSONObject().put("inline_data", inlineData))
            }
            val content = JSONObject()
                .put("role", "user")
                .put("parts", parts)
            val generationConfig = JSONObject()
                .put("temperature", temperature)
                .put("maxOutputTokens", 4096)

            return JSONObject()
                .put("contents", JSONArray().put(content))
                .put("generationConfig", generationConfig)
        }

        fun extractResponseText(responseJson: String): String {
            val root = JSONObject(responseJson)
            if (root.has("error")) {
                val errMsg = root.optJSONObject("error")?.optString("message").orEmpty()
                throw IllegalStateException(errMsg.ifBlank { "Error desconocido de Gemini API." })
            }
            val candidates = root.optJSONArray("candidates")
                ?: throw IllegalStateException("Gemini no devolvió candidatos de respuesta.")
            if (candidates.length() == 0) {
                throw IllegalStateException("Gemini no generó contenido para este documento.")
            }
            val parts = candidates.getJSONObject(0)
                .optJSONObject("content")
                ?.optJSONArray("parts")
                ?: throw IllegalStateException("La respuesta de Gemini vino vacía.")
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val txt = parts.getJSONObject(i).optString("text", "")
                if (txt.isNotEmpty()) sb.append(txt)
            }
            return sb.toString().trim()
        }
    }

    suspend fun summarizeNotebookPages(
        apiKey: String,
        model: String,
        notebookId: String,
        notebookTitle: String,
        pages: List<NotePage>,
        scope: SummaryScope,
        currentPageIndex: Int,
        rangeStart1Based: Int,
        rangeEnd1Based: Int,
        style: SummaryStyle,
        pdfManager: PdfImportExportManager
    ): SummaryResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        require(cleanKey.isNotEmpty()) {
            "Configura tu API Key de Google Gemini en Ajustes para usar el resumen con IA."
        }
        require(pages.isNotEmpty()) { "No hay páginas para resumir." }

        val selectedPages: List<NotePage> = when (scope) {
            SummaryScope.CURRENT_PAGE -> listOf(pages[currentPageIndex.coerceIn(0, pages.lastIndex)])
            SummaryScope.PAGE_RANGE -> {
                val s = (rangeStart1Based - 1).coerceIn(0, pages.lastIndex)
                val e = (rangeEnd1Based - 1).coerceIn(s, pages.lastIndex)
                pages.subList(s, e + 1)
            }
            SummaryScope.FULL_DOCUMENT -> pages
        }

        // Gather PDF text if pages originate from an imported PDF
        val pdfPageNumbers = selectedPages.mapNotNull { it.pdfPageIndex?.plus(1) }.sorted()
        val textByPdfPage = if (pdfPageNumbers.isNotEmpty()) {
            pdfManager.extractPdfText(
                notebookId = notebookId,
                startPage1Based = pdfPageNumbers.first(),
                endPage1Based = pdfPageNumbers.last()
            )
        } else {
            emptyMap()
        }

        val combinedTextBuilder = StringBuilder()
        var totalChars = 0
        for (p in selectedPages) {
            val pdfText = p.pdfPageIndex?.let { textByPdfPage[it + 1] }.orEmpty()
            val noteText = p.textBoxes.joinToString("\n") { it.text }.trim()
            val merged = listOf(pdfText, noteText).filter { it.isNotBlank() }.joinToString("\n")
            if (merged.isNotBlank()) {
                combinedTextBuilder.append("\n--- Página ${p.pageNumber} ---\n").append(merged).append("\n")
                totalChars += merged.length
            }
        }

        val avgCharsPerPage = totalChars.toFloat() / selectedPages.size.coerceAtLeast(1)
        val shouldUseVision = avgCharsPerPage < 45f && pdfPageNumbers.isNotEmpty()

        val imageBase64List = if (shouldUseVision) {
            val pageIndices = selectedPages.mapNotNull { it.pdfPageIndex }.take(8)
            pdfManager.renderPagesAsJpegBytes(notebookId, pageIndices)
                .map { (_, bytes) -> Base64.getEncoder().encodeToString(bytes) }
        } else {
            emptyList()
        }

        val prompt = buildString {
            appendLine("Eres un tutor académico experto en síntesis de apuntes universitarios y escolares.")
            appendLine("Documento: \"$notebookTitle\" (${selectedPages.size} página(s) analizadas).")
            appendLine("Tarea: ${style.instruction}")
            appendLine("Usa formato limpio con encabezados claros y viñetas (sin tablas complejas de markdown).")
            if (combinedTextBuilder.isNotBlank()) {
                val truncated = combinedTextBuilder.toString().take(48_000)
                appendLine("\nContenido extraído del documento:")
                appendLine(truncated)
            } else if (shouldUseVision) {
                appendLine("\nEl PDF parece escaneado o basado en imágenes. Lee con cuidado las imágenes adjuntas y resume su contenido completo.")
            } else {
                appendLine("\nNo se detectó texto digital en las páginas seleccionadas. Indica al usuario que puede añadir texto o importar un PDF con contenido.")
            }
        }

        if (combinedTextBuilder.isBlank() && imageBase64List.isEmpty()) {
            throw IllegalStateException(
                "Las páginas seleccionadas no tienen texto extraíble ni páginas PDF escaneadas para analizar."
            )
        }

        val payload = buildRequestJson(promptText = prompt, imageJpegBase64List = imageBase64List)
        val safeModel = model.trim().ifBlank { "gemini-2.5-flash" }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$safeModel:generateContent?key=$cleanKey"

        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty()
                val friendly = when (response.code) {
                    400, 401, 403 -> "API Key inválida o sin permisos (${response.code}). Revisa tu clave en Ajustes."
                    404 -> "El modelo \"$safeModel\" no está disponible. Prueba gemini-2.5-flash."
                    429 -> "Límite de cuota alcanzado (429). Espera unos segundos e inténtalo de nuevo."
                    else -> "Error HTTP ${response.code} al llamar a Gemini."
                }
                throw IllegalStateException(if (detail.isNotBlank()) "$friendly\n$detail" else friendly)
            }
            val summaryText = extractResponseText(body)
            SummaryResult(
                text = summaryText,
                usedVisionFallback = shouldUseVision && imageBase64List.isNotEmpty(),
                analyzedPageCount = selectedPages.size,
                modelUsed = safeModel
            )
        }
    }
}
