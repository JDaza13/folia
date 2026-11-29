package app.folia.data.photos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.LruCache
import androidx.exifinterface.media.ExifInterface
import app.folia.core.model.PHOTO_JPEG_QUALITY
import app.folia.core.model.PHOTO_MAX_EDGE
import app.folia.core.model.StoredPhoto
import app.folia.core.model.sampleSizeFor
import app.folia.core.model.scaledSize
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Encrypted photo files under filesDir/photos.
 *
 * Every image is downscaled to ~[PHOTO_MAX_EDGE] px, JPEG-compressed and written through Tink
 * streaming AEAD. The Tink keyset is itself encrypted by a non-exportable Android Keystore key
 * (same idea as the database key), so a copied file is useless off this device. Images are
 * only ever decrypted into memory, never to disk, and never reach the public gallery.
 */
@Singleton
class PhotoStore @Inject constructor(@ApplicationContext private val context: Context) {

    private val dir: File by lazy { File(context.filesDir, DIR).apply { mkdirs() } }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val aead: StreamingAead by lazy {
        StreamingAeadConfig.register()
        @Suppress("DEPRECATION")
        AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_NAME, KEYSET_PREFS)
            .withKeyTemplate(KeyTemplates.get(KEY_TEMPLATE))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
            .getPrimitive(StreamingAead::class.java)
    }

    /** Decoded images by "file@maxEdge"; sized in KB, about 1/8 of the app's memory. */
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }

    /** Stores a picture taken in the app. [rotationDegrees] comes from CameraX. */
    suspend fun importCapture(bitmap: Bitmap, rotationDegrees: Int): StoredPhoto = withContext(Dispatchers.Default) {
        store(rotate(bitmap, rotationDegrees))
    }

    /** Stores an image chosen with the system photo picker (EXIF orientation applied). */
    suspend fun importUri(uri: Uri): StoredPhoto = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Not an image" }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, PHOTO_MAX_EDGE)
        }
        val decoded = resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("Could not decode image")
        val degrees = runCatching {
            resolver.openInputStream(uri).use { ExifInterface(requireNotNull(it)).rotationDegrees }
        }.getOrDefault(0)
        store(rotate(decoded, degrees))
    }

    /**
     * Decrypts [fileName] and returns it scaled so the long edge is roughly [maxEdge].
     * Null if the file is missing or cannot be read.
     */
    suspend fun load(fileName: String, maxEdge: Int): Bitmap? {
        val key = "$fileName@$maxEdge"
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val bytes = decrypt(fileName)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val options = BitmapFactory.Options().apply {
                    inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, maxEdge)
                }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            }.getOrNull()?.also { cache.put(key, it) }
        }
    }

    /** Deletes in the background; for photos stored but never saved (form cancelled). */
    fun discard(fileName: String) {
        scope.launch { delete(fileName) }
    }

    suspend fun delete(fileName: String) = withContext(Dispatchers.IO) {
        File(dir, fileName).delete()
        cache.snapshot().keys.filter { it.startsWith("$fileName@") }.forEach(cache::remove)
    }

    private fun store(source: Bitmap): StoredPhoto {
        val (w, h) = scaledSize(source.width, source.height)
        val scaled = if (w == source.width && h == source.height) source else Bitmap.createScaledBitmap(source, w, h, true)
        val jpeg = ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, PHOTO_JPEG_QUALITY, out)
            out.toByteArray()
        }
        val fileName = "${UUID.randomUUID()}.enc"
        val tmp = File(dir, "$fileName.tmp")
        aead.newEncryptingStream(FileOutputStream(tmp), fileName.toByteArray()).use { it.write(jpeg) }
        check(tmp.renameTo(File(dir, fileName))) { "Could not store photo" }
        return StoredPhoto(fileName, w, h, System.currentTimeMillis())
    }

    private fun decrypt(fileName: String): ByteArray =
        aead.newDecryptingStream(FileInputStream(File(dir, fileName)), fileName.toByteArray()).use { it.readBytes() }

    // ---- backups (see BackupManager) -------------------------------------------------

    /** Every stored photo and avatar file. */
    fun storedFiles(): List<File> = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".enc") }.orEmpty()

    /** Plain image bytes of a stored file, streamed. */
    fun openDecrypted(file: File): InputStream =
        aead.newDecryptingStream(FileInputStream(file), file.name.toByteArray())

    /** An empty folder to restore photos into before they replace the live ones. */
    fun newStagingDir(): File = File(context.filesDir, STAGING_DIR).apply { deleteRecursively(); mkdirs() }

    /** Encrypts [plain] with this device's keys as [name] inside [target]. */
    fun encryptInto(target: File, name: String, plain: InputStream) {
        aead.newEncryptingStream(FileOutputStream(File(target, name)), name.toByteArray()).use { plain.copyTo(it) }
    }

    /** Swaps the live photos for [staged] (a restore). */
    fun replaceAllWith(staged: File) {
        cache.evictAll()
        val old = File(context.filesDir, "photos_old").apply { deleteRecursively() }
        if (dir.exists()) check(dir.renameTo(old)) { "Could not move the old photos" }
        check(staged.renameTo(dir)) { "Could not put the restored photos in place" }
        old.deleteRecursively()
    }

    private fun rotate(bitmap: Bitmap, degrees: Int): Bitmap {
        if (degrees % 360 == 0) return bitmap
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    companion object {
        const val KEY_TEMPLATE = "AES256_GCM_HKDF_4KB"
        private const val STAGING_DIR = "photos_restore"
        private const val DIR = "photos"
        private const val KEYSET_NAME = "folia_photo_keyset"
        private const val KEYSET_PREFS = "folia_photo_keys"
        private const val MASTER_KEY_URI = "android-keystore://folia_photo_master_key"
    }
}
