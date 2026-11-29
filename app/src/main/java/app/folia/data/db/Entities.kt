package app.folia.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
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
    /** Encrypted avatar file in the photo store, or null for initials. */
    @ColumnInfo(name = "photo_file") val photoFile: String? = null,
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
    /** Main color, ARGB (default: clinic teal #0F766E). */
    @ColumnInfo(name = "brand_color", defaultValue = "-15763858") val brandColor: Int = -15763858,
    @ColumnInfo(name = "auto_lock_minutes") val autoLockMinutes: Int = 5,
    @ColumnInfo(name = "updated_at") val updatedAt: Long = 0,
    /** [app.folia.core.model.Appearance] id. */
    @ColumnInfo(name = "appearance_id", defaultValue = "system") val appearanceId: String = "system",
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

/**
 * Someone the business serves. [birthDate] is an epoch day; age is never stored.
 * Deleting sets [deletedAt] (a soft delete, so it can be undone).
 */
@Entity(
    tableName = "people",
    indices = [Index("deleted_at"), Index("id_number")],
)
data class PersonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "first_name") val firstName: String,
    @ColumnInfo(name = "last_name") val lastName: String,
    /** [app.folia.core.model.Gender] name. */
    val gender: String,
    @ColumnInfo(name = "birth_date") val birthDate: Long,
    @ColumnInfo(name = "id_type") val idType: String?,
    @ColumnInfo(name = "id_number") val idNumber: String,
    val phone: String?,
    @ColumnInfo(name = "blood_type") val bloodType: String?,
    /** JSON list of strings (see [Converters]). */
    val allergies: List<String>,
    @ColumnInfo(name = "emergency_name") val emergencyName: String?,
    @ColumnInfo(name = "emergency_phone") val emergencyPhone: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "created_by") val createdBy: Long?,
    @ColumnInfo(name = "updated_by") val updatedBy: Long?,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    /** Encrypted avatar file in the photo store, or null for initials. */
    @ColumnInfo(name = "photo_file") val photoFile: String? = null,
    @ColumnInfo(name = "pinned_remark") val pinnedRemark: String? = null,
)

/**
 * One entry of a person's history (a "session" in the UI). [createdBy] is the employee who
 * attended. A DRAFT is only visible to its author (an unfinished record kept when the app locked).
 */
@Entity(
    tableName = "sessions",
    foreignKeys = [
        ForeignKey(
            entity = PersonEntity::class, parentColumns = ["id"], childColumns = ["person_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["person_id", "occurred_at"]), Index("created_by")],
)
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "person_id") val personId: Long,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    val observations: String,
    /** Epoch day, or null for no follow-up. */
    @ColumnInfo(name = "follow_up_on") val followUpOn: Long? = null,
    /** [app.folia.core.model.SessionStatus] name. */
    val status: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "created_by") val createdBy: Long?,
    @ColumnInfo(name = "updated_by") val updatedBy: Long?,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
)

/** The business's service catalog. Entries are deactivated, never deleted. */
@Entity(tableName = "services", indices = [Index("position")])
data class ServiceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val position: Int,
    val active: Boolean = true,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "created_by") val createdBy: Long?,
    @ColumnInfo(name = "updated_by") val updatedBy: Long?,
)

/**
 * A service done in a session, in the order picked. Exactly one of [serviceId] (catalog) or
 * [customName] (one-off typed by staff) is set.
 */
@Entity(
    tableName = "session_services",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class, parentColumns = ["id"], childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(entity = ServiceEntity::class, parentColumns = ["id"], childColumns = ["service_id"]),
    ],
    indices = [Index("session_id"), Index("service_id")],
)
data class SessionServiceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "session_id") val sessionId: Long,
    @ColumnInfo(name = "service_id") val serviceId: Long?,
    @ColumnInfo(name = "custom_name") val customName: String?,
    val position: Int,
)

/** A session service with its catalog name resolved (query result). */
data class SessionServiceRow(
    @ColumnInfo(name = "session_id") val sessionId: Long,
    @ColumnInfo(name = "service_id") val serviceId: Long?,
    val name: String,
    val position: Int,
)

/** A photo in a session; the image is an encrypted file in filesDir/photos. */
@Entity(
    tableName = "photos",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class, parentColumns = ["id"], childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("session_id"), Index(value = ["person_id", "taken_at"])],
)
data class PhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "session_id") val sessionId: Long,
    @ColumnInfo(name = "person_id") val personId: Long,
    @ColumnInfo(name = "file_name") val fileName: String,
    @ColumnInfo(name = "taken_at") val takenAt: Long,
    val width: Int,
    val height: Int,
    @ColumnInfo(name = "taken_by") val takenBy: Long?,
    /** [app.folia.core.model.PhotoStage] name. */
    val stage: String = "NONE",
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "created_by") val createdBy: Long?,
    @ColumnInfo(name = "updated_by") val updatedBy: Long?,
)

/**
 * A business-defined profile field (e.g. "Skin type"). Table only for now; the editor UI
 * comes later. [type] is TEXT / NUMBER / DATE / CHOICE / BOOLEAN; [options] is a JSON list
 * for CHOICE.
 */
@Entity(tableName = "custom_fields", indices = [Index("position")])
data class CustomFieldEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val type: String,
    val options: String? = null,
    val position: Int,
    val active: Boolean = true,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "created_by") val createdBy: Long?,
    @ColumnInfo(name = "updated_by") val updatedBy: Long?,
)

/** One person's value for one [CustomFieldEntity], stored as text. */
@Entity(
    tableName = "person_field_values",
    primaryKeys = ["person_id", "field_id"],
    foreignKeys = [
        ForeignKey(
            entity = PersonEntity::class, parentColumns = ["id"], childColumns = ["person_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CustomFieldEntity::class, parentColumns = ["id"], childColumns = ["field_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("field_id")],
)
data class PersonFieldValueEntity(
    @ColumnInfo(name = "person_id") val personId: Long,
    @ColumnInfo(name = "field_id") val fieldId: Long,
    val value: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "created_by") val createdBy: Long?,
    @ColumnInfo(name = "updated_by") val updatedBy: Long?,
)
