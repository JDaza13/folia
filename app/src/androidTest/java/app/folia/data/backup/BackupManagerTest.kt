package app.folia.data.backup

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.folia.core.backup.BackupException
import app.folia.core.model.PHOTO_MAX_EDGE
import app.folia.core.session.SessionManager
import app.folia.data.db.BusinessProfileEntity
import app.folia.data.db.EmployeeEntity
import app.folia.data.db.FoliaDatabase
import app.folia.data.db.PersonEntity
import app.folia.data.db.PhotoEntity
import app.folia.data.db.ServiceEntity
import app.folia.data.db.SessionEntity
import app.folia.data.db.SessionServiceEntity
import app.folia.data.db.SessionServiceRow
import app.folia.data.photos.PhotoStore
import app.folia.data.repository.ActivityLogger
import app.folia.data.security.DatabaseKeyProvider
import app.folia.di.DataModule
import app.folia.testing.SandboxContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SQLiteDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.random.Random

/**
 * Backup export and restore end to end, on real SQLCipher databases and Tink photo files.
 * Each simulated device is a [SandboxContext], so the app's own data on the emulator is never
 * read or replaced.
 */
@RunWith(AndroidJUnit4::class)
class BackupManagerTest {

    private val devices = mutableListOf<Device>()

    @After
    fun tearDown() {
        devices.forEach(Device::destroy)
    }

    @Test
    fun exportThenRestoreOnAnotherDevice_bringsBackEveryRecordAndPhoto() = runBlocking<Unit> {
        val source = newDevice()
        val seeded = source.seed()
        val file = ByteArrayOutputStream()
        val exported = source.backups().export(file, PASSWORD.copyOf())
        assertEquals(FoliaDatabase.VERSION, exported.schemaVersion)
        assertEquals("two avatars and one session photo", 3, exported.photoCount)

        val bytes = file.toByteArray()
        val text = String(bytes, Charsets.ISO_8859_1)
        assertFalse("no readable personal data in the file", text.contains(ID_NUMBER) || text.contains(OBSERVATIONS))
        assertFalse("the database inside is encrypted", text.contains("SQLite format 3"))

        val target = newDevice()
        target.seedUnrelatedPerson()
        val manifest = target.backups().inspect(ByteArrayInputStream(bytes))
        assertEquals(exported.createdAt, manifest.createdAt)
        assertEquals(exported.photoCount, manifest.photoCount)

        val restored = target.backups().restore(ByteArrayInputStream(bytes), PASSWORD.copyOf())
        assertEquals(exported.createdAt, restored.createdAt)
        assertEquals(3, restored.photoCount)

        target.restart()
        val db = target.db
        assertEquals(seeded.profile, db.businessProfileDao().observe().first())
        assertEquals(listOf(seeded.employee), db.employeeDao().observeAll().first())
        assertEquals("the restore replaced the target's own records", listOf(seeded.person), db.personDao().observeActive().first())
        assertEquals(listOf(seeded.service), db.serviceDao().all())
        assertEquals(seeded.serviceSession, db.sessionDao().get(seeded.serviceSession.id))
        assertEquals(
            listOf(
                SessionServiceRow(seeded.serviceSession.id, seeded.service.id, "Peeling", 0),
                SessionServiceRow(seeded.serviceSession.id, null, "Masaje", 1),
            ),
            db.sessionDao().servicesOf(seeded.serviceSession.id),
        )
        assertEquals(listOf(seeded.photo), db.sessionDao().photosOf(seeded.serviceSession.id))
        assertTrue(
            "the restore is recorded in the restored history",
            db.activityLogDao().observeRecent(10).first().any { it.action == "IMPORT" && it.entityType == "backup" },
        )

        target.photos.assertImage(seeded.employee.photoFile!!, Color.RED, 40, 40)
        target.photos.assertImage(seeded.person.photoFile!!, Color.GREEN, 30, 50)
        target.photos.assertImage(seeded.photo.fileName, Color.BLUE, 64, 48)

        // Restore re-encrypts for the new device: the source's keys open neither copy.
        val restoredDb = target.context.getDatabasePath(FoliaDatabase.FILE_NAME)
        assertTrue(target.context.owns(restoredDb))
        assertFalse(opensWith(restoredDb, DatabaseKeyProvider(source.context).getOrCreatePassphrase()))
        assertTrue(opensWith(restoredDb, DatabaseKeyProvider(target.context).getOrCreatePassphrase()))
        val name = seeded.photo.fileName
        File(target.context.filesDir, "photos/$name").copyTo(File(source.context.filesDir, "photos/$name"), overwrite = true)
        assertNull(PhotoStore(source.context).load(name, PHOTO_MAX_EDGE))
    }

