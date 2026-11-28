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
        NoteEntity::class,
        PhotoEntity::class,
    ],
    version = 3,
    exportSchema = true,
    autoMigrations = [
        // v2 adds people, custom_fields and person_field_values (new tables only).
        AutoMigration(from = 1, to = 2),
        // v3 adds notes and photos, and an optional avatar photo for employees and people.
        AutoMigration(from = 2, to = 3),
    ],
)
@TypeConverters(Converters::class)
abstract class FoliaDatabase : RoomDatabase() {
    abstract fun employeeDao(): EmployeeDao
    abstract fun businessProfileDao(): BusinessProfileDao
    abstract fun activityLogDao(): ActivityLogDao
    abstract fun personDao(): PersonDao
    abstract fun customFieldDao(): CustomFieldDao
    abstract fun noteDao(): NoteDao

    companion object {
        const val FILE_NAME = "folia.db"
    }
}
