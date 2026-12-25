package com.inknotes.tablet.notion

import com.inknotes.tablet.model.NotePage
import com.inknotes.tablet.model.NotebookMeta
import com.inknotes.tablet.security.NetworkGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale

data class NotionTarget(
    val id: String,
    val title: String,
    val isDatabase: Boolean
)

data class NotionSyncResult(
    val pageId: String,
    val url: String,
    val messageEs: String
)

data class NotionOAuthSession(
    val accessToken: String,
    val workspaceName: String,
    val workspaceId: String,
    val botId: String,
    val ownerName: String,
    val ownerEmail: String,
    val duplicatedTemplateId: String?
)

data class NotionProfileInfo(
    val workspaceName: String,
    val ownerName: String,
    val ownerEmail: String
)

/**
 * Optional (100% opt-in) Notion integration using official Notion API (`2022-06-28`)
 * over hardened TLS 1.2/1.3 (`NetworkGuard`).
 *
 * - Never sends data unless the user enables Notion and explicitly triggers sync
 *   (or opts a specific notebook into `notionAutoSync`).
 * - Dynamically detects database title property names (`"Name"`, `"Nombre"`, `"Título"`, etc.).
 * - Safely chunks long text (`<= 1900` chars) and block batches (`<= 90` blocks).
 */