    @Test
    fun restoreWithTheWrongPassword_failsAndLeavesTheDeviceAsItWas() = runBlocking<Unit> {
        val source = newDevice()
        source.seed()
        val bytes = ByteArrayOutputStream().also { source.backups().export(it, PASSWORD.copyOf()) }.toByteArray()

        val target = newDevice()
        val existing = target.seedUnrelatedPerson()
        val before = target.fileTree()

        try {
            target.backups().restore(ByteArrayInputStream(bytes), "not-the-password".toCharArray())
            fail("restore should refuse a wrong password")
        } catch (e: BackupException.WrongPassword) {
            // expected
        }

        assertEquals("no staging files left, live files untouched", before, target.fileTree())
        assertEquals("the live database is still open and unchanged", listOf(existing), target.db.personDao().observeActive().first())
    }

    @Test
    fun restoreOfAFileThatIsNotABackup_isRefused() = runBlocking<Unit> {
        val target = newDevice()
        val existing = target.seedUnrelatedPerson()
        val before = target.fileTree()

        try {
            target.backups().restore(ByteArrayInputStream(Random(42).nextBytes(4096)), PASSWORD.copyOf())
            fail("restore should refuse a file that isn't a backup")
        } catch (e: BackupException.NotABackup) {
            // expected
        }

        assertEquals(before, target.fileTree())
        assertEquals(listOf(existing), target.db.personDao().observeActive().first())
    }

    // ---- simulated devices --------------------------------------------------------------

    private fun newDevice(): Device = Device(SandboxContext.create()).also { devices += it }

