package app.folia.data.db

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Every schema step on a real SQLCipher database, validated against the exported schemas in
 * app/schemas (Room checks tables, columns, indices and foreign keys after each migration).
 * The test databases have their own names, so the app's folia.db is never touched.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        FoliaDatabase::class.java,
        emptyList(),
        SupportOpenHelperFactory(TEST_KEY),
    )

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @After
    fun deleteTestDatabases() {
        (listOf(TEST_DB) + (1 until FoliaDatabase.VERSION).map(::upgradeDbName)).forEach { context.deleteDatabase(it) }
    }

    @Test
    fun everyOldVersionUpgradesToTheCurrentSchema() {
        for (version in 1 until FoliaDatabase.VERSION) {
            val name = upgradeDbName(version)
            helper.createDatabase(name, version).close()
            helper.runMigrationsAndValidate(name, FoliaDatabase.VERSION, true, *FoliaDatabase.MIGRATIONS).close()
        }
    }

    @Test
    fun migrate3To4_turnsNotesIntoSessions() {
        helper.createDatabase(TEST_DB, 3).use { db ->
            db.insertEmployeeV3(id = 1, name = "Ana")
            db.insertPersonV3(id = 10, firstName = "Lucía")
            // A saved note with a title, and a draft without one.
            db.insertNoteV3(id = 100, personId = 10, title = "  Peeling ", body = "First visit", status = "FINAL", createdBy = 1)
            db.insertNoteV3(id = 101, personId = 10, title = "   ", body = "Unfinished", status = "DRAFT", createdBy = 1)
            db.execSQL(
                "INSERT INTO photos (id, note_id, person_id, file_name, taken_at, width, height, taken_by, created_at, " +
                    "updated_at, created_by, updated_by) VALUES (500, 100, 10, 'abc.enc', 7, 640, 480, 1, 7, 7, 1, 1)",
            )
            db.execSQL(
                "INSERT INTO activity_log (timestamp, employee_id, action, entity_type, entity_id, details) " +
                    "VALUES (1, 1, 'CREATE', 'note', 100, NULL), (2, 1, 'CREATE', 'person', 10, NULL)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 4, true, MIGRATION_3_4).use { db ->
            db.query("SELECT id, person_id, occurred_at, observations, follow_up_on, status, created_by FROM sessions ORDER BY id").use {
                assertEquals(2, it.count)
                it.moveToFirst()
                assertEquals(100L, it.getLong(0))
                assertEquals(10L, it.getLong(1))
                assertEquals(1_000L, it.getLong(2))
                assertEquals("First visit", it.getString(3))
                assertTrue(it.isNull(4))
                assertEquals("FINAL", it.getString(5))
                assertEquals(1L, it.getLong(6))
                it.moveToNext()
                assertEquals(101L, it.getLong(0))
                assertEquals("Unfinished", it.getString(3))
                assertEquals("DRAFT", it.getString(5))
            }
            // Only the non-blank title becomes a (one-off) service, trimmed.
            db.query("SELECT session_id, service_id, custom_name, position FROM session_services").use {
                assertEquals(1, it.count)
                it.moveToFirst()
                assertEquals(100L, it.getLong(0))
                assertTrue(it.isNull(1))
                assertEquals("Peeling", it.getString(2))
                assertEquals(0, it.getInt(3))
            }
            db.query("SELECT COUNT(*) FROM services").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
            db.query("SELECT id, session_id, file_name, stage, width FROM photos").use {
                assertEquals(1, it.count)
                it.moveToFirst()
                assertEquals(500L, it.getLong(0))
                assertEquals(100L, it.getLong(1))
                assertEquals("abc.enc", it.getString(2))
                assertEquals("NONE", it.getString(3))
                assertEquals(640, it.getInt(4))
            }
            db.query("SELECT pinned_remark FROM people WHERE id = 10").use { it.moveToFirst(); assertTrue(it.isNull(0)) }
            db.query("SELECT entity_type FROM activity_log ORDER BY timestamp").use {
                it.moveToFirst(); assertEquals("session", it.getString(0))
                it.moveToNext(); assertEquals("person", it.getString(0))
            }
        }
    }

    @Test
    fun migrate5To6_mapsEachThemePresetToItsMainColor() {
        val presets = listOf("teal", "rose", "slate", "forest", "retired-preset")
        helper.createDatabase(TEST_DB, 5).use { db ->
            // business_profile is a single row in the app; the SQL allows several, which lets
            // one migration run check every preset.
            presets.forEachIndexed { i, theme ->
                db.execSQL(
                    "INSERT INTO business_profile (id, name, theme_id, terminology_id, auto_lock_minutes, updated_at, appearance_id) " +
                        "VALUES (?, ?, ?, 'clients', ?, 9, ?)",
                    arrayOf<Any?>(i + 1, "Business $i", theme, i + 2, if (i % 2 == 0) "dark" else "light"),
                )
            }
        }

        helper.runMigrationsAndValidate(TEST_DB, 6, true, MIGRATION_5_6).use { db ->
            db.query("SELECT id, name, brand_color, auto_lock_minutes, updated_at, appearance_id FROM business_profile ORDER BY id").use {
                val expected = listOf(TEAL, ROSE, SLATE, FOREST, TEAL)
                assertEquals(presets.size, it.count)
                expected.forEachIndexed { i, color ->
                    it.moveToPosition(i)
                    assertEquals(i + 1, it.getInt(0))
                    assertEquals("Business $i", it.getString(1))
                    assertEquals("${presets[i]} maps to its main color", color, it.getInt(2))
                    assertEquals(i + 2, it.getInt(3))
                    assertEquals(9L, it.getLong(4))
                    assertEquals(if (i % 2 == 0) "dark" else "light", it.getString(5))
                }
            }
        }
    }

    @Test
    fun aVersion1DatabaseOpensWithRoomAfterTheFullChain() {
        helper.createDatabase(TEST_DB, 1).use { db ->
            db.execSQL(
                "INSERT INTO employees (id, name, role, color_index, active, access_level, pin_hash, created_at, updated_at) " +
                    "VALUES (1, 'Ana', 'Staff', 3, 1, 'STANDARD', NULL, 5, 6)",
            )
            db.execSQL(
                "INSERT INTO business_profile (id, name, theme_id, terminology_id, auto_lock_minutes, updated_at) " +
                    "VALUES (1, 'Studio', 'slate', 'clients', 10, 4)",
            )
        }
        helper.runMigrationsAndValidate(TEST_DB, FoliaDatabase.VERSION, true, *FoliaDatabase.MIGRATIONS).close()

        // The same builder setup as the app: a migrated file must match Room's identity hash.
        val room = Room.databaseBuilder(context, FoliaDatabase::class.java, TEST_DB)
            .openHelperFactory(SupportOpenHelperFactory(TEST_KEY))
            .addMigrations(*FoliaDatabase.MIGRATIONS)
            .build()
        try {
            runBlocking {
                val employee = room.employeeDao().get(1)!!
                assertEquals("Ana", employee.name)
                assertEquals(3, employee.colorIndex)
                assertTrue(employee.active)
                assertNull(employee.photoFile)
                val profile = room.businessProfileDao().observe().first()!!
                assertEquals("Studio", profile.name)
                assertEquals(SLATE, profile.brandColor)
                assertEquals(10, profile.autoLockMinutes)
                assertEquals("system", profile.appearanceId)
                assertFalse(room.serviceDao().all().any())
            }
        } finally {
            room.close()
        }
    }

    private fun upgradeDbName(fromVersion: Int) = "migration-from-$fromVersion.db"

    private fun SupportSQLiteDatabase.insertEmployeeV3(id: Long, name: String) = execSQL(
        "INSERT INTO employees (id, name, role, color_index, active, access_level, pin_hash, photo_file, created_at, updated_at) " +
            "VALUES (?, ?, 'Staff', 0, 1, 'STANDARD', NULL, NULL, 1, 1)",
        arrayOf<Any?>(id, name),
    )

    private fun SupportSQLiteDatabase.insertPersonV3(id: Long, firstName: String) = execSQL(
        "INSERT INTO people (id, first_name, last_name, gender, birth_date, id_type, id_number, phone, blood_type, " +
            "allergies, emergency_name, emergency_phone, created_at, updated_at, created_by, updated_by, deleted_at, photo_file) " +
            "VALUES (?, ?, 'Test', 'FEMALE', 7000, 'CC', '123', NULL, NULL, '[]', NULL, NULL, 1, 1, 1, 1, NULL, NULL)",
        arrayOf<Any?>(id, firstName),
    )

    private fun SupportSQLiteDatabase.insertNoteV3(
        id: Long, personId: Long, title: String, body: String, status: String, createdBy: Long,
    ) = execSQL(
        "INSERT INTO notes (id, person_id, occurred_at, title, body, status, created_at, updated_at, created_by, updated_by, deleted_at) " +
            "VALUES (?, ?, ?, ?, ?, ?, 2, 3, ?, ?, NULL)",
        arrayOf<Any?>(id, personId, id * 10, title, body, status, createdBy, createdBy),
    )

    private companion object {
        init {
            System.loadLibrary("sqlcipher")
        }

        const val TEST_DB = "migration-test.db"

        /** A fixed key: these databases hold test rows only. */
        val TEST_KEY = ByteArray(32) { it.toByte() }

        // Main colors the old presets map to (signed ARGB), as in MIGRATION_5_6.
        const val TEAL = -15763858
        const val ROSE = -5749922
        const val SLATE = -13418155
        const val FOREST = -12620998
    }
}
