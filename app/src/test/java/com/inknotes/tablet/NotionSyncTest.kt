package com.inknotes.tablet

import com.inknotes.tablet.model.NotePage
import com.inknotes.tablet.model.NotebookMeta
import com.inknotes.tablet.model.TextBoxElement
import com.inknotes.tablet.notion.NotionSyncManager
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotionSyncTest {

    @Test
    fun resolvesSpanishAndEnglishDatabaseTitlePropertyNames() {
        val spanishDb = JSONObject(
            """
            {
              "properties": {
                "Materia": { "type": "select" },
                "Nombre": { "type": "title" }
              }
            }
            """.trimIndent()
        )
        assertEquals("Nombre", NotionSyncManager.resolveDatabaseTitlePropertyName(spanishDb))

        val englishDb = JSONObject(
            """
            {
              "properties": {
                "Tags": { "type": "multi_select" },
                "Page Title": { "type": "title" }
              }
            }
            """.trimIndent()
        )
        assertEquals("Page Title", NotionSyncManager.resolveDatabaseTitlePropertyName(englishDb))
    }

    @Test
    fun chunksLongRichTextUnderNotion2000CharLimitAndFormatsAiSummaryCallouts() {
        val longText = "A".repeat(4500)
        val chunks = NotionSyncManager.chunkText(longText)
        assertEquals(3, chunks.size)
        assertTrue(chunks.all { it.length <= NotionSyncManager.MAX_RICH_TEXT_LEN })

        val meta = NotebookMeta(title = "Anatomía")
        val page = NotePage(
            pageNumber = 1,
            textBoxes = listOf(
                TextBoxElement(x = 0f, y = 0f, text = longText, isAiSummary = true)
            )
        )
        val blocks = NotionSyncManager.buildNotionBlocks(meta, "Medicina", listOf(page))
        val calloutCount = blocks.count { it.optString("type") == "callout" }
        assertTrue("Expected header callout + 3 chunked AI summary callouts", calloutCount >= 4)
    }

    @Test
    fun autoSyncIsStrictlyOptInAndDisabledUnlessAllConditionsMet() {
        assertFalse(NotionSyncManager.shouldAutoSync(false, "ntn_123", "target", true))
        assertFalse(NotionSyncManager.shouldAutoSync(true, "", "target", true))
        assertFalse(NotionSyncManager.shouldAutoSync(true, "ntn_123", "", true))
        assertFalse(NotionSyncManager.shouldAutoSync(true, "ntn_123", "target", false))
        assertTrue(NotionSyncManager.shouldAutoSync(true, "ntn_123", "target", true))
    }
}
