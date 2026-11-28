package app.folia.data.repository

import androidx.room.withTransaction
import app.folia.core.model.Photo
import app.folia.core.model.PhotoStage
import app.folia.core.model.ServiceSession
import app.folia.core.model.SessionContent
import app.folia.core.model.SessionService
import app.folia.core.model.SessionStatus
import app.folia.core.model.StoredPhoto
import app.folia.core.session.SessionManager
import app.folia.data.db.FoliaDatabase
import app.folia.data.db.PhotoEntity
import app.folia.data.db.SessionDao
import app.folia.data.db.SessionEntity
import app.folia.data.db.SessionServiceEntity
import app.folia.data.db.SessionServiceRow
import app.folia.data.photos.PhotoStore
import app.folia.data.repository.ActivityLogger.Action
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sessions (a person's history entries), their services and photos. Visibility: everyone sees
 * saved (FINAL) sessions; a DRAFT is seen only by its author. Every write is attributed to the
 * signed-in employee and logged (drafts are logged when they are published).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class SessionRepository @Inject constructor(
    private val db: FoliaDatabase,
    private val dao: SessionDao,
    private val signIn: SessionManager,
    private val log: ActivityLogger,
    private val photos: PhotoStore,
) {
    private val actor: Long? get() = signIn.currentEmployee?.id

    /** Newest first, each with its services and photos. Re-queries when the employee changes. */
    fun observeTimeline(personId: Long): Flow<List<ServiceSession>> = signIn.current.flatMapLatest { s ->
        val viewer = s?.employee?.id ?: return@flatMapLatest flowOf(emptyList())
        combine(
            dao.observeTimeline(personId, viewer),
            dao.observeServices(personId, viewer),
            dao.observePhotos(personId, viewer),
        ) { sessions, services, ph ->
            val servicesBySession = services.groupBy { it.sessionId }
            val photosBySession = ph.groupBy { it.sessionId }
            sessions.map { it.toModel(servicesBySession[it.id].orEmpty(), photosBySession[it.id].orEmpty()) }
        }
    }

    /** Every visible photo of a person, newest first (gallery). */
    fun observePhotos(personId: Long): Flow<List<Photo>> = signIn.current.flatMapLatest { s ->
        val viewer = s?.employee?.id ?: return@flatMapLatest flowOf(emptyList())
        dao.observePhotos(personId, viewer).map { list -> list.map { it.toModel() } }
    }

    /** Number of saved sessions per person id. */
    fun observeCounts(): Flow<Map<Long, Int>> = dao.observeCounts().map { list -> list.associate { it.personId to it.count } }

    /** A session visible to the current employee, with services and photos. */
    suspend fun get(id: Long): ServiceSession? {
        val session = dao.get(id) ?: return null
        if (session.status == SessionStatus.DRAFT.name && session.createdBy != actor) return null
        return session.toModel(dao.servicesOf(id), dao.photosOf(id))
    }

    /** The current employee's unfinished session for this person, if any. */
    suspend fun findMyDraft(personId: Long): ServiceSession? {
        val me = actor ?: return null
        val draft = dao.findDraft(personId, me) ?: return null
        return draft.toModel(dao.servicesOf(draft.id), dao.photosOf(draft.id))
    }

    suspend fun createDraft(personId: Long, content: SessionContent): Long? = db.withTransaction {
        val me = actor ?: return@withTransaction null
        val now = System.currentTimeMillis()
        val id = dao.insert(
            SessionEntity(
                personId = personId, occurredAt = content.occurredAt, observations = content.observations,
                followUpOn = content.followUpOn?.toEpochDay(), status = SessionStatus.DRAFT.name,
                createdAt = now, updatedAt = now, createdBy = me, updatedBy = me,
            ),
        )
        replaceServices(id, content.services)
        id
    }

    suspend fun updateDraft(id: Long, content: SessionContent) {
        db.withTransaction {
            val me = actor ?: return@withTransaction
            val session = dao.get(id) ?: return@withTransaction
            if (session.status != SessionStatus.DRAFT.name || session.createdBy != me) return@withTransaction
            dao.update(session.with(content, me))
            replaceServices(id, content.services)
        }
    }

    /** Attaches an already-stored photo to a session right away (used by drafts). */
    suspend fun addPhoto(sessionId: Long, personId: Long, stored: StoredPhoto, stage: PhotoStage = PhotoStage.NONE): Photo? {
        val me = actor ?: return null
        val entity = stored.toEntity(sessionId, personId, me, stage)
        val id = dao.insertPhoto(entity)
        return entity.copy(id = id).toModel()
    }

    /** Marks a draft's photo as before/after right away. */
    suspend fun setPhotoStage(photoId: Long, stage: PhotoStage) {
        val me = actor ?: return
        dao.setPhotoStage(photoId, stage.name, System.currentTimeMillis(), me)
    }

    suspend fun removePhoto(photoId: Long) {
        val photo = dao.photo(photoId) ?: return
        dao.deletePhoto(photoId)
        photos.delete(photo.fileName)
    }

    /** Turns the author's draft into a saved session. Its creation time becomes now. */
    suspend fun publishDraft(id: Long, content: SessionContent): Boolean = db.withTransaction {
        val me = actor ?: return@withTransaction false
        val session = dao.get(id) ?: return@withTransaction false
        if (session.status != SessionStatus.DRAFT.name || session.createdBy != me) return@withTransaction false
        val now = System.currentTimeMillis()
        dao.update(session.with(content.trimmed(), me).copy(status = SessionStatus.FINAL.name, createdAt = now, updatedAt = now))
        replaceServices(id, content.services)
        log.log(Action.CREATE, ActivityLogger.Entity.SESSION, id)
        true
    }

    /** Throws the draft away, including its photo files. */
    suspend fun discardDraft(id: Long) {
        val me = actor ?: return
        val session = dao.get(id) ?: return
        if (session.status != SessionStatus.DRAFT.name || session.createdBy != me) return
        val files = dao.photosOf(id).map { it.fileName }
        dao.hardDelete(id) // services and photo rows cascade
        files.forEach { photos.delete(it) }
    }

    /**
     * Saves an edit of a saved session: new [content], [added] photos (already stored, with their
     * stage), [stageChanges] for existing photos and [removedPhotoIds]. Removed files are deleted
     * only after the change is committed.
     */
    suspend fun saveEdit(
        id: Long,
        content: SessionContent,
        added: List<Pair<StoredPhoto, PhotoStage>>,
        stageChanges: Map<Long, PhotoStage>,
        removedPhotoIds: List<Long>,
    ): Boolean {
        val removedFiles = mutableListOf<String>()
        val ok = db.withTransaction {
            val me = actor ?: return@withTransaction false
            val session = dao.get(id) ?: return@withTransaction false
            if (session.status != SessionStatus.FINAL.name) return@withTransaction false
            val now = System.currentTimeMillis()
            removedPhotoIds.forEach { pid ->
                dao.photo(pid)?.takeIf { it.sessionId == id }?.let { removedFiles += it.fileName; dao.deletePhoto(pid) }
            }
            stageChanges.forEach { (pid, stage) ->
                if (pid !in removedPhotoIds && dao.photo(pid)?.sessionId == id) dao.setPhotoStage(pid, stage.name, now, me)
            }
            added.forEach { (stored, stage) -> dao.insertPhoto(stored.toEntity(id, session.personId, me, stage)) }
            dao.update(session.with(content.trimmed(), me))
            replaceServices(id, content.services)
            log.log(Action.UPDATE, ActivityLogger.Entity.SESSION, id)
            true
        }
        if (ok) removedFiles.forEach { photos.delete(it) }
        return ok
    }

    /** Soft delete of a saved session (hidden from timeline and gallery). */
    suspend fun delete(id: Long): Boolean = db.withTransaction {
        if (actor == null) return@withTransaction false
        val changed = dao.markDeleted(id, System.currentTimeMillis()) > 0
        if (changed) log.log(Action.DELETE, ActivityLogger.Entity.SESSION, id)
        changed
    }

    private suspend fun replaceServices(sessionId: Long, services: List<SessionService>) {
        dao.clearServices(sessionId)
        dao.insertServices(
            services.mapIndexed { i, s ->
                SessionServiceEntity(
                    sessionId = sessionId, serviceId = s.serviceId,
                    customName = if (s.serviceId == null) s.name.trim() else null, position = i,
                )
            },
        )
    }
}

private fun SessionContent.trimmed() = copy(observations = observations.trimEnd())

private fun SessionEntity.with(content: SessionContent, by: Long) = copy(
    occurredAt = content.occurredAt,
    observations = content.observations,
    followUpOn = content.followUpOn?.toEpochDay(),
    updatedAt = System.currentTimeMillis(),
    updatedBy = by,
)

private fun StoredPhoto.toEntity(sessionId: Long, personId: Long, by: Long, stage: PhotoStage): PhotoEntity {
    val now = System.currentTimeMillis()
    return PhotoEntity(
        sessionId = sessionId, personId = personId, fileName = fileName, takenAt = takenAt, width = width,
        height = height, takenBy = by, stage = stage.name, createdAt = now, updatedAt = now, createdBy = by, updatedBy = by,
    )
}

private fun PhotoEntity.toModel() = Photo(
    id, sessionId, personId, fileName, takenAt, width, height, takenBy,
    stage = runCatching { PhotoStage.valueOf(stage) }.getOrDefault(PhotoStage.NONE),
)

private fun SessionEntity.toModel(services: List<SessionServiceRow>, photos: List<PhotoEntity>) = ServiceSession(
    id = id,
    personId = personId,
    occurredAt = occurredAt,
    services = services.sortedBy { it.position }.map { SessionService(it.serviceId, it.name) },
    observations = observations,
    followUpOn = followUpOn?.let(LocalDate::ofEpochDay),
    status = runCatching { SessionStatus.valueOf(status) }.getOrDefault(SessionStatus.FINAL),
    photos = photos.sortedWith(compareBy({ it.takenAt }, { it.id })).map { it.toModel() },
    createdAt = createdAt,
    updatedAt = updatedAt,
    createdBy = createdBy,
    updatedBy = updatedBy,
)
