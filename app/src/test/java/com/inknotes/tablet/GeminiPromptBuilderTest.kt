package com.inknotes.tablet

import com.inknotes.tablet.ai.GeminiPdfSummarizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiPromptBuilderTest {

    @Test
    fun buildRequestJsonSupportsTextOnlyAndMultimodalVision() {
        val textOnly = GeminiPdfSummarizer.buildRequestJson("Resume este tema")
        val textParts = textOnly.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        assertEquals(1, textParts.length())
        assertEquals("Resume este tema", textParts.getJSONObject(0).getString("text"))

        val multimodal = GeminiPdfSummarizer.buildRequestJson(
            promptText = "Resume PDF escaneado",
            imageJpegBase64List = listOf("Zm9v", "YmFy")
        )
        val mmParts = multimodal.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        assertEquals(3, mmParts.length())
        assertEquals("image/jpeg", mmParts.getJSONObject(1).getJSONObject("inline_data").getString("mime_type"))
        assertEquals("Zm9v", mmParts.getJSONObject(1).getJSONObject("inline_data").getString("data"))
    }

    @Test
    fun extractResponseTextParsesCandidatesProperly() {
        val sampleJson = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "text": "Título: Derivadas\n" },
                      { "text": "• Punto clave 1" }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        val extracted = GeminiPdfSummarizer.extractResponseText(sampleJson)
        assertTrue(extracted.contains("Título: Derivadas"))
        assertTrue(extracted.contains("• Punto clave 1"))
    }
}
