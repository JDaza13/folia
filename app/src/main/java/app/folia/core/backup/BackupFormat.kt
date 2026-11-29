package app.folia.core.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * A Folia backup file (".folia") is a ZIP with:
 * - `manifest.json`: this [BackupManifest]. Holds no personal data: only format info, the
 *   password parameters and the sealed backup keys.
 * - `database.db`: the SQLCipher database, encrypted with a random backup key.
 * - `photos/<name>`: every photo, Tink streaming-AEAD encrypted with a random backup keyset.
 *
 * The backup keys ([BackupKeys]) are sealed with AES-256-GCM under a key derived from the
 * backup password (PBKDF2-HMAC-SHA256). The device's own keys never leave the device: export
 * re-encrypts for the backup keys, restore re-encrypts for the new device's keys. The same
 * file works for a local export, Google Drive and test fixtures.
 */
@Serializable
data class BackupManifest(
    val format: String = FORMAT,
    val formatVersion: Int = FORMAT_VERSION,
    val createdAt: Long,
    /** Room schema version of the database inside. */
    val schemaVersion: Int,
    val appVersion: String,
    val photoCount: Int,
    val kdf: Kdf,
    val sealedKeys: Sealed,
) {
    @Serializable
    data class Kdf(val algorithm: String = KDF_ALGORITHM, val iterations: Int, val salt: String)

    @Serializable
    data class Sealed(val iv: String, val data: String)

    /** Header fields bound into the GCM tag: changing any of them breaks the password check. */
    fun associatedData(): ByteArray =
        "$format|$formatVersion|$createdAt|$schemaVersion|$photoCount|${kdf.algorithm}|${kdf.iterations}|${kdf.salt}"
            .toByteArray()

    fun toJson(): String = JSON.encodeToString(this)

    companion object {
        const val FORMAT = "folia-backup"
        const val FORMAT_VERSION = 1
        const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
        /** OWASP 2023 guidance for PBKDF2-HMAC-SHA256; about a second on a mid-range tablet. */
        const val DEFAULT_ITERATIONS = 600_000

        const val ENTRY_MANIFEST = "manifest.json"
        const val ENTRY_DATABASE = "database.db"
        const val PHOTOS_PREFIX = "photos/"

        private val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        /** Throws [BackupException.NotABackup] if [json] isn't a manifest we can read. */
        fun fromJson(json: String): BackupManifest {
            val m = runCatching { JSON.decodeFromString<BackupManifest>(json) }.getOrNull()
                ?: throw BackupException.NotABackup()
            if (m.format != FORMAT) throw BackupException.NotABackup()
            if (m.formatVersion > FORMAT_VERSION) throw BackupException.TooNew()
            return m
        }
    }
}

/** The random keys a backup is encrypted with. */
class BackupKeys(val database: ByteArray, val photoKeyset: ByteArray) {
    @Serializable
    private data class Wire(val database: String, val photoKeyset: String)

    fun encode(): ByteArray = Json.encodeToString(Wire(b64(database), b64(photoKeyset))).toByteArray()

    companion object {
        fun decode(bytes: ByteArray): BackupKeys {
            val w = Json.decodeFromString<Wire>(String(bytes))
            return BackupKeys(unb64(w.database), unb64(w.photoKeyset))
        }
    }
}

sealed class BackupException(message: String) : Exception(message) {
    class NotABackup : BackupException("Not a Folia backup file")
    class TooNew : BackupException("This backup was made by a newer version of the app")
    class WrongPassword : BackupException("Wrong password, or the backup was altered")
    class Corrupt(detail: String) : BackupException("The backup file is damaged: $detail")
    class NoSession : BackupException("Nobody is signed in")
}

object BackupCrypto {
    private val random = SecureRandom()

    fun randomBytes(n: Int): ByteArray = ByteArray(n).also { random.nextBytes(it) }

    /**
     * Seals [keys] with [password] and returns the finished manifest. [iterations] is only
     * lowered in tests.
     */
    fun seal(
        password: CharArray,
        keys: BackupKeys,
        createdAt: Long,
        schemaVersion: Int,
        appVersion: String,
        photoCount: Int,
        iterations: Int = BackupManifest.DEFAULT_ITERATIONS,
    ): BackupManifest {
        require(password.isNotEmpty()) { "A backup password is required" }
        val salt = randomBytes(16)
        val iv = randomBytes(12)
        val draft = BackupManifest(
            createdAt = createdAt, schemaVersion = schemaVersion, appVersion = appVersion, photoCount = photoCount,
            kdf = BackupManifest.Kdf(iterations = iterations, salt = b64(salt)),
            sealedKeys = BackupManifest.Sealed(iv = b64(iv), data = ""),
        )
        val cipher = Cipher.getInstance(AES_GCM).apply {
            init(Cipher.ENCRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(128, iv))
            updateAAD(draft.associatedData())
        }
        return draft.copy(sealedKeys = draft.sealedKeys.copy(data = b64(cipher.doFinal(keys.encode()))))
    }

    /** The backup keys, or [BackupException.WrongPassword]. */
    fun open(password: CharArray, manifest: BackupManifest): BackupKeys {
        if (manifest.kdf.algorithm != BackupManifest.KDF_ALGORITHM) throw BackupException.TooNew()
        val salt = unb64(manifest.kdf.salt)
        val cipher = Cipher.getInstance(AES_GCM).apply {
            init(Cipher.DECRYPT_MODE, deriveKey(password, salt, manifest.kdf.iterations), GCMParameterSpec(128, unb64(manifest.sealedKeys.iv)))
            updateAAD(manifest.associatedData())
        }
        val plain = try {
            cipher.doFinal(unb64(manifest.sealedKeys.data))
        } catch (e: AEADBadTagException) {
            throw BackupException.WrongPassword()
        }
        return BackupKeys.decode(plain)
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            val raw = SecretKeyFactory.getInstance(BackupManifest.KDF_ALGORITHM).generateSecret(spec).encoded
            return SecretKeySpec(raw, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private const val AES_GCM = "AES/GCM/NoPadding"
}

/** Photo file names are random UUIDs; anything else in a backup is rejected (no path tricks). */
fun isSafePhotoName(name: String): Boolean = name.matches(Regex("[A-Za-z0-9-]{1,64}\\.enc"))

private fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
private fun unb64(text: String): ByteArray = Base64.getDecoder().decode(text)
