package app.folia.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface EmployeeDao {
    @Query("SELECT * FROM employees ORDER BY active DESC, name COLLATE NOCASE")
    fun observeAll(): Flow<List<EmployeeEntity>>

    @Query("SELECT * FROM employees WHERE id = :id")
    suspend fun get(id: Long): EmployeeEntity?

    @Insert
    suspend fun insert(employee: EmployeeEntity): Long

    @Update
    suspend fun update(employee: EmployeeEntity)
}

@Dao
interface BusinessProfileDao {
    @Query("SELECT * FROM business_profile WHERE id = ${BusinessProfileEntity.SINGLETON_ID}")
    fun observe(): Flow<BusinessProfileEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: BusinessProfileEntity)
}

@Dao
interface ActivityLogDao {
    @Insert
    suspend fun insert(entry: ActivityLogEntity)

    @Query("SELECT * FROM activity_log ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ActivityLogEntity>>
}

@Dao
interface PersonDao {
    /** Not deleted, most recently updated first. */
    @Query("SELECT * FROM people WHERE deleted_at IS NULL ORDER BY updated_at DESC")
    fun observeActive(): Flow<List<PersonEntity>>

    @Query("SELECT * FROM people WHERE id = :id AND deleted_at IS NULL")
    fun observeActive(id: Long): Flow<PersonEntity?>

    @Query("SELECT * FROM people WHERE id = :id")
    suspend fun get(id: Long): PersonEntity?

    @Query("SELECT id, id_number FROM people WHERE deleted_at IS NULL AND id != :excludeId")
    suspend fun activeIdNumbers(excludeId: Long): List<PersonIdNumber>

    @Insert
    suspend fun insert(person: PersonEntity): Long

    @Update
    suspend fun update(person: PersonEntity)

    @Query("UPDATE people SET deleted_at = :at WHERE id = :id AND deleted_at IS NULL")
    suspend fun markDeleted(id: Long, at: Long): Int

    @Query("UPDATE people SET deleted_at = NULL WHERE id = :id AND deleted_at IS NOT NULL")
    suspend fun restore(id: Long): Int
}

data class PersonIdNumber(
    val id: Long,
    @ColumnInfo(name = "id_number") val idNumber: String,
)

/** Custom profile fields: storage only until the editor UI exists. */
@Dao
interface CustomFieldDao {
    @Query("SELECT * FROM custom_fields WHERE active = 1 ORDER BY position")
    fun observeActive(): Flow<List<CustomFieldEntity>>

    @Query("SELECT * FROM person_field_values WHERE person_id = :personId")
    fun observeValues(personId: Long): Flow<List<PersonFieldValueEntity>>
}

/** Sessions visible to [viewerId]: everyone's saved sessions plus the viewer's own drafts. */
@Dao
interface SessionDao {
    @Query(
        """SELECT * FROM sessions WHERE person_id = :personId AND deleted_at IS NULL
           AND (status = 'FINAL' OR created_by = :viewerId)
           ORDER BY occurred_at DESC, id DESC""",
    )
    fun observeTimeline(personId: Long, viewerId: Long): Flow<List<SessionEntity>>

    /** Services of the visible sessions, catalog names resolved, in picked order. */
    @Query(
        """SELECT ss.session_id, ss.service_id, COALESCE(sv.name, ss.custom_name, '') AS name, ss.position
           FROM session_services ss JOIN sessions s ON s.id = ss.session_id
           LEFT JOIN services sv ON sv.id = ss.service_id
           WHERE s.person_id = :personId AND s.deleted_at IS NULL
           AND (s.status = 'FINAL' OR s.created_by = :viewerId)
           ORDER BY ss.session_id, ss.position""",
    )
    fun observeServices(personId: Long, viewerId: Long): Flow<List<SessionServiceRow>>

    @Query(
        """SELECT p.* FROM photos p JOIN sessions s ON s.id = p.session_id
           WHERE p.person_id = :personId AND s.deleted_at IS NULL
           AND (s.status = 'FINAL' OR s.created_by = :viewerId)
           ORDER BY p.taken_at DESC, p.id DESC""",
    )
    fun observePhotos(personId: Long, viewerId: Long): Flow<List<PhotoEntity>>

    @Query("SELECT person_id AS personId, COUNT(*) AS count FROM sessions WHERE status = 'FINAL' AND deleted_at IS NULL GROUP BY person_id")
    fun observeCounts(): Flow<List<SessionCount>>

    @Query("SELECT * FROM sessions WHERE id = :id AND deleted_at IS NULL")
    suspend fun get(id: Long): SessionEntity?

    @Query("SELECT * FROM sessions WHERE person_id = :personId AND created_by = :authorId AND status = 'DRAFT' AND deleted_at IS NULL ORDER BY updated_at DESC LIMIT 1")
    suspend fun findDraft(personId: Long, authorId: Long): SessionEntity?

    @Query(
        """SELECT ss.session_id, ss.service_id, COALESCE(sv.name, ss.custom_name, '') AS name, ss.position
           FROM session_services ss LEFT JOIN services sv ON sv.id = ss.service_id
           WHERE ss.session_id = :sessionId ORDER BY ss.position""",
    )
    suspend fun servicesOf(sessionId: Long): List<SessionServiceRow>

    @Query("SELECT * FROM photos WHERE session_id = :sessionId ORDER BY taken_at, id")
    suspend fun photosOf(sessionId: Long): List<PhotoEntity>

    @Query("SELECT * FROM photos WHERE id = :id")
    suspend fun photo(id: Long): PhotoEntity?

    @Insert
    suspend fun insert(session: SessionEntity): Long

    @Update
    suspend fun update(session: SessionEntity)

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun hardDelete(id: Long)

    @Query("UPDATE sessions SET deleted_at = :at WHERE id = :id AND deleted_at IS NULL")
    suspend fun markDeleted(id: Long, at: Long): Int

    @Query("DELETE FROM session_services WHERE session_id = :sessionId")
    suspend fun clearServices(sessionId: Long)

    @Insert
    suspend fun insertServices(rows: List<SessionServiceEntity>)

    @Insert
    suspend fun insertPhoto(photo: PhotoEntity): Long

    @Query("UPDATE photos SET stage = :stage, updated_at = :at, updated_by = :by WHERE id = :id")
    suspend fun setPhotoStage(id: Long, stage: String, at: Long, by: Long)

    @Query("DELETE FROM photos WHERE id = :id")
    suspend fun deletePhoto(id: Long)
}

data class SessionCount(val personId: Long, val count: Int)

/** The service catalog: active first in their order, then inactive ones. */
@Dao
interface ServiceDao {
    @Query("SELECT * FROM services ORDER BY active DESC, position, id")
    fun observeAll(): Flow<List<ServiceEntity>>

    @Query("SELECT * FROM services ORDER BY active DESC, position, id")
    suspend fun all(): List<ServiceEntity>

    @Query("SELECT * FROM services WHERE id = :id")
    suspend fun get(id: Long): ServiceEntity?

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM services")
    suspend fun nextPosition(): Int

    @Insert
    suspend fun insert(service: ServiceEntity): Long

    @Update
    suspend fun update(services: List<ServiceEntity>)
}
