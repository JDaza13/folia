package app.folia.data.backup

import android.graphics.Color
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.folia.core.backup.BackupManifest
import app.folia.data.db.ActivityLogEntity
import app.folia.data.db.BusinessProfileEntity
import app.folia.data.db.CustomFieldEntity
import app.folia.data.db.EmployeeEntity
import app.folia.data.db.FoliaDatabase
import app.folia.data.db.PersonEntity
import app.folia.data.db.PersonFieldValueEntity
import app.folia.data.db.PhotoEntity
import app.folia.data.db.ServiceEntity
import app.folia.data.db.SessionEntity
import app.folia.data.db.SessionServiceEntity
import app.folia.data.db.SessionServiceRow
import app.folia.testing.TestDevice
import app.folia.testing.assertImage
import app.folia.testing.solidJpeg
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Promise 2 of docs/COMMITS.md on the format axis: restores `.folia` files that the app's real
 * export wrote, committed byte for byte in `androidTest/assets/backups/` ("golden files").
 * [OlderSchemaRestoreTest] builds its files with today's format code, so it can't notice a format
 * change that makes existing files unreadable; these files can.
 *
 * Golden files hold test data only: the rows and photos [seedGoldenData] writes, sealed with
 * [PASSWORD]. Never put real, demo or client-like data there.
 *
 * **The rule:** keep a golden file for the current schema and format, and never delete or
 * regenerate an old one. A schema or format bump makes [goldenFiles_coverTheCurrentVersionAndAreAllTested]
 * fail until the bump's PR adds the file for its new version (and the unit test
 * `GoldenBackupFileTest`, so CI catches it too), so the outgoing version's file is always there
 * before a bump lands. Each golden file gets its own test below, which checks what
 * the current app must show after restoring it (migrated values, if the schema has moved on).
 * If the generator's rows change, keep the older tests' expected values as they were.
 *
 * **Making one** (the app's real export, on a sandboxed device; the app's own data isn't touched):
 * ```
 * ANDROID_SERIAL=emulator-5554 ./gradlew connectedDebugAndroidTest \
 *   -Pandroid.testInstrumentationRunnerArguments.class=app.folia.data.backup.GoldenBackupTest#writeGoldenBackup \
 *   -Pandroid.testInstrumentationRunnerArguments.writeGoldenBackup=true
 * adb pull /sdcard/Android/data/app.folia/files/golden/schemaN-formatM.folia app/src/androidTest/assets/backups/
 * adb shell rm -r /sdcard/Android/data/app.folia/files/golden
 * ```
 * (In Git Bash, set `MSYS_NO_PATHCONV=1` first.) The file is named after the current schema and
 * format versions; logcat tag `FoliaGolden` prints its path.
 */
@RunWith(AndroidJUnit4::class)
class GoldenBackupTest {

    private val devices = mutableListOf<TestDevice>()

    @After
    fun tearDown() {
        devices.forEach(TestDevice::destroy)
    }

    @Test
    fun goldenFiles_coverTheCurrentVersionAndAreAllTested() {
        val files = testAssets().list(ASSET_DIR).orEmpty().filter { it.endsWith(".folia") }.toSet()
        assertEquals("every golden file has a test in this class", TESTED_GOLDEN_FILES, files)
        assertTrue(
            "make a golden file for the current schema and format with writeGoldenBackup (see the KDoc)",
            goldenName(FoliaDatabase.VERSION, BackupManifest.FORMAT_VERSION) in files,
        )
    }

    /** The first real backup shape: schema 6, format 1. Made with the export at commit 7930e40. */
    @Test
    fun schema6Format1_restoresEveryRecordAndPhoto() = runBlocking<Unit> {
        val name = goldenName(schema = 6, format = 1)
        val target = newDevice()

        val manifest = openGolden(name).use { target.backups().inspect(it) }
        assertEquals(BackupManifest.FORMAT, manifest.format)
        assertEquals(1, manifest.formatVersion)
        assertEquals(6, manifest.schemaVersion)
        assertEquals("0.1.0", manifest.appVersion)
        assertEquals(3, manifest.photoCount)
        assertEquals("PBKDF2WithHmacSHA256", manifest.kdf.algorithm)
        assertEquals("the export's own default, not a test value", 600_000, manifest.kdf.iterations)

        val restored = openGolden(name).use { target.backups().restore(it, PASSWORD.copyOf()) }
        assertEquals(manifest.createdAt, restored.createdAt)
        assertEquals(6, restored.schemaVersion)
        assertEquals(3, restored.photoCount)

        target.restart()
        assertEquals(FoliaDatabase.VERSION, target.db.openHelper.readableDatabase.version)
        assertGoldenData(target)
    }

    /**
     * Not a test: writes the golden file for the current schema and format with the real export.
     * Runs only when asked (see the class KDoc); otherwise it is skipped.
     */
    @Test
    fun writeGoldenBackup() = runBlocking<Unit> {
        assumeTrue(
            "Only on request: -Pandroid.testInstrumentationRunnerArguments.$WRITE_ARGUMENT=true",
            InstrumentationRegistry.getArguments().getString(WRITE_ARGUMENT) == "true",
        )
        val source = newDevice()
        source.seedGoldenData()
        val dir = checkNotNull(appContext().getExternalFilesDir(OUTPUT_DIR)) { "No external files dir" }
        val file = File(dir, goldenName(FoliaDatabase.VERSION, BackupManifest.FORMAT_VERSION))
        val summary = file.outputStream().use { source.backups().export(it, PASSWORD.copyOf()) }
        Log.i(TAG, "Wrote ${file.path} (schema ${summary.schemaVersion}, ${summary.photoCount} photos, ${file.length()} bytes)")
    }

    // ---- the generator's data, and what restoring it must show ---------------------------

    /** Test data only. Ids, times and photo names are fixed, so a restore can be checked exactly. */
    private suspend fun TestDevice.seedGoldenData() {
        db.employeeDao().insert(EMPLOYEE)
        db.businessProfileDao().upsert(PROFILE)
        db.personDao().insert(PERSON)
        db.personDao().insert(REMOVED_PERSON)
        db.openHelper.writableDatabase.apply {
            // No DAO writes custom fields yet (storage only until the editor exists).
            execSQL(
                "INSERT INTO custom_fields (id, label, type, options, position, active, created_at, updated_at, created_by, updated_by) " +
                    "VALUES (?, ?, ?, ?, ?, 1, ?, ?, ?, ?)",
                arrayOf<Any?>(FIELD.id, FIELD.label, FIELD.type, FIELD.options, FIELD.position, CREATED, UPDATED, EMPLOYEE_ID, EMPLOYEE_ID),
            )
            execSQL(
                "INSERT INTO person_field_values (person_id, field_id, value, created_at, updated_at, created_by, updated_by) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>(FIELD_VALUE.personId, FIELD_VALUE.fieldId, FIELD_VALUE.value, CREATED, UPDATED, EMPLOYEE_ID, EMPLOYEE_ID),
            )
        }
        SERVICES.forEach { db.serviceDao().insert(it) }
        db.sessionDao().insert(SESSION)
        db.sessionDao().insert(DRAFT)
        db.sessionDao().insertServices(
            listOf(
                SessionServiceEntity(sessionId = SESSION_ID, serviceId = SERVICE_ID, customName = null, position = 0),
                SessionServiceEntity(sessionId = SESSION_ID, serviceId = null, customName = "Masaje", position = 1),
            ),
        )
        db.sessionDao().insertPhoto(PHOTO)
        HISTORY.forEach { db.activityLogDao().insert(it) }
        // Fixed names instead of importCapture's random ones; same JPEG and encryption.
        val photoDir = File(context.filesDir, "photos").apply { mkdirs() }
        for ((name, p) in PHOTOS) photos.encryptInto(photoDir, name, solidJpeg(p.color, p.width, p.height).inputStream())
    }

    private suspend fun assertGoldenData(device: TestDevice) {
        val db = device.db
        assertEquals(listOf(EMPLOYEE), db.employeeDao().observeAll().first())
        assertEquals(PROFILE, db.businessProfileDao().observe().first())
        assertEquals(listOf(PERSON), db.personDao().observeActive().first())
        assertEquals("a soft-deleted person stays restorable", REMOVED_PERSON, db.personDao().get(REMOVED_PERSON.id))
        assertEquals(listOf(FIELD), db.customFieldDao().observeActive().first())
        assertEquals(listOf(FIELD_VALUE), db.customFieldDao().observeValues(PERSON.id).first())
        assertEquals(SERVICES, db.serviceDao().all())
        assertEquals(SESSION, db.sessionDao().get(SESSION_ID))
        assertEquals("the author's draft", DRAFT, db.sessionDao().get(DRAFT.id))
        assertEquals(
            listOf(SessionServiceRow(SESSION_ID, SERVICE_ID, "Peeling", 0), SessionServiceRow(SESSION_ID, null, "Masaje", 1)),
            db.sessionDao().servicesOf(SESSION_ID),
        )
        assertEquals(listOf(PHOTO), db.sessionDao().photosOf(SESSION_ID))
        val (imports, history) = db.activityLogDao().observeRecent(50).first().partition { it.action == "IMPORT" }
        assertEquals("the restore is recorded in the restored history", listOf("backup"), imports.map { it.entityType })
        assertEquals("the export's own entry comes after its snapshot, so it isn't in the file", HISTORY, history.sortedBy { it.id })

        assertEquals(PHOTOS.keys, device.photos.storedFiles().map { it.name }.toSet())
        for ((name, p) in PHOTOS) device.photos.assertImage(name, p.color, p.width, p.height)
    }

    // ---- helpers ---------------------------------------------------------------------------

    private fun newDevice(): TestDevice = TestDevice().also { devices += it }

    private fun openGolden(name: String) = testAssets().open("$ASSET_DIR/$name")

    private class Swatch(val color: Int, val width: Int, val height: Int)

    private companion object {
        /** The golden files the tests above restore; keep in step with the assets folder. */
        val TESTED_GOLDEN_FILES = setOf("schema6-format1.folia")

        const val ASSET_DIR = "backups"
        const val OUTPUT_DIR = "golden"
        const val WRITE_ARGUMENT = "writeGoldenBackup"
        const val TAG = "FoliaGolden"

        /** A test password, published with the files on purpose: they hold test data only. */
        val PASSWORD = "folia-golden-test".toCharArray()

        fun goldenName(schema: Int, format: Int) = "schema$schema-format$format.folia"

        fun testAssets() = InstrumentationRegistry.getInstrumentation().context.assets
        fun appContext() = InstrumentationRegistry.getInstrumentation().targetContext

        const val CREATED = 1_764_000_000_000L
        const val UPDATED = CREATED + 60_000
        const val OCCURRED = CREATED + 3_600_000
        const val EMPLOYEE_ID = 1L
        const val SERVICE_ID = 30L
        const val SESSION_ID = 100L

        // Photo store file names (random UUIDs in the app).
        const val EMPLOYEE_AVATAR = "6a1f3c2e-0000-4000-8000-00000000a001.enc"
        const val PERSON_AVATAR = "6a1f3c2e-0000-4000-8000-00000000a002.enc"
        const val SESSION_PHOTO = "6a1f3c2e-0000-4000-8000-00000000a003.enc"
        val PHOTOS = mapOf(
            EMPLOYEE_AVATAR to Swatch(Color.RED, 40, 40),
            PERSON_AVATAR to Swatch(Color.GREEN, 30, 50),
            SESSION_PHOTO to Swatch(Color.BLUE, 64, 48),
        )

        val EMPLOYEE = EmployeeEntity(
            id = EMPLOYEE_ID, name = "Ana Test", role = "Staff", colorIndex = 2, photoFile = EMPLOYEE_AVATAR,
            createdAt = CREATED, updatedAt = UPDATED,
        )
        val PROFILE = BusinessProfileEntity(
            name = "Studio Test", brandColor = -5749922, autoLockMinutes = 7, updatedAt = UPDATED, appearanceId = "dark",
        )
        val PERSON = PersonEntity(
            id = 10, firstName = "Lucía", lastName = "Gómez", gender = "FEMALE", birthDate = 7_000, idType = "CC",
            idNumber = "TEST-ID-48151623", phone = "300 000 0000", bloodType = "O+", allergies = listOf("Látex", "Ibuprofeno"),
            emergencyName = "Mario Gómez", emergencyPhone = "310 000 0000", createdAt = CREATED, updatedAt = UPDATED,
            createdBy = EMPLOYEE_ID, updatedBy = EMPLOYEE_ID, photoFile = PERSON_AVATAR, pinnedRemark = "Prefers mornings",
        )
        val REMOVED_PERSON = PersonEntity(
            id = 11, firstName = "Removed", lastName = "Test", gender = "OTHER", birthDate = 9_000, idType = null,
            idNumber = "TEST-ID-0", phone = null, bloodType = null, allergies = emptyList(), emergencyName = null,
            emergencyPhone = null, createdAt = CREATED, updatedAt = UPDATED, createdBy = EMPLOYEE_ID, updatedBy = EMPLOYEE_ID,
            deletedAt = OCCURRED,
        )
        val FIELD = CustomFieldEntity(
            id = 20, label = "Skin type", type = "CHOICE", options = "[\"Dry\",\"Oily\"]", position = 0,
            createdAt = CREATED, updatedAt = UPDATED, createdBy = EMPLOYEE_ID, updatedBy = EMPLOYEE_ID,
        )
        val FIELD_VALUE = PersonFieldValueEntity(10, 20, "Dry", CREATED, UPDATED, EMPLOYEE_ID, EMPLOYEE_ID)
        val SERVICES = listOf(
            ServiceEntity(SERVICE_ID, "Peeling", 0, true, CREATED, UPDATED, EMPLOYEE_ID, EMPLOYEE_ID),
            ServiceEntity(31, "Retired service", 1, false, CREATED, UPDATED, EMPLOYEE_ID, EMPLOYEE_ID),
        )
        val SESSION = SessionEntity(
            id = SESSION_ID, personId = 10, occurredAt = OCCURRED, observations = "First visit, observations typed by staff",
            followUpOn = 20_500, status = "FINAL", createdAt = CREATED, updatedAt = UPDATED,
            createdBy = EMPLOYEE_ID, updatedBy = EMPLOYEE_ID,
        )
        val DRAFT = SessionEntity(
            id = 101, personId = 10, occurredAt = OCCURRED + 86_400_000, observations = "Unfinished", status = "DRAFT",
            createdAt = UPDATED, updatedAt = UPDATED, createdBy = EMPLOYEE_ID, updatedBy = EMPLOYEE_ID,
        )
        val PHOTO = PhotoEntity(
            id = 500, sessionId = SESSION_ID, personId = 10, fileName = SESSION_PHOTO, takenAt = OCCURRED, width = 64, height = 48,
            takenBy = EMPLOYEE_ID, stage = "BEFORE", createdAt = CREATED, updatedAt = UPDATED,
            createdBy = EMPLOYEE_ID, updatedBy = EMPLOYEE_ID,
        )
        val HISTORY = listOf(
            ActivityLogEntity(1, CREATED, EMPLOYEE_ID, "CREATE", "person", 10),
            ActivityLogEntity(2, OCCURRED, EMPLOYEE_ID, "CREATE", "session", SESSION_ID),
        )
    }
}