    /** One "device": its own database, photo store and keys, wired like the app's Hilt graph. */
    private class Device(val context: SandboxContext) {
        private val signIn = SessionManager(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        var db: FoliaDatabase = openDatabase()
            private set
        var photos = PhotoStore(context)
            private set

        fun backups() = BackupManager(context, db, photos, signIn, ActivityLogger(db.activityLogDao(), signIn))

        /** What relaunching the app after a restore does: a fresh database and photo store. */
        fun restart() {
            db.close()
            db = openDatabase()
            photos = PhotoStore(context)
        }

        /** Every file and folder this device has, with sizes (databases excluded: SQLite touches them). */
        fun fileTree(): Map<String, Long> = listOf(context.filesDir, context.noBackupFilesDir)
            .flatMap { root -> root.walkTopDown().map { "${root.name}/${it.relativeTo(root).path}" to if (it.isFile) it.length() else -1L } }
            .toMap()

        fun destroy() {
            db.close()
            context.destroy()
        }

        private fun openDatabase(): FoliaDatabase = DataModule.provideDatabase(context).also {
            it.openHelper.writableDatabase // opens now, so the check below sees the file
            check(context.owns(context.getDatabasePath(FoliaDatabase.FILE_NAME)) && context.getDatabasePath(FoliaDatabase.FILE_NAME).exists()) {
                "The test database is not inside the sandbox"
            }
        }

        suspend fun seed(): Seeded {
            val employeeAvatar = photos.importCapture(solid(Color.RED, 40, 40), 0)
            val employee = EmployeeEntity(
                name = "Ana Test", role = "Staff", colorIndex = 2, photoFile = employeeAvatar.fileName,
                createdAt = NOW, updatedAt = NOW,
            ).let { it.copy(id = db.employeeDao().insert(it)) }
            val profile = BusinessProfileEntity(
                name = "Studio Test", brandColor = -5749922, autoLockMinutes = 7, updatedAt = NOW, appearanceId = "dark",
            ).also { db.businessProfileDao().upsert(it) }
            val personAvatar = photos.importCapture(solid(Color.GREEN, 30, 50), 0)
            val person = PersonEntity(
                firstName = "Lucía", lastName = "Gómez", gender = "FEMALE", birthDate = 7_000, idType = "CC",
                idNumber = ID_NUMBER, phone = "300 000 0000", bloodType = "O+", allergies = listOf("Látex"),
                emergencyName = null, emergencyPhone = null, createdAt = NOW, updatedAt = NOW,
                createdBy = employee.id, updatedBy = employee.id, photoFile = personAvatar.fileName,
                pinnedRemark = "Prefers mornings",
            ).let { it.copy(id = db.personDao().insert(it)) }
            val service = ServiceEntity(
                name = "Peeling", position = 0, createdAt = NOW, updatedAt = NOW, createdBy = employee.id, updatedBy = employee.id,
            ).let { it.copy(id = db.serviceDao().insert(it)) }
            val serviceSession = SessionEntity(
                personId = person.id, occurredAt = NOW, observations = OBSERVATIONS, followUpOn = 20_500, status = "FINAL",
                createdAt = NOW, updatedAt = NOW, createdBy = employee.id, updatedBy = employee.id,
            ).let { it.copy(id = db.sessionDao().insert(it)) }
            db.sessionDao().insertServices(
                listOf(
                    SessionServiceEntity(sessionId = serviceSession.id, serviceId = service.id, customName = null, position = 0),
                    SessionServiceEntity(sessionId = serviceSession.id, serviceId = null, customName = "Masaje", position = 1),
                ),
            )
            val shot = photos.importCapture(solid(Color.BLUE, 64, 48), 0)
            val photo = PhotoEntity(
                sessionId = serviceSession.id, personId = person.id, fileName = shot.fileName, takenAt = shot.takenAt,
                width = shot.width, height = shot.height, takenBy = employee.id, stage = "BEFORE",
                createdAt = NOW, updatedAt = NOW, createdBy = employee.id, updatedBy = employee.id,
            ).let { it.copy(id = db.sessionDao().insertPhoto(it)) }
            return Seeded(profile, employee, person, service, serviceSession, photo)
        }

        /** A record that only this device has, which a restore must replace. */
        suspend fun seedUnrelatedPerson(): PersonEntity = PersonEntity(
            firstName = "Already", lastName = "Here", gender = "OTHER", birthDate = 9_000, idType = null,
            idNumber = "0", phone = null, bloodType = null, allergies = emptyList(), emergencyName = null,
            emergencyPhone = null, createdAt = NOW, updatedAt = NOW, createdBy = null, updatedBy = null,
        ).let { it.copy(id = db.personDao().insert(it)) }
    }

    private class Seeded(
        val profile: BusinessProfileEntity,
        val employee: EmployeeEntity,
        val person: PersonEntity,
        val service: ServiceEntity,
        val serviceSession: SessionEntity,
        val photo: PhotoEntity,
    )

    private companion object {
        val PASSWORD = "folia-test-password".toCharArray()
        const val NOW = 1_764_000_000_000L
        const val ID_NUMBER = "TEST-ID-48151623"
        const val OBSERVATIONS = "Observations that must never appear in clear"

        fun solid(color: Int, width: Int, height: Int): Bitmap =
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

        suspend fun PhotoStore.assertImage(fileName: String, color: Int, width: Int, height: Int) {
            val image = assertNotNullAnd(load(fileName, PHOTO_MAX_EDGE), "photo $fileName decrypts")
            assertEquals(width, image.width)
            assertEquals(height, image.height)
            val pixel = image.getPixel(width / 2, height / 2)
            val channels = listOf<(Int) -> Int>({ Color.red(it) }, { Color.green(it) }, { Color.blue(it) })
            val close = channels.all { channel -> abs(channel(pixel) - channel(color)) <= 12 }
            assertTrue("photo $fileName keeps its colors (JPEG)", close)
        }

        fun <T : Any> assertNotNullAnd(value: T?, message: String): T {
            assertNotNull(message, value)
            return value!!
        }

        /** True if [file] opens and reads as a database with [key]. */
        fun opensWith(file: File, key: ByteArray): Boolean = runCatching {
            SQLiteDatabase.openDatabase(file.path, key, null, SQLiteDatabase.OPEN_READONLY, null, null).use { d ->
                d.rawQuery("SELECT COUNT(*) FROM sqlite_master", null).use { it.moveToFirst() }
            }
        }.getOrDefault(false)
    }
}
