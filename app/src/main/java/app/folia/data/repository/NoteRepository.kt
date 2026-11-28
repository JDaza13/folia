package app.folia.data.repository

import androidx.room.withTransaction
import app.folia.core.model.Note
import app.folia.core.model.NoteStatus
import app.folia.core.model.Photo
import app.folia.core.model.StoredPhoto
import app.folia.core.session.SessionManager
import app.folia.data.db.FoliaDatabase
import app.folia.data.db.NoteDao
import app.folia.data.db.NoteEntity
import app.folia.data.db.PhotoEntity
import app.folia.data.photos.PhotoStore
import app.folia.data.repository.ActivityLogger.Action
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Notes and their photos. Visibility: everyone sees FINAL notes; a DRAFT is seen only by its
 * author. Every write is attributed to the session's employee and logged (drafts are logged
 * when they are published).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class NoteRepository @Inject constructor(
    private val db: FoliaDatabase,
    private val dao: NoteDao,
    private val session: SessionManager,
    private val log: ActivityLogger,
    private val photos: PhotoStore,
) {
    private val actor: Long? get() = session.currentEmployee?.id

    /** Newest first, each with its photos. Re-queries when the employee changes. */
    fun observeTimeline(personId: Long): Flow<List<Note>> = session.current.flatMapLatest { s ->
        val viewer = s?.employee?.id ?: return@flatMapLatest flowOf(emptyList())
        combine(dao.observeTimeline(personId, viewer), dao.observePhotos(personId, viewer)) { notes, ph ->
            val byNote = ph.groupBy { it.noteId }
            notes.map { it.toModel(byNote[it.id].orEmpty()) }
        }
    }

    /** Every visible photo of a person, newest first (gallery). */
    fun observePhotos(personId: Long): Flow<List<Photo>> = session.current.flatMapLatest { s ->
        val viewer = s?.employee?.id ?: return@flatMapLatest flowOf(emptyList())
        dao.observePhotos(personId, viewer).map { list -> list.map { it.toModel() } }
    }

    /** Number of saved notes per person id. */
    fun observeCounts(): Flow<Map<Long, Int>> = dao.observeCounts().map { list -> list.associate { it.personId to it.count } }

    /** A note visible to the current employee, with photos. */
    suspend fun get(id: Long): Note? {
        val note = dao.get(id) ?: return null
        if (note.status == NoteStatus.DRAFT.name && note.createdBy != actor) return null
        return note.toModel(dao.photosOf(id))
    }

    /** The current employee's unfinished note for this person, if any. */
    suspend fun findMyDraft(personId: Long): Note? {
        val me = actor ?: return null
        val draft = dao.findDraft(personId, me) ?: return null
        return draft.toModel(dao.photosOf(draft.id))
    }

    suspend fun createDraft(personId: Long, occurredAt: Long, title: String, body: String): Long? {
        val me = actor ?: return null
        val now = System.currentTimeMillis()
        return dao.insert(
            NoteEntity(
                personId = personId, occurredAt = occurredAt, title = title, body = body,
                status = NoteStatus.DRAFT.name, createdAt = now, updatedAt = now, createdBy = me, updatedBy = me,
            ),
        )
    }

    suspend fun updateDraft(id: Long, occurredAt: Long, title: String, body: String) {
        val me = actor ?: return
        val note = dao.get(id) ?: return
        if (note.status != NoteStatus.DRAFT.name || note.createdBy != me) return
        dao.update(note.copy(occurredAt = occurredAt, title = title, body = body, updatedAt = System.currentTimeMillis(), updatedBy = me))
    }

    /** Attaches an already-stored photo to a note right away (used by drafts). */
    suspend fun addPhoto(noteId: Long, personId: Long, stored: StoredPhoto): Photo? {
        val me = actor ?: return null
        val entity = stored.toEntity(noteId, personId, me)
        val id = dao.insertPhoto(entity)
        return entity.copy(id = id).toModel()
    }

    suspend fun removePhoto(photoId: Long) {
        val photo = dao.photo(photoId) ?: return
        dao.deletePhoto(photoId)
        photos.delete(photo.fileName)
    }

    /** Turns the author's draft into a saved note. The note's creation time is now. */
    suspend fun publishDraft(id: Long, occurredAt: Long, title: String, body: String): Boolean = db.withTransaction {
        val me = actor ?: return@withTransaction false
        val note = dao.get(id) ?: return@withTransaction false
        if (note.status != NoteStatus.DRAFT.name || note.createdBy != me) return@withTransaction false
        val now = System.currentTimeMillis()
        dao.update(
            note.copy(
                occurredAt = occurredAt, title = title.trimEnd(), body = body.trimEnd(), status = NoteStatus.FINAL.name,
                createdAt = now, updatedAt = now, updatedBy = me,
            ),
        )
        log.log(Action.CREATE, ActivityLogger.Entity.NOTE, id)
        true
    }

    /** Throws the draft away, including its photo files. */
    suspend fun discardDraft(id: Long) {
        val me = actor ?: return
        val note = dao.get(id) ?: return
        if (note.status != NoteStatus.DRAFT.name || note.createdBy != me) return
        val files = dao.photosOf(id).map { it.fileName }
        dao.hardDelete(id) // photo rows cascade
        files.forEach { photos.delete(it) }
    }

    /**
     * Saves an edit of a saved note: new text, [added] photos (already stored) and [removedPhotoIds].
     * Removed files are deleted only after the change is committed.
     */
    suspend fun saveEdit(
        id: Long, occurredAt: Long, title: String, body: String,
        added: List<StoredPhoto>, removedPhotoIds: List<Long>,
    ): Boolean {
        val removedFiles = mutableListOf<String>()
        val ok = db.withTransaction {
            val me = actor ?: return@withTransaction false
            val note = dao.get(id) ?: return@withTransaction false
            if (note.status != NoteStatus.FINAL.name) return@withTransaction false
            removedPhotoIds.forEach { pid ->
                dao.photo(pid)?.takeIf { it.noteId == id }?.let { removedFiles += it.fileName; dao.deletePhoto(pid) }
            }
            added.forEach { dao.insertPhoto(it.toEntity(id, note.personId, me)) }
            dao.update(
                note.copy(
                    occurredAt = occurredAt, title = title.trimEnd(), body = body.trimEnd(),
                    updatedAt = System.currentTimeMillis(), updatedBy = me,
                ),
            )
            log.log(Action.UPDATE, ActivityLogger.Entity.NOTE, id)
            true
        }
        if (ok) removedFiles.forEach { photos.delete(it) }
        return ok
    }

    /** Soft delete of a saved note (hidden from timeline and gallery). */
    suspend fun delete(id: Long): Boolean = db.withTransaction {
        if (actor == null) return@withTransaction false
        val changed = dao.markDeleted(id, System.currentTimeMillis()) > 0
        if (changed) log.log(Action.DELETE, ActivityLogger.Entity.NOTE, id)
        changed
    }
}

private fun StoredPhoto.toEntity(noteId: Long, personId: Long, by: Long): PhotoEntity {
    val now = System.currentTimeMillis()
    return PhotoEntity(
        noteId = noteId, personId = personId, fileName = fileName, takenAt = takenAt, width = width,
        height = height, takenBy = by, createdAt = now, updatedAt = now, createdBy = by, updatedBy = by,
    )
}

private fun PhotoEntity.toModel() = Photo(id, noteId, personId, fileName, takenAt, width, height, takenBy)

private fun NoteEntity.toModel(photos: List<PhotoEntity>) = Note(
    id = id,
    personId = personId,
    occurredAt = occurredAt,
    title = title,
    body = body,
    status = runCatching { NoteStatus.valueOf(status) }.getOrDefault(NoteStatus.FINAL),
    photos = photos.sortedWith(compareBy({ it.takenAt }, { it.id })).map { it.toModel() },
    createdAt = createdAt,
    updatedAt = updatedAt,
    createdBy = createdBy,
    updatedBy = updatedBy,
)
