package app.folia.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "employees")
data class EmployeeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val role: String,
    @ColumnInfo(name = "color_index") val colorIndex: Int,
    val active: Boolean = true,
    /** Reserved: role-based permissions. */
    @ColumnInfo(name = "access_level") val accessLevel: String = "STANDARD",
    /** Reserved: salted hash of an optional PIN. Null = no PIN. */
    @ColumnInfo(name = "pin_hash") val pinHash: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "created_by") val createdBy: Long? = null,
    @ColumnInfo(name = "updated_by") val updatedBy: Long? = null,
)

/** Single-row table (id is always [SINGLETON_ID]). */
@Entity(tableName = "business_profile")
data class BusinessProfileEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val name: String = "",
    @ColumnInfo(name = "theme_id") val themeId: String = "teal",
    @ColumnInfo(name = "terminology_id") val terminologyId: String = "patient",
    @ColumnInfo(name = "auto_lock_minutes") val autoLockMinutes: Int = 5,
    @ColumnInfo(name = "updated_at") val updatedAt: Long = 0,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

/**
 * Append-only record of who did what. [employeeId] is null for actions taken from the
 * lock screen (e.g. managing employees before anyone has picked themselves).
 */
@Entity(
    tableName = "activity_log",
    indices = [Index("timestamp"), Index(value = ["entity_type", "entity_id"])],
)
data class ActivityLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    @ColumnInfo(name = "employee_id") val employeeId: Long?,
    val action: String,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "entity_id") val entityId: Long?,
    val details: String? = null,
)
