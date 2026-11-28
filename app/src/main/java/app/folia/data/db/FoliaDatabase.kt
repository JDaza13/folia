package app.folia.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        EmployeeEntity::class,
        BusinessProfileEntity::class,
        ActivityLogEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class FoliaDatabase : RoomDatabase() {
    abstract fun employeeDao(): EmployeeDao
    abstract fun businessProfileDao(): BusinessProfileDao
    abstract fun activityLogDao(): ActivityLogDao

    companion object {
        const val FILE_NAME = "folia.db"
    }
}
