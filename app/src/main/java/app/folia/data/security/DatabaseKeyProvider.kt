package app.folia.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Provides the SQLCipher passphrase.
 *
 * The passphrase is 32 random bytes generated once. It is stored on disk only in encrypted
 * form, wrapped with an AES-256-GCM key that lives in the Android Keystore and can never be
 * exported. The wrapped file sits in noBackupFilesDir so it is never part of any OS backup.
 *
 * Folia's own backup feature (later phase) will export the passphrase re-wrapped with a
 * password-derived key instead.
 */
class DatabaseKeyProvider(context: Context) {

    private val wrappedKeyFile = File(context.noBackupFilesDir, WRAPPED_KEY_FILE)

    @Synchronized
    fun getOrCreatePassphrase(): ByteArray {
        val wrappingKey = getOrCreateWrappingKey()
        if (wrappedKeyFile.exists()) {
            return unwrap(wrappingKey, wrappedKeyFile.readBytes())
        }
        val passphrase = ByteArray(PASSPHRASE_BYTES).also { SecureRandom().nextBytes(it) }
        val tmp = File(wrappedKeyFile.parentFile, "$WRAPPED_KEY_FILE.tmp")
        tmp.writeBytes(wrap(wrappingKey, passphrase))
        check(tmp.renameTo(wrappedKeyFile)) { "Could not store the database key" }
        return passphrase
    }

    private fun getOrCreateWrappingKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            .apply { init(spec) }
            .generateKey()
    }

    /** Output layout: [iv length (1 byte)][iv][ciphertext + GCM tag]. */
    private fun wrap(key: SecretKey, plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
        val iv = cipher.iv
        return byteArrayOf(iv.size.toByte()) + iv + cipher.doFinal(plain)
    }

    private fun unwrap(key: SecretKey, blob: ByteArray): ByteArray {
        val ivSize = blob[0].toInt()
        val iv = blob.copyOfRange(1, 1 + ivSize)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        }
        return cipher.doFinal(blob.copyOfRange(1 + ivSize, blob.size))
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "folia_db_wrapping_key"
        const val WRAPPED_KEY_FILE = "db_key.bin"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
        const val PASSPHRASE_BYTES = 32
    }
}
