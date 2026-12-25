package com.inknotes.tablet

import com.inknotes.tablet.data.NotebookRepository
import com.inknotes.tablet.model.CoverStyle
import com.inknotes.tablet.model.PageOrientation
import com.inknotes.tablet.model.PaperTemplate
import com.inknotes.tablet.model.PaperTone
import com.inknotes.tablet.security.VaultCryptoManager
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class VaultCryptoTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun aesGcmLocalEnvelopeRoundTripsAndDetectsTampering() {
        val cipher = VaultCryptoManager.JvmSecretKeyByteCipher()
        val secret = "Mis apuntes privados de Medicina".toByteArray(Charsets.UTF_8)
        val encrypted = cipher.encrypt(secret)
        assertTrue(VaultCryptoManager.isLocalEncrypted(encrypted))
        assertArrayEquals(secret, cipher.decrypt(encrypted))

        // Flip 1 bit in ciphertext -> GCM auth tag MUST reject tampering!
        val tampered = encrypted.copyOf()
        tampered[tampered.lastIndex] = (tampered.last().toInt() xor 0x01).toByte()
        var threw = false
        try {
            cipher.decrypt(tampered)
        } catch (_: SecurityException) {
            threw = true
        }
        assertTrue("Tampered ciphertext must throw SecurityException", threw)
    }

    @Test
    fun legacyPlaintextReadsTransparentlyWithoutLosingNotes() {
        val cipher = VaultCryptoManager.JvmSecretKeyByteCipher()
        val legacy = "{\"title\":\"Cuaderno antiguo\"}".toByteArray(Charsets.UTF_8)
        assertFalse(VaultCryptoManager.isLocalEncrypted(legacy))
        assertArrayEquals(legacy, VaultCryptoManager.decryptOrPlaintext(cipher, legacy))
    }

    @Test
    fun e2eeBackupPassphraseProtectsCloudBundlesAndRejectsWrongPassword() = runTest {
        val cipher = VaultCryptoManager.JvmSecretKeyByteCipher()
        val repo = NotebookRepository(tempFolder.newFolder("vault_repo"), cipher)
        val meta = repo.createNotebook(
            title = "Diario Cifrado",
            folderId = null,
            coverStyle = CoverStyle.CHARCOAL_DARK,
            template = PaperTemplate.RULED,
            tone = PaperTone.GOODNOTES_CREAM,
            orientation = PageOrientation.PORTRAIT
        )

        val e2eeBytes = ByteArrayOutputStream().use { bos ->
            repo.exportNotebookBundleZip(meta.id, bos, backupPassphrase = "MiClaveSegura#2026")
            bos.toByteArray()
        }
        assertTrue(VaultCryptoManager.isPassphraseEncrypted(e2eeBytes))

        // Wrong passphrase must fail
        var failed = false
        try {
            repo.importNotebookBundleZip(ByteArrayInputStream(e2eeBytes), backupPassphrase = "ClaveEquivocada")
        } catch (_: SecurityException) {
            failed = true
        }
        assertTrue("Wrong E2EE passphrase must throw SecurityException", failed)

        // Correct passphrase restores full notebook and stores encrypted on disk
        val restored = repo.importNotebookBundleZip(
            ByteArrayInputStream(e2eeBytes),
            createCopyIfExists = true,
            backupPassphrase = "MiClaveSegura#2026"
        )
        assertEquals("Diario Cifrado (Importado)", restored.title)
    }
}
