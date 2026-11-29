package app.folia.core.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupFormatTest {
    private val keys = BackupKeys(BackupCrypto.randomBytes(32), "keyset-bytes".toByteArray())

    private fun sealed(password: String = "correct horse") = BackupCrypto.seal(
        password.toCharArray(), keys, createdAt = 1_795_875_240_000, schemaVersion = 6,
        appVersion = "0.1.0", photoCount = 13, iterations = 1_000,
    )

    @Test fun rightPasswordOpensTheKeys() {
        val opened = BackupCrypto.open("correct horse".toCharArray(), sealed())
        assertArrayEquals(keys.database, opened.database)
        assertArrayEquals(keys.photoKeyset, opened.photoKeyset)
    }

    @Test fun wrongPasswordIsRejected() {
        assertThrows(BackupException.WrongPassword::class.java) {
            BackupCrypto.open("Correct horse".toCharArray(), sealed())
        }
    }

    @Test fun editedHeaderIsRejected() {
        // Claiming another schema version (e.g. to skip a migration) breaks the seal.
        val tampered = sealed().copy(schemaVersion = 7)
        assertThrows(BackupException.WrongPassword::class.java) {
            BackupCrypto.open("correct horse".toCharArray(), tampered)
        }
    }

    @Test fun manifestRoundTripsThroughJson() {
        val m = sealed()
        assertEquals(m, BackupManifest.fromJson(m.toJson()))
    }

    @Test fun manifestHoldsNoKeysInTheClear() {
        val json = sealed().toJson()
        assertFalse(json.contains("keyset-bytes"))
        assertTrue(json.contains("\"schemaVersion\":6"))
    }

    @Test fun otherFilesAreNotBackups() {
        assertThrows(BackupException.NotABackup::class.java) { BackupManifest.fromJson("{\"hello\":1}") }
        assertThrows(BackupException.NotABackup::class.java) {
            BackupManifest.fromJson(sealed().copy(format = "zip").toJson())
        }
    }

    @Test fun newerFormatIsRefused() {
        assertThrows(BackupException.TooNew::class.java) {
            BackupManifest.fromJson(sealed().copy(formatVersion = 99).toJson())
        }
    }

    @Test fun photoNamesAreChecked() {
        assertTrue(isSafePhotoName("3f2a9c1e-1b2c-4d5e-8f90-1234567890ab.enc"))
        assertFalse(isSafePhotoName("../databases/folia.db"))
        assertFalse(isSafePhotoName("photo.jpg"))
    }
}
