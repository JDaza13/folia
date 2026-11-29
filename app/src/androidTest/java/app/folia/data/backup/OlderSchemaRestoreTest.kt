package app.folia.data.backup

import android.graphics.Color
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import app.folia.core.backup.BackupCrypto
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
import app.folia.data.db.SessionServiceRow
import app.folia.testing.BackupFiles
import app.folia.testing.TestDevice
import app.folia.testing.assertImage
import app.folia.testing.solidJpeg
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Promise 2 of docs/COMMITS.md: a newer app restores any backup an older app made.
 *
 * For every older Room schema version, this builds the database an app at that version had (from
 * the exported schema in app/schemas, as [app.folia.data.db.MigrationTest] does), fills it with
 * rows that version could hold, packs it into a `.folia` file stamped with that schema version,
 * restores it on a fresh [TestDevice] and opens the app's database, which migrates it. Every
 * record and photo must come through.
 *
 * Real backups start at [FIRST_BACKUP_SCHEMA]: `.folia` export arrived then, so no app at an
 * earlier schema made one. Those earlier cases are synthetic, kept because they cost little and
 * run every migration through a restore.
 *
 * A schema bump adds a case here by itself, which fails until [seed] and [assertRestored] learn
 * the version that just became old.
 *
 * Only the schema axis is pinned: the file is built with today's format code, so a format change
 * that makes existing files unreadable would still pass here. [GoldenBackupTest] covers that axis
 * with files a real export wrote.
 */
@RunWith(Parameterized::class)
class OlderSchemaRestoreTest(private val version: Int) {

