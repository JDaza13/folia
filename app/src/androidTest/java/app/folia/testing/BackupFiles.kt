package app.folia.testing

import app.folia.core.backup.BackupCrypto
import app.folia.core.backup.BackupKeys
import app.folia.core.backup.BackupManifest
import app.folia.data.photos.PhotoStore
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Builds a `.folia` file by hand, laid out the way the app's export writes one ([BackupManifest]),
 * around any database file. Tests use it for backups that today's export can't make, such as one
 * an older app made at an older schema version.
 */
object BackupFiles {
    /**
     * Fewer than the app's default, so tests stay fast (the manifest carries the count, so restore
     * works the same), but no fewer than restore is meant to accept: issue #1's F-03 bounds it to
     * 100 000–10 000 000.
     */
    const val TEST_KDF_ITERATIONS = 100_000

    /**
     * A complete backup file. [database] is a SQLCipher database already encrypted with
     * [databaseKey] (the backup's database key); [photos] maps photo file names to their plain
     * image bytes, which are encrypted here for a fresh backup photo keyset.
     */
    fun write(
        password: CharArray,
        schemaVersion: Int,
        database: ByteArray,
        databaseKey: ByteArray,
        photos: Map<String, ByteArray> = emptyMap(),
        createdAt: Long = System.currentTimeMillis(),
        appVersion: String = "test",
    ): ByteArray {
        StreamingAeadConfig.register()
        val keyset = KeysetHandle.generateNew(KeyTemplates.get(PhotoStore.KEY_TEMPLATE))
        val keys = BackupKeys(databaseKey, TinkProtoKeysetFormat.serializeKeyset(keyset, InsecureSecretKeyAccess.get()))
        val manifest = BackupCrypto.seal(
            password, keys, createdAt = createdAt, schemaVersion = schemaVersion, appVersion = appVersion,
            photoCount = photos.size, iterations = TEST_KDF_ITERATIONS,
        )
        val photoAead = keyset.getPrimitive(StreamingAead::class.java)

        val file = ByteArrayOutputStream()
        ZipOutputStream(file).use { zip ->
            zip.putNextEntry(ZipEntry(BackupManifest.ENTRY_MANIFEST)); zip.write(manifest.toJson().toByteArray()); zip.closeEntry()
            zip.putNextEntry(ZipEntry(BackupManifest.ENTRY_DATABASE)); zip.write(database); zip.closeEntry()
            for ((name, image) in photos) {
                val sealed = ByteArrayOutputStream()
                photoAead.newEncryptingStream(sealed, name.toByteArray()).use { it.write(image) }
                zip.putNextEntry(ZipEntry(BackupManifest.PHOTOS_PREFIX + name)); zip.write(sealed.toByteArray()); zip.closeEntry()
            }
        }
        return file.toByteArray()
    }
}