class NotionSyncManager(
    private val httpClient: OkHttpClient = NetworkGuard.buildHardenedHttpClient(
        connectTimeoutSec = 20,
        readTimeoutSec = 60,
        writeTimeoutSec = 60
    )
) {
    companion object {
        private const val NOTION_API_BASE = "https://api.notion.com/v1"
        private const val NOTION_VERSION = "2022-06-28"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        const val MAX_RICH_TEXT_LEN = 1900
        const val MAX_BLOCKS_PER_CALL = 90

        fun chunkText(text: String, maxLen: Int = MAX_RICH_TEXT_LEN): List<String> {
            val clean = text.trim()
            if (clean.isEmpty()) return emptyList()
            val out = mutableListOf<String>()
            var pos = 0
            while (pos < clean.length) {
                val end = (pos + maxLen).coerceAtMost(clean.length)
                out.add(clean.substring(pos, end))
                pos = end
            }
            return out
        }

        /**
         * Finds the property name whose Notion schema type is `"title"`, supporting
         * English (`"Name"`), Spanish (`"Nombre"`, `"Título"`), or any custom title column.
         */
        fun resolveDatabaseTitlePropertyName(databaseJson: JSONObject): String {
            val props = databaseJson.optJSONObject("properties") ?: return "Name"
            val keys = props.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val type = props.optJSONObject(key)?.optString("type")
                if (type == "title") return key
            }
            return "Name"
        }

        private fun richTextArray(text: String): JSONArray =
            JSONArray().put(
                JSONObject()
                    .put("type", "text")
                    .put("text", JSONObject().put("content", text))
            )

        private fun heading2Block(text: String): JSONObject =
            JSONObject()
                .put("object", "block")
                .put("type", "heading_2")
                .put("heading_2", JSONObject().put("rich_text", richTextArray(text.take(MAX_RICH_TEXT_LEN))))

        private fun paragraphBlock(text: String): JSONObject =
            JSONObject()
                .put("object", "block")
                .put("type", "paragraph")
                .put("paragraph", JSONObject().put("rich_text", richTextArray(text)))

        private fun calloutBlock(text: String, emoji: String): JSONObject =
            JSONObject()
                .put("object", "block")
                .put("type", "callout")
                .put(
                    "callout",
                    JSONObject()
                        .put("icon", JSONObject().put("type", "emoji").put("emoji", emoji))
                        .put("rich_text", richTextArray(text))
                )

        private fun dividerBlock(): JSONObject =
            JSONObject()
                .put("object", "block")
                .put("type", "divider")
                .put("divider", JSONObject())

        /**
         * Converts a notebook and its pages into compliant Notion blocks (chunked safely).
         */
        fun buildNotionBlocks(
            meta: NotebookMeta,
            folderName: String?,
            pages: List<NotePage>,
            pdfTextByPageIndex: Map<Int, String> = emptyMap()
        ): List<JSONObject> {
            val blocks = mutableListOf<JSONObject>()
            val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es", "ES"))
            val summaryHeader = buildString {
                append("Cuaderno de InkNotes · ${pages.size} página(s)")
                if (!folderName.isNullOrBlank()) append(" · Carpeta: $folderName")
                append(" · Actualizado: ${dateFmt.format(Date(meta.updatedAt))}")
                if (meta.hasSourcePdf) append(" · Incluye PDF base")
            }
            blocks.add(calloutBlock(summaryHeader, "📓"))

            pages.forEach { page ->
                blocks.add(dividerBlock())
                val heading = if (page.pdfPageIndex != null) {
                    "Página ${page.pageNumber} (PDF pág. ${page.pdfPageIndex + 1})"
                } else {
                    "Página ${page.pageNumber} · ${page.template.label}"
                }
                blocks.add(heading2Block(heading))

                // AI summaries stand out as callout blocks
                page.textBoxes.forEach { tb ->
                    chunkText(tb.text).forEach { chunk ->
                        if (tb.isAiSummary) {
                            blocks.add(calloutBlock(chunk, "✨"))
                        } else {
                            blocks.add(paragraphBlock(chunk))
                        }
                    }
                }

                // Include extracted PDF excerpt if available
                val pdfText = page.pdfPageIndex?.let { pdfTextByPageIndex[it + 1] }.orEmpty()
                if (pdfText.isNotBlank()) {
                    chunkText("Extracto PDF:\n$pdfText", maxLen = 1800).take(4).forEach { chunk ->
                        blocks.add(paragraphBlock(chunk))
                    }
                }

                // Metadata line for handwriting/photos/shapes (full vector ink stays safely in InkNotes/Drive PDF)
                if (page.strokes.isNotEmpty() || page.photos.isNotEmpty() || page.shapes.isNotEmpty()) {
                    blocks.add(
                        paragraphBlock(
                            "✍️ ${page.strokes.size} trazo(s) · 📐 ${page.shapes.size} forma(s) · 📷 ${page.photos.size} foto(s)/captura(s)"
                        )
                    )
                }
            }
            return blocks
        }

        fun buildBasicAuthHeader(clientId: String, clientSecret: String): String {
            val raw = "${clientId.trim()}:${clientSecret.trim()}".toByteArray(Charsets.UTF_8)
            return "Basic ${Base64.getEncoder().encodeToString(raw)}"
        }

        fun parseOAuthTokenResponse(rawJson: String): NotionOAuthSession {
            val obj = JSONObject(rawJson)
            val accessToken = obj.optString("access_token").trim()
            require(accessToken.isNotBlank()) { "Notion no devolvió un access_token válido." }
            val userObj = obj.optJSONObject("owner")?.optJSONObject("user")
            val ownerName = userObj?.optString("name").orEmpty()
            val ownerEmail = userObj?.optJSONObject("person")?.optString("email").orEmpty()
            val duplicated = obj.optString("duplicated_template_id").takeIf { it.isNotBlank() && it != "null" }
            return NotionOAuthSession(
                accessToken = accessToken,
                workspaceName = obj.optString("workspace_name").ifBlank { "Workspace Notion" },
                workspaceId = obj.optString("workspace_id"),
                botId = obj.optString("bot_id"),
                ownerName = ownerName,
                ownerEmail = ownerEmail,
                duplicatedTemplateId = duplicated
            )
        }

        fun shouldAutoSync(
            notionSyncEnabled: Boolean,
            notionToken: String,
            notionTargetId: String,
            notebookAutoSync: Boolean
        ): Boolean = notionSyncEnabled &&
            notionToken.isNotBlank() &&
            notionTargetId.isNotBlank() &&
            notebookAutoSync
    }

    private fun cleanToken(raw: String): String {
        val cleaned = raw.trim().removePrefix("Bearer ").trim()
        require(cleaned.isNotEmpty()) { "Introduce tu token de integración de Notion." }
        return cleaned
    }

    private fun baseRequest(path: String, token: String): Request.Builder = Request.Builder()
        .url("$NOTION_API_BASE$path")
        .header("Authorization", "Bearer $token")
        .header("Notion-Version", NOTION_VERSION)

    suspend fun exchangeOAuthCode(
        clientId: String,
        clientSecret: String,
        code: String,
        redirectUri: String
    ): NotionOAuthSession = withContext(Dispatchers.IO) {
        val cleanId = clientId.trim()
        val cleanSecret = clientSecret.trim()
        require(cleanId.isNotEmpty() && cleanSecret.isNotEmpty()) {
            "Configura primero OAuth Client ID y Client Secret de Notion."
        }
        val payload = JSONObject()
            .put("grant_type", "authorization_code")
            .put("code", code.trim())
            .put("redirect_uri", redirectUri)
        val req = Request.Builder()
            .url("$NOTION_API_BASE/oauth/token")
            .header("Authorization", buildBasicAuthHeader(cleanId, cleanSecret))
            .header("Notion-Version", NOTION_VERSION)
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            checkNotionStatus(resp.code, raw)
            parseOAuthTokenResponse(raw)
        }
    }

    suspend fun verifyConnectionProfile(rawToken: String): NotionProfileInfo = withContext(Dispatchers.IO) {
        val token = cleanToken(rawToken)
        val req = baseRequest("/users/me", token).get().build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            checkNotionStatus(resp.code, raw)
            val obj = JSONObject(raw)
            val botObj = obj.optJSONObject("bot")
            val userObj = botObj?.optJSONObject("owner")?.optJSONObject("user")
            val workspaceName = botObj?.optString("workspace_name")?.takeIf { it.isNotBlank() }
                ?: obj.optString("name").ifBlank { "Workspace Notion conectado" }
            val ownerName = userObj?.optString("name").orEmpty()
            val ownerEmail = userObj?.optJSONObject("person")?.optString("email").orEmpty()
            NotionProfileInfo(
                workspaceName = workspaceName,
                ownerName = ownerName,
                ownerEmail = ownerEmail
            )
        }
    }

    suspend fun verifyConnection(rawToken: String): String =
        verifyConnectionProfile(rawToken).workspaceName

    suspend fun searchTargets(rawToken: String): List<NotionTarget> = withContext(Dispatchers.IO) {
        val token = cleanToken(rawToken)
        val body = JSONObject().put("page_size", 50)
        val req = baseRequest("/search", token)
            .post(body.toString().toRequestBody(JSON_MEDIA))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            checkNotionStatus(resp.code, raw)
            val results = JSONObject(raw).optJSONArray("results") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until results.length()) {
                    val item = results.getJSONObject(i)
                    val objType = item.optString("object")
                    if (objType != "page" && objType != "database") continue
                    val id = item.optString("id")
                    val title = extractTargetTitle(item, objType == "database")
                    add(NotionTarget(id = id, title = title, isDatabase = objType == "database"))
                }
            }
        }
    }

    private fun extractTargetTitle(obj: JSONObject, isDb: Boolean): String {
        if (isDb) {
            val arr = obj.optJSONArray("title")
            val text = arr?.optJSONObject(0)?.optString("plain_text").orEmpty()
            return text.ifBlank { "Base de datos sin título" }
        }
        val props = obj.optJSONObject("properties") ?: return "Página sin título"
        val keys = props.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val p = props.optJSONObject(k) ?: continue
            if (p.optString("type") == "title") {
                val t = p.optJSONArray("title")?.optJSONObject(0)?.optString("plain_text").orEmpty()
                if (t.isNotBlank()) return t
            }
        }
        return "Página sin título"
    }

    suspend fun syncNotebook(
        rawToken: String,
        targetId: String,
        targetIsDatabase: Boolean,
        folderName: String?,
        meta: NotebookMeta,
        pages: List<NotePage>,
        pdfTextByPageIndex: Map<Int, String> = emptyMap()
    ): NotionSyncResult = withContext(Dispatchers.IO) {
        val token = cleanToken(rawToken)
        require(targetId.isNotBlank()) { "Elige primero una página o base de datos destino en Notion." }

        val allBlocks = buildNotionBlocks(meta, folderName, pages, pdfTextByPageIndex)
        val firstBatch = allBlocks.take(MAX_BLOCKS_PER_CALL)
        val remainingBatches = allBlocks.drop(MAX_BLOCKS_PER_CALL).chunked(MAX_BLOCKS_PER_CALL)

        val existingId = meta.notionPageId
        val (pageId, pageUrl) = if (!existingId.isNullOrBlank()) {
            // Update existing page cleanly by archiving old children and appending fresh blocks
            runCatching { clearExistingChildren(token, existingId) }
            updatePageTitle(token, existingId, meta.title, targetIsDatabase, targetId)
            if (firstBatch.isNotEmpty()) appendBlocks(token, existingId, firstBatch)
            existingId to (meta.notionPageUrl ?: "https://www.notion.so/${existingId.replace("-", "")}")
        } else {
            val created = createNewPage(token, targetId, targetIsDatabase, meta.title, firstBatch)
            created.first to created.second
        }

        remainingBatches.forEach { batch ->
            appendBlocks(token, pageId, batch)
        }

        NotionSyncResult(
            pageId = pageId,
            url = pageUrl,
            messageEs = "Sincronizado en Notion: \"${meta.title}\" (${allBlocks.size} bloques)."
        )
    }

    private fun createNewPage(
        token: String,
        targetId: String,
        targetIsDatabase: Boolean,
        title: String,
        initialBlocks: List<JSONObject>
    ): Pair<String, String> {
        val titlePropName = if (targetIsDatabase) fetchDatabaseTitleProp(token, targetId) else "title"
        val parent = if (targetIsDatabase) {
            JSONObject().put("database_id", targetId)
        } else {
            JSONObject().put("page_id", targetId)
        }
        val properties = JSONObject().put(
            titlePropName,
            JSONObject().put("title", richTextArray(title.ifBlank { "Cuaderno InkNotes" }))
        )
        val payload = JSONObject()
            .put("parent", parent)
            .put("properties", properties)
            .put("children", JSONArray().apply { initialBlocks.forEach { put(it) } })

        val req = baseRequest("/pages", token)
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            checkNotionStatus(resp.code, raw)
            val obj = JSONObject(raw)
            return obj.getString("id") to obj.optString("url", "")
        }
    }

    private fun updatePageTitle(
        token: String,
        pageId: String,
        title: String,
        targetIsDatabase: Boolean,
        targetId: String
    ) {
        val propName = if (targetIsDatabase) fetchDatabaseTitleProp(token, targetId) else "title"
        val payload = JSONObject().put(
            "properties",
            JSONObject().put(propName, JSONObject().put("title", richTextArray(title)))
        )
        val req = baseRequest("/pages/$pageId", token)
            .patch(payload.toString().toRequestBody(JSON_MEDIA))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (resp.code == 404) {
                throw IllegalStateException("La página previa de Notion fue borrada. Desvincula y vuelve a enviar.")
            }
            checkNotionStatus(resp.code, resp.body?.string().orEmpty())
        }
    }

    private fun fetchDatabaseTitleProp(token: String, databaseId: String): String {
        val req = baseRequest("/databases/$databaseId", token).get().build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) return "Name"
            return resolveDatabaseTitlePropertyName(JSONObject(raw))
        }
    }

    private fun clearExistingChildren(token: String, pageId: String) {
        val req = baseRequest("/blocks/$pageId/children?page_size=100", token).get().build()
        val idsToDelete = mutableListOf<String>()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return
            val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results") ?: return
            for (i in 0 until arr.length()) {
                idsToDelete.add(arr.getJSONObject(i).optString("id"))
            }
        }
        idsToDelete.forEach { blockId ->
            if (blockId.isNotBlank()) {
                val delReq = baseRequest("/blocks/$blockId", token).delete().build()
                httpClient.newCall(delReq).execute().close()
            }
        }
    }

    private fun appendBlocks(token: String, pageId: String, blocks: List<JSONObject>) {
        val payload = JSONObject().put("children", JSONArray().apply { blocks.forEach { put(it) } })
        val req = baseRequest("/blocks/$pageId/children", token)
            .patch(payload.toString().toRequestBody(JSON_MEDIA))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            checkNotionStatus(resp.code, resp.body?.string().orEmpty())
        }
    }

    private fun checkNotionStatus(code: Int, rawBody: String) {
        if (code in 200..299) return
        val detail = runCatching { JSONObject(rawBody).optString("message") }.getOrNull().orEmpty()
        val friendly = when (code) {
            401 -> "Token de Notion inválido o revocado (401)."
            403 -> "Sin permisos en Notion (403). Comparte la página/base de datos con tu integración."
            404 -> "Destino no encontrado en Notion (404)."
            429 -> "Límite temporal de peticiones en Notion (429). Intenta de nuevo en unos segundos."
            else -> "Error HTTP $code de Notion."
        }
        throw IllegalStateException(if (detail.isNotBlank()) "$friendly\n$detail" else friendly)
    }
}
