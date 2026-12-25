package com.inknotes.tablet

import com.inknotes.tablet.data.NotebookRepository
import com.inknotes.tablet.model.CoverStyle
import com.inknotes.tablet.model.InkStroke
import com.inknotes.tablet.model.NotePage
import com.inknotes.tablet.model.PageOrientation
import com.inknotes.tablet.model.PaperTemplate
import com.inknotes.tablet.model.PaperTone
import com.inknotes.tablet.model.PenTool
import com.inknotes.tablet.model.PhotoElement
import com.inknotes.tablet.model.ShapeElement
import com.inknotes.tablet.model.ShapeKind
import com.inknotes.tablet.model.StrokePoint
import com.inknotes.tablet.model.TextBoxElement
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class NotebookSerializationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun roundTripNotebookBundleZipPreservesStrokesShapesTextAndPhotos() = runTest {
        val repo = NotebookRepository(tempFolder.newFolder("inknotes_test"))
        val meta = repo.createNotebook(
            title = "Física Cuántica",
            folderId = null,
            coverStyle = CoverStyle.SAGE_GREEN,
            template = PaperTemplate.CORNELL,
            tone = PaperTone.GOODNOTES_CREAM,
            orientation = PageOrientation.PORTRAIT
        )

        val assetName = repo.saveAssetBytes(meta.id, "jpg", byteArrayOf(1, 2, 3, 4, 5))
        val page = repo.loadPages(meta.id).first().copy(
            strokes = listOf(
                InkStroke(
                    tool = PenTool.FOUNTAIN_PEN,
                    colorArgb = 0xFF1B4FD8,
                    baseWidth = 4.5f,
                    points = listOf(
                        StrokePoint(10f, 20f, pressure = 0.4f),
                        StrokePoint(35f, 48f, pressure = 0.8f)
                    )
                )
            ),
            shapes = listOf(
                ShapeElement(kind = ShapeKind.ARROW, startX = 10f, startY = 10f, endX = 100f, endY = 80f)
            ),
            textBoxes = listOf(
                TextBoxElement(x = 50f, y = 100f, text = "Resumen de clase", isAiSummary = true)
            ),
            photos = listOf(
                PhotoElement(assetFileName = assetName, x = 200f, y = 250f, width = 300f, height = 200f)
            )
        )
        repo.savePage(meta.id, page)

        val zipBytes = ByteArrayOutputStream().use { bos ->
            repo.exportNotebookBundleZip(meta.id, bos)
            bos.toByteArray()
        }
        assertTrue(zipBytes.isNotEmpty())

        val imported = repo.importNotebookBundleZip(ByteArrayInputStream(zipBytes), createCopyIfExists = true)
        assertTrue(imported.id != meta.id)
        assertTrue(imported.title.contains("Física Cuántica"))

        val importedPages = repo.loadPages(imported.id)
        assertEquals(1, importedPages.size)
        val p = importedPages.first()
        assertEquals(1, p.strokes.size)
        assertEquals(2, p.strokes.first().points.size)
        assertEquals(1, p.shapes.size)
        assertEquals(ShapeKind.ARROW, p.shapes.first().kind)
        assertEquals(1, p.textBoxes.size)
        assertTrue(p.textBoxes.first().isAiSummary)
        assertEquals(1, p.photos.size)
        assertTrue(repo.assetFile(imported.id, p.photos.first().assetFileName).exists())
    }
}
