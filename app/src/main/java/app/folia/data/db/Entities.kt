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
)

/**
 * One entry of a person's history. [createdBy] is the author. A DRAFT is only visible to its
 * author (an unfinished note kept when the app locked).
 */
@Entity(
    tableName = "notes",
    foreignKeys = [
        ForeignKey(
            entity = PersonEntity::class, parentColumns = ["id"], childColumns = ["person_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["person_id", "occurred_at"]), Index("created_by")],
)
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "person_id") val personId: Long,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    val title: String,
    val body: String,
    /** [app.folia.core.model.NoteStatus] name. */
    val status: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "created_by") val createdBy: Long?,
    @ColumnInfo(name = "updated_by") val updatedBy: Long?,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
)

/** A photo on a note; the image is an encrypted file in filesDir/photos. */
@Entity(
    tableName = "photos",
    foreignKeys = [
        ForeignKey(
            entity = NoteEntity::class, parentColumns = ["id"], childColumns = ["note_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("note_id"), Index(value = ["person_id", "taken_at"])],
)
data class PhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "note_id") val noteId: Long,
    @ColumnInfo(name = "person_id") val personId: Long,
    @ColumnInfo(name = "file_name") val fileName: String,
    @ColumnInfo(name = "taken_at") val takenAt: Long,
    val width: Int,
    val height: Int,
    @ColumnInfo(name = "taken_by") val takenBy: Long?,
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