    /** The backup's own database key: an export encrypts the database inside for a random one. */
    private val backupDatabaseKey = BackupCrypto.randomBytes(32)

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        FoliaDatabase::class.java,
        emptyList(),
        SupportOpenHelperFactory(backupDatabaseKey.copyOf()),
    )

    private val appContext get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** Built outside any sandbox (MigrationTestHelper only knows the app's context), so it has its own name. */
    private val oldDatabaseName get() = "old-backup-from-$version.db"

    private var device: TestDevice? = null

    @After
    fun tearDown() {
        device?.destroy()
        appContext.deleteDatabase(oldDatabaseName)
    }

    @Test
    fun restoresEveryRecordAndPhoto() = runBlocking<Unit> {
        check(version <= LAST_SEEDED_VERSION) { "Teach this test to seed a version-$version database: see seed()" }
        val backup = BackupFiles.write(
            PASSWORD.copyOf(), schemaVersion = version, database = oldDatabase(), databaseKey = backupDatabaseKey,
            photos = if (version >= 3) PHOTOS.mapValues { (_, p) -> solidJpeg(p.color, p.width, p.height) } else emptyMap(),
            appVersion = if (version >= FIRST_BACKUP_SCHEMA) "schema $version" else "synthetic: no app exported at schema $version",
        )

        val target = TestDevice().also { device = it }
        assertEquals(version, target.backups().inspect(ByteArrayInputStream(backup)).schemaVersion)
        val restored = target.backups().restore(ByteArrayInputStream(backup), PASSWORD.copyOf())
        assertEquals(version, restored.schemaVersion)

        target.restart() // Room opens the restored file and migrates it to the current schema
        assertEquals(FoliaDatabase.VERSION, target.db.openHelper.readableDatabase.version)
        assertRestored(target)
    }

    /** The database file an app at [version] had, encrypted with the backup's database key. */
    private fun oldDatabase(): ByteArray {
        helper.createDatabase(oldDatabaseName, version).use { it.seed() }
        val file = appContext.getDatabasePath(oldDatabaseName)
        check(!File(file.path + "-wal").exists()) { "The old database left a WAL file: its main file is incomplete" }
        return file.readBytes().also { appContext.deleteDatabase(oldDatabaseName) }
    }

    // ---- what an app at each version could have stored ----------------------------------

    private fun SupportSQLiteDatabase.seed() {
        // v1: employees, the business profile, the activity log.
        insert("employees") {
            put("id", EMPLOYEE_ID); put("name", "Ana Test"); put("role", "Staff"); put("color_index", 2); put("active", 1)
            put("access_level", "STANDARD"); put("pin_hash", null); put("created_at", CREATED); put("updated_at", UPDATED)
            put("created_by", null); put("updated_by", null)
            if (version >= 3) put("photo_file", EMPLOYEE_AVATAR)
        }
        insert("business_profile") {
            put("id", 1); put("name", "Studio Test"); put("theme_id", "rose"); put("terminology_id", "clients")
            put("auto_lock_minutes", 7); put("updated_at", UPDATED)
            if (version >= 5) put("appearance_id", "dark")
        }
        insert("activity_log") {
            put("id", 1); put("timestamp", CREATED); put("employee_id", EMPLOYEE_ID); put("action", "CREATE")
            put("entity_type", "employee"); put("entity_id", EMPLOYEE_ID); put("details", null)
        }
        if (version < 2) return

        // v2: people and custom profile fields.
        insert("people") {
            put("id", PERSON_ID); put("first_name", "Lucía"); put("last_name", "Gómez"); put("gender", "FEMALE")
            put("birth_date", 7_000); put("id_type", "CC"); put("id_number", ID_NUMBER); put("phone", "300 000 0000")
            put("blood_type", "O+"); put("allergies", "[\"Látex\"]"); put("emergency_name", "Mario Gómez")
            put("emergency_phone", "310 000 0000"); put("created_at", CREATED); put("updated_at", UPDATED)
            put("created_by", EMPLOYEE_ID); put("updated_by", EMPLOYEE_ID); put("deleted_at", null)
            if (version >= 3) put("photo_file", PERSON_AVATAR)
            if (version >= 4) put("pinned_remark", "Prefers mornings")
        }
        insert("custom_fields") {
            put("id", FIELD_ID); put("label", "Skin type"); put("type", "CHOICE"); put("options", FIELD_OPTIONS)
            put("position", 0); put("active", 1); put("created_at", CREATED); put("updated_at", UPDATED)
            put("created_by", EMPLOYEE_ID); put("updated_by", EMPLOYEE_ID)
        }
        insert("person_field_values") {
            put("person_id", PERSON_ID); put("field_id", FIELD_ID); put("value", "Dry"); put("created_at", CREATED)
            put("updated_at", UPDATED); put("created_by", EMPLOYEE_ID); put("updated_by", EMPLOYEE_ID)
        }
        if (version < 3) return

        // v3: history entries, then called notes, with photos; avatars (above).
        // v4: notes became sessions with a service catalog; photos got a Before/After stage.
        if (version == 3) {
            insert("notes") {
                put("id", SESSION_ID); put("person_id", PERSON_ID); put("occurred_at", OCCURRED); put("title", "  Peeling ")
                put("body", OBSERVATIONS); put("status", "FINAL"); put("created_at", CREATED); put("updated_at", UPDATED)
                put("created_by", EMPLOYEE_ID); put("updated_by", EMPLOYEE_ID); put("deleted_at", null)
            }
        } else {
            insert("services") {
                put("id", SERVICE_ID); put("name", "Peeling"); put("position", 0); put("active", 1)
                put("created_at", CREATED); put("updated_at", UPDATED); put("created_by", EMPLOYEE_ID); put("updated_by", EMPLOYEE_ID)
            }
            insert("sessions") {
                put("id", SESSION_ID); put("person_id", PERSON_ID); put("occurred_at", OCCURRED); put("observations", OBSERVATIONS)
                put("follow_up_on", FOLLOW_UP); put("status", "FINAL"); put("created_at", CREATED); put("updated_at", UPDATED)
                put("created_by", EMPLOYEE_ID); put("updated_by", EMPLOYEE_ID); put("deleted_at", null)
            }
            insert("session_services") {
                put("session_id", SESSION_ID); put("service_id", SERVICE_ID); put("custom_name", null); put("position", 0)
            }
            insert("session_services") {
                put("session_id", SESSION_ID); put("service_id", null); put("custom_name", "Masaje"); put("position", 1)
            }
        }
        val shot = PHOTOS.getValue(SESSION_PHOTO)
        insert("photos") {
            put("id", PHOTO_ID); put(if (version == 3) "note_id" else "session_id", SESSION_ID); put("person_id", PERSON_ID)
            put("file_name", SESSION_PHOTO); put("taken_at", OCCURRED); put("width", shot.width); put("height", shot.height)
            put("taken_by", EMPLOYEE_ID); put("created_at", CREATED); put("updated_at", UPDATED)
            put("created_by", EMPLOYEE_ID); put("updated_by", EMPLOYEE_ID)
            if (version >= 4) put("stage", "BEFORE")
        }
        insert("activity_log") {
            put("id", 2); put("timestamp", OCCURRED); put("employee_id", EMPLOYEE_ID); put("action", "CREATE")
            put("entity_type", if (version == 3) "note" else "session"); put("entity_id", SESSION_ID); put("details", null)
        }
    }

    // ---- what the current app must show after the restore ---------------------------------

    private suspend fun assertRestored(device: TestDevice) {
        val db = device.db
        assertEquals(
            listOf(
                EmployeeEntity(
                    id = EMPLOYEE_ID, name = "Ana Test", role = "Staff", colorIndex = 2, active = true,
                    photoFile = EMPLOYEE_AVATAR.takeIf { version >= 3 }, createdAt = CREATED, updatedAt = UPDATED,
                ),
            ),
            db.employeeDao().observeAll().first(),
        )
        assertEquals(
            "the rose preset became its main color",
            BusinessProfileEntity(
                name = "Studio Test", brandColor = ROSE, autoLockMinutes = 7, updatedAt = UPDATED,
                appearanceId = if (version >= 5) "dark" else "system",
            ),
            db.businessProfileDao().observe().first(),
        )
        val (imports, history) = db.activityLogDao().observeRecent(50).first().partition { it.action == "IMPORT" }
        assertEquals("the restore is recorded in the restored history", listOf("backup"), imports.map { it.entityType })
        assertEquals(
            listOfNotNull(
                ActivityLogEntity(1, CREATED, EMPLOYEE_ID, "CREATE", "employee", EMPLOYEE_ID),
                ActivityLogEntity(2, OCCURRED, EMPLOYEE_ID, "CREATE", "session", SESSION_ID).takeIf { version >= 3 },
            ),
            history.sortedBy { it.id },
        )

        if (version < 2) {
            assertEquals(emptyList<PersonEntity>(), db.personDao().observeActive().first())
            assertEquals(emptyList<File>(), device.photos.storedFiles())
            return
        }
        assertEquals(
            listOf(
                PersonEntity(
                    id = PERSON_ID, firstName = "Lucía", lastName = "Gómez", gender = "FEMALE", birthDate = 7_000,
                    idType = "CC", idNumber = ID_NUMBER, phone = "300 000 0000", bloodType = "O+", allergies = listOf("Látex"),
                    emergencyName = "Mario Gómez", emergencyPhone = "310 000 0000", createdAt = CREATED, updatedAt = UPDATED,
                    createdBy = EMPLOYEE_ID, updatedBy = EMPLOYEE_ID, photoFile = PERSON_AVATAR.takeIf { version >= 3 },
                    pinnedRemark = "Prefers mornings".takeIf { version >= 4 },
                ),
            ),
            db.personDao().observeActive().first(),
        )
        assertEquals(
            listOf(
                CustomFieldEntity(
                    id = FIELD_ID, label = "Skin type", type = "CHOICE", options = FIELD_OPTIONS, position = 0,
                    createdAt = CREATED, updatedAt = UPDATED, createdBy = EMPLOYEE_ID, updatedBy = EMPLOYEE_ID,
                ),
            ),
            db.customFieldDao().observeActive().first(),
        )
        assertEquals(
            listOf(PersonFieldValueEntity(PERSON_ID, FIELD_ID, "Dry", CREATED, UPDATED, EMPLOYEE_ID, EMPLOYEE_ID)),
            db.customFieldDao().observeValues(PERSON_ID).first(),
        )

        if (version < 3) {
            assertEquals(emptyList<Any>(), db.sessionDao().observeCounts().first())
            assertEquals(emptyList<File>(), device.photos.storedFiles())
            return
        }
        assertEquals(
            SessionEntity(
                id = SESSION_ID, personId = PERSON_ID, occurredAt = OCCURRED, observations = OBSERVATIONS,
                followUpOn = FOLLOW_UP.takeIf { version >= 4 }, status = "FINAL", createdAt = CREATED, updatedAt = UPDATED,
                createdBy = EMPLOYEE_ID, updatedBy = EMPLOYEE_ID,
            ),
            db.sessionDao().get(SESSION_ID),
        )
        if (version == 3) {
            assertEquals("a note's title became a one-off service", emptyList<ServiceEntity>(), db.serviceDao().all())
            assertEquals(listOf(SessionServiceRow(SESSION_ID, null, "Peeling", 0)), db.sessionDao().servicesOf(SESSION_ID))
        } else {
            assertEquals(
                listOf(ServiceEntity(SERVICE_ID, "Peeling", 0, true, CREATED, UPDATED, EMPLOYEE_ID, EMPLOYEE_ID)),
                db.serviceDao().all(),
            )
            assertEquals(
                listOf(SessionServiceRow(SESSION_ID, SERVICE_ID, "Peeling", 0), SessionServiceRow(SESSION_ID, null, "Masaje", 1)),
                db.sessionDao().servicesOf(SESSION_ID),
            )
        }
        val shot = PHOTOS.getValue(SESSION_PHOTO)
        assertEquals(
            listOf(
                PhotoEntity(
                    id = PHOTO_ID, sessionId = SESSION_ID, personId = PERSON_ID, fileName = SESSION_PHOTO, takenAt = OCCURRED,
                    width = shot.width, height = shot.height, takenBy = EMPLOYEE_ID, stage = if (version >= 4) "BEFORE" else "NONE",
                    createdAt = CREATED, updatedAt = UPDATED, createdBy = EMPLOYEE_ID, updatedBy = EMPLOYEE_ID,
                ),
            ),
            db.sessionDao().photosOf(SESSION_ID),
        )
        assertEquals(PHOTOS.keys, device.photos.storedFiles().map { it.name }.toSet())
        for ((name, p) in PHOTOS) device.photos.assertImage(name, p.color, p.width, p.height)
    }

    /** Inserts one row with plain SQL: an old schema has no entity classes to go through. */
    private fun SupportSQLiteDatabase.insert(table: String, row: MutableMap<String, Any?>.() -> Unit) {
        val values = buildMap(row)
        execSQL(
            "INSERT INTO `$table` (${values.keys.joinToString { "`$it`" }}) VALUES (${values.keys.joinToString { "?" }})",
            values.values.toTypedArray(),
        )
    }

    private class Swatch(val color: Int, val width: Int, val height: Int)

    companion object {
        init {
            System.loadLibrary("sqlcipher")
        }

        @JvmStatic
        @Parameterized.Parameters(name = "backup from schema {0}")
        fun olderVersions(): List<Int> = (1 until FoliaDatabase.VERSION).toList()

        /** The newest version [seed] knows how to fill. */
        private const val LAST_SEEDED_VERSION = 5

        /** The first schema an app could export a backup at: `.folia` arrived with schema 6. */
        const val FIRST_BACKUP_SCHEMA = 6

        private val PASSWORD = "folia-test-password".toCharArray()
        private const val CREATED = 1_700_000_000_000L
        private const val UPDATED = CREATED + 1_000
        private const val OCCURRED = CREATED + 5_000
        private const val FOLLOW_UP = 20_500L
        private const val ID_NUMBER = "TEST-ID-48151623"
        private const val OBSERVATIONS = "First visit, observations typed by staff"
        private const val FIELD_OPTIONS = "[\"Dry\",\"Oily\"]"

        private const val EMPLOYEE_ID = 1L
        private const val PERSON_ID = 10L
        private const val FIELD_ID = 20L
        private const val SERVICE_ID = 30L
        private const val SESSION_ID = 100L
        private const val PHOTO_ID = 500L

        // Photo store file names (random UUIDs in the app).
        private const val EMPLOYEE_AVATAR = "00000000-0000-4000-8000-000000000001.enc"
        private const val PERSON_AVATAR = "00000000-0000-4000-8000-000000000002.enc"
        private const val SESSION_PHOTO = "00000000-0000-4000-8000-000000000003.enc"
        private val PHOTOS = mapOf(
            EMPLOYEE_AVATAR to Swatch(Color.RED, 40, 40),
            PERSON_AVATAR to Swatch(Color.GREEN, 30, 50),
            SESSION_PHOTO to Swatch(Color.BLUE, 64, 48),
        )

        /** Main color of the old rose preset (signed ARGB), as in MIGRATION_5_6. */
        private const val ROSE = -5749922
    }
}
