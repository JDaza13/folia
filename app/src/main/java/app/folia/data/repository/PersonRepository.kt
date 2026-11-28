package app.folia.data.repository

import androidx.room.withTransaction
import app.folia.core.model.Gender
import app.folia.core.model.Person
import app.folia.core.model.PersonDraft
import app.folia.core.model.normalizeIdNumber
import app.folia.core.session.SessionManager
import app.folia.data.db.FoliaDatabase
import app.folia.data.db.PersonDao
import app.folia.data.db.PersonEntity
import app.folia.data.photos.PhotoStore
import app.folia.data.repository.ActivityLogger.Action
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SavePersonResult {
    data class Saved(val id: Long) : SavePersonResult
    /** Another (not deleted) person already has this ID number. */
    data class DuplicateId(val otherPersonId: Long) : SavePersonResult
    /** Nobody is signed in (e.g. the app locked while saving). Nothing was written. */
    data object NoSession : SavePersonResult
    /** The person was deleted or does not exist. */
    data object NotFound : SavePersonResult
}

@Singleton
class PersonRepository @Inject constructor(
    private val db: FoliaDatabase,
    private val dao: PersonDao,
    private val session: SessionManager,
    private val log: ActivityLogger,
    private val photos: PhotoStore,
) {
    /** Everyone not deleted, most recently updated first. */
    fun observeAll(): Flow<List<Person>> = dao.observeActive().map { list -> list.map { it.toModel() } }

    /** Emits null when the person does not exist or was deleted. */
    fun observe(id: Long): Flow<Person?> = dao.observeActive(id).map { it?.toModel() }

    /** Includes deleted people (used to name someone in the undo message). */
    suspend fun get(id: Long): Person? = dao.get(id)?.toModel()

    /**
     * Creates or updates from a validated [draft]. Every write is attributed to the current
     * employee and logged; without a session nothing is written.
     */
    suspend fun save(draft: PersonDraft): SavePersonResult {
        var replacedPhoto: String? = null
        val result = saveInTransaction(draft) { replacedPhoto = it }
        if (result is SavePersonResult.Saved) replacedPhoto?.let { photos.delete(it) }
        return result
    }

    private suspend fun saveInTransaction(draft: PersonDraft, onReplacedPhoto: (String) -> Unit): SavePersonResult = db.withTransaction {
        val actor = session.currentEmployee?.id ?: return@withTransaction SavePersonResult.NoSession
        val clean = draft.trimmed()

        val idKey = normalizeIdNumber(clean.idNumber)
        dao.activeIdNumbers(excludeId = clean.id)
            .firstOrNull { normalizeIdNumber(it.idNumber) == idKey }
            ?.let { return@withTransaction SavePersonResult.DuplicateId(it.id) }

        val now = System.currentTimeMillis()
        if (clean.isNew) {
            val id = dao.insert(clean.toEntity(createdAt = now, createdBy = actor, updatedAt = now, updatedBy = actor))
            log.log(Action.CREATE, ActivityLogger.Entity.PERSON, id)
            SavePersonResult.Saved(id)
        } else {
            val existing = dao.get(clean.id)
            if (existing == null || existing.deletedAt != null) return@withTransaction SavePersonResult.NotFound
            existing.photoFile?.takeIf { it != clean.photoFile }?.let(onReplacedPhoto)
            dao.update(
                clean.toEntity(
                    createdAt = existing.createdAt, createdBy = existing.createdBy,
                    updatedAt = now, updatedBy = actor,
                ),
            )
            log.log(Action.UPDATE, ActivityLogger.Entity.PERSON, clean.id)
            SavePersonResult.Saved(clean.id)
        }
    }

    /** Soft delete: hidden everywhere, restorable with [restore]. Returns false if nothing changed. */
    suspend fun delete(id: Long): Boolean = db.withTransaction {
        if (session.currentEmployee == null) return@withTransaction false
        val changed = dao.markDeleted(id, System.currentTimeMillis()) > 0
        if (changed) log.log(Action.DELETE, ActivityLogger.Entity.PERSON, id)
        changed
    }

    suspend fun restore(id: Long): Boolean = db.withTransaction {
        if (session.currentEmployee == null) return@withTransaction false
        val changed = dao.restore(id) > 0
        if (changed) log.log(Action.RESTORE, ActivityLogger.Entity.PERSON, id)
        changed
    }
}

/** Trims every text field; blank optional fields become null when stored. */
private fun PersonDraft.trimmed() = copy(
    firstName = firstName.trim(),
    lastName = lastName.trim(),
    idNumber = idNumber.trim(),
    phone = phone.trim(),
    allergies = allergies.map { it.trim() }.filter { it.isNotEmpty() },
    emergencyName = emergencyName.trim(),
    emergencyPhone = emergencyPhone.trim(),
    pinnedRemark = pinnedRemark.trim(),
)

private fun PersonDraft.toEntity(createdAt: Long, createdBy: Long?, updatedAt: Long, updatedBy: Long?) = PersonEntity(
    id = id,
    firstName = firstName,
    lastName = lastName,
    gender = requireNotNull(gender) { "validate() before saving" }.name,
    birthDate = requireNotNull(birthDate) { "validate() before saving" }.toEpochDay(),
    idType = idType,
    idNumber = idNumber,
    phone = phone.ifBlank { null },
    bloodType = bloodType,
    allergies = allergies,
    emergencyName = emergencyName.ifBlank { null },
    emergencyPhone = emergencyPhone.ifBlank { null },
    photoFile = photoFile,
    pinnedRemark = pinnedRemark.ifBlank { null },
    createdAt = createdAt,
    updatedAt = updatedAt,
    createdBy = createdBy,
    updatedBy = updatedBy,
)

private fun PersonEntity.toModel() = Person(
    id = id,
    firstName = firstName,
    lastName = lastName,
    gender = runCatching { Gender.valueOf(gender) }.getOrDefault(Gender.OTHER),
    birthDate = LocalDate.ofEpochDay(birthDate),
    idType = idType,
    idNumber = idNumber,
    phone = phone,
    bloodType = bloodType,
    allergies = allergies,
    emergencyName = emergencyName,
    emergencyPhone = emergencyPhone,
    createdAt = createdAt,
    updatedAt = updatedAt,
    createdBy = createdBy,
    updatedBy = updatedBy,
    photoFile = photoFile,
    pinnedRemark = pinnedRemark,
)
