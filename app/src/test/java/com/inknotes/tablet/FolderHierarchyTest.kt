package com.inknotes.tablet

import com.inknotes.tablet.model.FolderHierarchy
import com.inknotes.tablet.model.FolderItem
import com.inknotes.tablet.model.NotebookMeta
import com.inknotes.tablet.pdf.PdfImportExportManager
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderHierarchyTest {

    private val uni = FolderItem(id = "f_uni", name = "Universidad", parentFolderId = null, isLocked = true)
    private val sem2 = FolderItem(id = "f_sem2", name = "Semestre 2", parentFolderId = "f_uni")
    private val calc = FolderItem(id = "f_calc", name = "Cálculo II", parentFolderId = "f_sem2")
    private val personal = FolderItem(id = "f_pers", name = "Personal", parentFolderId = null)
    private val allFolders = listOf(uni, sem2, calc, personal)

    @Test
    fun serializesParentFolderIdWithBackwardsCompatibility() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val legacyJson = """{"id":"legacy","name":"Vieja","colorHex":4280640491,"createdAt":100}"""
        val decoded = json.decodeFromString<FolderItem>(legacyJson)
        assertNull(decoded.parentFolderId)

        val roundTrip = json.decodeFromString<FolderItem>(json.encodeToString(calc))
        assertEquals("f_sem2", roundTrip.parentFolderId)
    }

    @Test
    fun buildsBreadcrumbsCountsSubtreesAndInheritsLockState() {
        val path = FolderHierarchy.buildBreadcrumbPath(allFolders, calc.id)
        assertEquals(listOf("Universidad", "Semestre 2", "Cálculo II"), path.map { it.name })
        assertEquals("Universidad / Semestre 2 / Cálculo II", FolderHierarchy.formatFolderPath(allFolders, calc.id))
        assertEquals("Universidad / Semestre 2", FolderHierarchy.formatParentPath(allFolders, calc))

        val descendants = FolderHierarchy.collectDescendantFolderIds(allFolders, uni.id)
        assertEquals(setOf("f_uni", "f_sem2", "f_calc"), descendants)

        val notebooks = listOf(
            NotebookMeta(title = "Guía", folderId = uni.id),
            NotebookMeta(title = "Integrales", folderId = calc.id),
            NotebookMeta(title = "Diario", folderId = personal.id)
        )
        val (subCount, nbCount) = FolderHierarchy.countFolderContents(allFolders, notebooks, uni.id)
        assertEquals(1, subCount)
        assertEquals(2, nbCount)

        assertEquals(listOf("Semestre 2", "Cálculo II"), FolderHierarchy.relativeSubpathSegments(allFolders, uni.id, calc.id))
        assertEquals(emptyList<String>(), FolderHierarchy.relativeSubpathSegments(allFolders, uni.id, uni.id))

        assertTrue(FolderHierarchy.isEffectivelyLocked(allFolders, calc.id))
        assertFalse(FolderHierarchy.isEffectivelyLocked(allFolders, personal.id))
    }

    @Test
    fun preventsMovingFolderIntoItselfOrDescendantsAndExcludesSubtree() {
        assertFalse(FolderHierarchy.canMoveFolderTo(allFolders, uni.id, uni.id))
        assertFalse(FolderHierarchy.canMoveFolderTo(allFolders, uni.id, sem2.id))
        assertFalse(FolderHierarchy.canMoveFolderTo(allFolders, uni.id, calc.id))
        assertTrue(FolderHierarchy.canMoveFolderTo(allFolders, uni.id, personal.id))
        assertTrue(FolderHierarchy.canMoveFolderTo(allFolders, calc.id, null))
        assertTrue(FolderHierarchy.canMoveFolderTo(allFolders, calc.id, personal.id))

        val filtered = FolderHierarchy.orderedFolderTree(allFolders, excludeSubtreeOf = sem2.id)
        assertEquals(listOf("Personal" to 0, "Universidad" to 0), filtered.map { it.first.name to it.second })
    }

    @Test
    fun handlesCorruptedCyclesSafely() {
        val a = FolderItem(id = "a", name = "A", parentFolderId = "b")
        val b = FolderItem(id = "b", name = "B", parentFolderId = "a")
        val path = FolderHierarchy.buildBreadcrumbPath(listOf(a, b), "a")
        assertEquals(2, path.size)
        val desc = FolderHierarchy.collectDescendantFolderIds(listOf(a, b), "a")
        assertEquals(setOf("a", "b"), desc)
    }

    @Test
    fun buildsNestedUniqueZipEntryPaths() {
        val used = mutableSetOf<String>()
        assertEquals(
            "Semestre_2/Cálculo_II/Tema_1.pdf",
            PdfImportExportManager.buildUniqueZipEntryPath(listOf("Semestre 2", "Cálculo II"), "Tema 1", "pdf", used)
        )
        assertEquals(
            "Semestre_2/Cálculo_II/Tema_1_2.pdf",
            PdfImportExportManager.buildUniqueZipEntryPath(listOf("Semestre 2", "Cálculo II"), "Tema 1", "pdf", used)
        )
        assertEquals(
            "Tema_1.pdf",
            PdfImportExportManager.buildUniqueZipEntryPath(emptyList(), "Tema 1", "pdf", used)
        )
    }
}
