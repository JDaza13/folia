package app.folia.data.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        EmployeeEntity::class,
        BusinessProfileEntity::class,
        ActivityLogEntity::class,
        PersonEntity::class,
        CustomFieldEntity::class,
        PersonFieldValueEntity::class,
        SessionEntity::class,
        ServiceEntity::class,
        SessionServiceEntity::class,
        PhotoEntity::class,
    ],
    version = FoliaDatabase.VERSION,
    exportSchema = true,
    autoMigrations = [
        // v2 adds people, custom_fields and person_field_values (new tables only).
        AutoMigration(from = 1, to = 2),
        // v3 adds history entries (then called notes) and photos, and an optional avatar photo for employees and people.
        AutoMigration(from = 2, to = 3),
        // v4 (sessions + service catalog) is a manual migration: see [MIGRATION_3_4].
        // v5 adds the light/dark appearance to the business profile.
        AutoMigration(from = 4, to = 5),
        // v6 (main color instead of theme presets, no terminology) is manual: [MIGRATION_5_6].
    ],
)
@TypeConverters(Converters::class)
abstract class FoliaDatabase : RoomDatabase() {
    abstract fun employeeDao(): EmployeeDao
    abstract fun businessProfileDao(): BusinessProfileDao
    abstract fun activityLogDao(): ActivityLogDao
    abstract fun personDao(): PersonDao
    abstract fun customFieldDao(): CustomFieldDao
    abstract fun sessionDao(): SessionDao
    abstract fun serviceDao(): ServiceDao

    companion object {
        const val FILE_NAME = "folia.db"
        /** Schema version; bump it (and add a migration) on every change. */
        const val VERSION = 6
        val MIGRATIONS = arrayOf(MIGRATION_3_4, MIGRATION_5_6)
    }
}
