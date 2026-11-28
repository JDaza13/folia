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
