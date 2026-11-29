package app.folia.data.backup

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import app.folia.core.backup.BackupCrypto
import app.folia.core.backup.BackupException
import app.folia.core.backup.BackupKeys
import app.folia.core.backup.BackupManifest
import app.folia.core.backup.isSafePhotoName
import app.folia.core.session.LockReason
import app.folia.core.session.SessionManager
import app.folia.data.db.FoliaDatabase
import app.folia.data.photos.PhotoStore
import app.folia.data.repository.ActivityLogger
import app.folia.data.security.DatabaseKeyProvider
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.zetetic.database.sqlcipher.SQLiteDatabase
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** What a finished export or restore contained. */
data class BackupSummary(val createdAt: Long, val schemaVersion: Int, val photoCount: Int)

/**
 * Writes and reads Folia backup files ([BackupManifest] describes the format). Works on plain
 * streams so the same code serves a local file, Google Drive (later) and test fixtures.
 *
 * Neither direction exposes the device's own keys: export re-encrypts the database and every
 * photo for fresh random backup keys, sealed with the backup password; restore re-encrypts
 * everything for this device's keys. A restore replaces ALL data on the device, and the app
 * process must restart afterwards ([restore] returns; the caller restarts).
 */
@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: FoliaDatabase,
    private val photos: PhotoStore,
    private val signIn: SessionManager,
    private val log: ActivityLogger,
) {
    private val work: File get() = File(context.noBackupFilesDir, "backup_work")

    /** Writes a complete backup of this device to [out] (not closed). */
    suspend fun export(out: OutputStream, password: CharArray): BackupSummary = withContext(Dispatchers.IO) {
        require(password.isNotEmpty()) { "A backup password is required" }
        val dir = freshWorkDir()
        try {
            val keys = BackupKeys(BackupCrypto.randomBytes(32), newPhotoKeyset())
            val dbFile = snapshotDatabaseFor(keys.database, dir)
            val files = photos.storedFiles()
            val manifest = BackupCrypto.seal(
                password, keys, createdAt = System.currentTimeMillis(), schemaVersion = FoliaDatabase.VERSION,
                appVersion = appVersion(), photoCount = files.size,
            )
            val backupAead = photoAead(keys.photoKeyset)
            val zip = ZipOutputStream(NonClosingOut(out)).apply { setLevel(Deflater.NO_COMPRESSION) }
            zip.use { z ->
                z.putNextEntry(ZipEntry(BackupManifest.ENTRY_MANIFEST)); z.write(manifest.toJson().toByteArray()); z.closeEntry()
                z.putNextEntry(ZipEntry(BackupManifest.ENTRY_DATABASE)); dbFile.inputStream().use { it.copyTo(z) }; z.closeEntry()
                for (f in files) {
                    z.putNextEntry(ZipEntry(BackupManifest.PHOTOS_PREFIX + f.name))
                    val enc = backupAead.newEncryptingStream(NonClosingOut(z), f.name.toByteArray())
                    photos.openDecrypted(f).use { it.copyTo(enc) }
                    enc.close() // finishes the AEAD stream, leaves the zip open
                    z.closeEntry()
                }
            }
            log.log(ActivityLogger.Action.EXPORT, ActivityLogger.Entity.BACKUP, null, details = "photos=${files.size}")
            BackupSummary(manifest.createdAt, manifest.schemaVersion, files.size)
        } finally {
            dir.deleteRecursively()
        }
    }

    /** Reads only the manifest (no password needed): what a backup is, before restoring it. */
    suspend fun inspect(input: InputStream): BackupManifest = withContext(Dispatchers.IO) {
        ZipInputStream(input).use { zip -> readManifest(zip) }
    }

    /**
     * Replaces everything on this device with the backup in [input]. Checks the password and
     * the whole file before touching the live data. Afterwards the database is closed: the
     * caller must restart the app process.
     */
    suspend fun restore(input: InputStream, password: CharArray): BackupSummary = withContext(Dispatchers.IO) {
        val dir = freshWorkDir()
        val stagedPhotos = photos.newStagingDir()
        try {
            val staged = File(dir, "restore.db")
            val manifest: BackupManifest
            var photoCount = 0
            ZipInputStream(input).use { zip ->
                manifest = readManifest(zip)
                if (manifest.schemaVersion > FoliaDatabase.VERSION) throw BackupException.TooNew()
                val keys = BackupCrypto.open(password, manifest)
                val backupAead = photoAead(keys.photoKeyset)
                var sawDatabase = false
                while (true) {
                    val entry = zip.nextEntry ?: break
                    when {
                        entry.name == BackupManifest.ENTRY_DATABASE -> {
                            staged.outputStream().use { zip.copyTo(it) }
                            rekey(staged, from = keys.database, to = devicePassphrase())
                            sawDatabase = true
                        }
                        entry.name.startsWith(BackupManifest.PHOTOS_PREFIX) -> {
                            val name = entry.name.removePrefix(BackupManifest.PHOTOS_PREFIX)
                            if (!isSafePhotoName(name)) throw BackupException.Corrupt("unexpected file")
                            val plain = backupAead.newDecryptingStream(NonClosing(zip), name.toByteArray())
                            try {
                                photos.encryptInto(stagedPhotos, name, plain)
                            } catch (e: java.io.IOException) {
                                throw BackupException.Corrupt("photo")
                            }
                            photoCount++
                        }
                    }
                    zip.closeEntry()
                }
                if (!sawDatabase) throw BackupException.Corrupt("no database")
                if (photoCount != manifest.photoCount) throw BackupException.Corrupt("missing photos")
            }
            noteRestore(staged, manifest)

            // Everything is verified and staged: swap it in.
            signIn.lock(LockReason.MANUAL)
            db.close()
            replaceDatabaseFile(staged)
            photos.replaceAllWith(stagedPhotos)
            Log.i(TAG, "Restored backup: schema ${manifest.schemaVersion}, $photoCount photos")
            BackupSummary(manifest.createdAt, manifest.schemaVersion, photoCount)
        } finally {
            dir.deleteRecursively()
            stagedPhotos.deleteRecursively()
        }
    }

    // ---- database ------------------------------------------------------------------

    /**
     * A copy of the live database re-keyed to [backupKey]. The main file and its WAL are copied
     * inside a transaction, so no write lands halfway; the copy is then opened privately.
     */
    private suspend fun snapshotDatabaseFor(backupKey: ByteArray, dir: File): File {
        val live = context.getDatabasePath(FoliaDatabase.FILE_NAME)
        val copy = File(dir, "export.db")
        db.withTransaction {
            live.copyTo(copy, overwrite = true)
            val wal = File(live.path + "-wal")
            if (wal.exists()) wal.copyTo(File(copy.path + "-wal"), overwrite = true)
        }
        rekey(copy, from = devicePassphrase(), to = backupKey)
        File(copy.path + "-wal").delete()
        File(copy.path + "-shm").delete()
        return copy
    }

    /** Opens a private database file with [from], folds in its WAL and changes its key to [to]. */
    private fun rekey(file: File, from: ByteArray, to: ByteArray) {
        val handle = try {
            SQLiteDatabase.openDatabase(file.path, from, null, SQLiteDatabase.OPEN_READWRITE, null, null)
        } catch (e: Exception) {
            throw BackupException.Corrupt("database")
        }
        handle.use { d ->
            d.rawQuery("PRAGMA journal_mode=DELETE", null).use { it.moveToFirst() }
            d.changePassword(to)
        }
    }

    /** Records the restore in the restored database itself, so the history shows it. */
    private fun noteRestore(staged: File, manifest: BackupManifest) {
        SQLiteDatabase.openDatabase(staged.path, devicePassphrase(), null, SQLiteDatabase.OPEN_READWRITE, null, null).use { d ->
            d.execSQL(
                "INSERT INTO activity_log (timestamp, employee_id, action, entity_type, entity_id, details) VALUES (?, ?, ?, ?, NULL, ?)",
                arrayOf<Any?>(
                    System.currentTimeMillis(), signIn.currentEmployee?.id, ActivityLogger.Action.IMPORT.name,
                    ActivityLogger.Entity.BACKUP, "createdAt=${manifest.createdAt} photos=${manifest.photoCount}",
                ),
            )
        }
    }

    private fun replaceDatabaseFile(staged: File) {
        val live = context.getDatabasePath(FoliaDatabase.FILE_NAME)
        listOf("", "-wal", "-shm", "-journal").forEach { File(live.path + it).delete() }
        check(staged.renameTo(live) || runCatching { staged.copyTo(live, overwrite = true) }.isSuccess) {
            "Could not put the restored database in place"
        }
    }

    private fun devicePassphrase(): ByteArray = DatabaseKeyProvider(context).getOrCreatePassphrase()

    // ---- photos -----------------------------------------------------------------------

    private fun newPhotoKeyset(): ByteArray {
        StreamingAeadConfig.register()
        val handle = KeysetHandle.generateNew(KeyTemplates.get(PhotoStore.KEY_TEMPLATE))
        return TinkProtoKeysetFormat.serializeKeyset(handle, InsecureSecretKeyAccess.get())
    }

    private fun photoAead(keyset: ByteArray): StreamingAead {
        StreamingAeadConfig.register()
        return TinkProtoKeysetFormat.parseKeyset(keyset, InsecureSecretKeyAccess.get())
            .getPrimitive(StreamingAead::class.java)
    }

    // ---- helpers ------------------------------------------------------------------------

    private fun readManifest(zip: ZipInputStream): BackupManifest {
        val first = zip.nextEntry ?: throw BackupException.NotABackup()
        if (first.name != BackupManifest.ENTRY_MANIFEST) throw BackupException.NotABackup()
        val bytes = zip.readNBytesCompat(MAX_MANIFEST)
        zip.closeEntry()
        return BackupManifest.fromJson(String(bytes))
    }

    private fun freshWorkDir(): File = work.apply { deleteRecursively(); mkdirs() }

    private fun appVersion(): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"

    /** Keeps the zip stream open when an inner stream (AEAD) closes. */
    private class NonClosing(input: InputStream) : FilterInputStream(input) {
        override fun close() = Unit
    }

    /** Same for output: closing only flushes. */
    private class NonClosingOut(private val out: OutputStream) : OutputStream() {
        override fun write(b: Int) = out.write(b)
        override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
        override fun flush() = out.flush()
        override fun close() = flush()
    }

    private companion object {
        const val TAG = "FoliaBackup"
        const val MAX_MANIFEST = 64 * 1024
    }
}

private fun InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (true) {
        val n = read(buf)
        if (n < 0) break
        out.write(buf, 0, n)
        if (out.size() > limit) throw BackupException.NotABackup()
    }
    return out.toByteArray()
}
