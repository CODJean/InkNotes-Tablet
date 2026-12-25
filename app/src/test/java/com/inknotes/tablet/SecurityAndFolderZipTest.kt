package com.inknotes.tablet

import com.inknotes.tablet.model.FolderItem
import com.inknotes.tablet.pdf.PdfImportExportManager
import com.inknotes.tablet.security.AppSecurityManager
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityAndFolderZipTest {

    @Test
    fun pbkdf2PinHashingAndConstantTimeVerificationWorkCorrectly() {
        val saltA = AppSecurityManager.generateSaltBase64()
        val saltB = AppSecurityManager.generateSaltBase64()
        assertNotEquals(saltA, saltB)

        val hashA = AppSecurityManager.hashPin("4829", saltA)
        val hashB = AppSecurityManager.hashPin("4829", saltB)
        assertNotEquals("Same PIN with different salts must differ", hashA, hashB)

        assertTrue(AppSecurityManager.verifyPin("4829", hashA, saltA))
        assertFalse(AppSecurityManager.verifyPin("4828", hashA, saltA))
        assertFalse(AppSecurityManager.verifyPin("", hashA, saltA))
        assertFalse(AppSecurityManager.verifyPin("4829", hashA, saltB))
    }

    @Test
    fun folderFavoriteAndLockedFieldsSerializeWithBackwardsCompatibility() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val legacyJson = """{"id":"f1","name":"Apuntes","colorHex":4280640491,"createdAt":1000}"""
        val decodedLegacy = json.decodeFromString<FolderItem>(legacyJson)
        assertFalse(decodedLegacy.isFavorite)
        assertFalse(decodedLegacy.isLocked)

        val favLocked = FolderItem(id = "f2", name = "Privada", isFavorite = true, isLocked = true)
        val roundTrip = json.decodeFromString<FolderItem>(json.encodeToString(favLocked))
        assertTrue(roundTrip.isFavorite)
        assertTrue(roundTrip.isLocked)
    }

    @Test
    fun uniqueZipEntryNamesPreventCollisionsForDuplicateTitles() {
        val used = mutableSetOf<String>()
        assertEquals("Calculo_II.pdf", PdfImportExportManager.buildUniqueZipEntryName("Calculo II", "pdf", used))
        assertEquals("Calculo_II_2.pdf", PdfImportExportManager.buildUniqueZipEntryName("Calculo II", "pdf", used))
        assertEquals("calculo_ii_3.pdf", PdfImportExportManager.buildUniqueZipEntryName("calculo ii", "pdf", used))
        assertEquals("Tema_1.pdf", PdfImportExportManager.buildUniqueZipEntryName("Tema: 1?!", "pdf", used))
    }
}
