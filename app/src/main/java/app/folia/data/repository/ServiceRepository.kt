package app.folia.data.repository

import androidx.room.withTransaction
import app.folia.core.model.Service
import app.folia.core.model.validServiceName
import app.folia.core.session.SessionManager
import app.folia.data.db.FoliaDatabase
import app.folia.data.db.ServiceDao
import app.folia.data.db.ServiceEntity
import app.folia.data.repository.ActivityLogger.Action
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The business's service catalog. Entries are renamed, reordered or deactivated, never deleted,
 * so past sessions keep their label. Writes are attributed and logged.
 */
@Singleton
class ServiceRepository @Inject constructor(
    private val db: FoliaDatabase,
    private val dao: ServiceDao,
    private val signIn: SessionManager,
    private val log: ActivityLogger,
) {
    /** Active services in catalog order, then inactive ones. */
    fun observeAll(): Flow<List<Service>> = dao.observeAll().map { list -> list.map { it.toModel() } }

    /** False if the name is blank or already used (ignoring case and accents). */
    suspend fun add(name: String): Boolean = db.withTransaction {
        val me = signIn.currentEmployee?.id ?: return@withTransaction false
        val clean = name.trim()
        if (!validServiceName(clean, dao.all().map { it.toModel() })) return@withTransaction false
        val now = System.currentTimeMillis()
        val id = dao.insert(
            ServiceEntity(name = clean, position = dao.nextPosition(), createdAt = now, updatedAt = now, createdBy = me, updatedBy = me),
        )
        log.log(Action.CREATE, ActivityLogger.Entity.SERVICE, id)
        true
    }

    suspend fun rename(id: Long, name: String): Boolean = db.withTransaction {
        val me = signIn.currentEmployee?.id ?: return@withTransaction false
        val clean = name.trim()
        val existing = dao.get(id) ?: return@withTransaction false
        if (existing.name == clean) return@withTransaction true
        if (!validServiceName(clean, dao.all().map { it.toModel() }, exceptId = id)) return@withTransaction false
        dao.update(listOf(existing.copy(name = clean, updatedAt = System.currentTimeMillis(), updatedBy = me)))
        log.log(Action.UPDATE, ActivityLogger.Entity.SERVICE, id)
        true
    }

    suspend fun setActive(id: Long, active: Boolean) {
        db.withTransaction {
            val me = signIn.currentEmployee?.id ?: return@withTransaction
            val existing = dao.get(id) ?: return@withTransaction
            if (existing.active == active) return@withTransaction
            // A reactivated entry goes to the end of the list.
            val position = if (active) dao.nextPosition() else existing.position
            dao.update(listOf(existing.copy(active = active, position = position, updatedAt = System.currentTimeMillis(), updatedBy = me)))
            log.log(if (active) Action.REACTIVATE else Action.DEACTIVATE, ActivityLogger.Entity.SERVICE, id)
        }
    }

    /** Moves an active service one place up ([delta] = -1) or down (+1). */
    suspend fun move(id: Long, delta: Int) {
        db.withTransaction {
            val me = signIn.currentEmployee?.id ?: return@withTransaction
            val active = dao.all().filter { it.active }.toMutableList()
            val from = active.indexOfFirst { it.id == id }
            val to = from + delta
            if (from < 0 || to !in active.indices) return@withTransaction
            active.add(to, active.removeAt(from))
            val now = System.currentTimeMillis()
            dao.update(active.mapIndexed { i, s -> s.copy(position = i, updatedAt = now, updatedBy = me) })
            log.log(Action.UPDATE, ActivityLogger.Entity.SERVICE, id, details = "order")
        }
    }
}

private fun ServiceEntity.toModel() = Service(id, name, position, active)
