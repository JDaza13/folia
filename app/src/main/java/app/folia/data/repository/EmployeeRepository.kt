package app.folia.data.repository

import androidx.room.withTransaction
import app.folia.core.model.AccessLevel
import app.folia.core.model.Employee
import app.folia.core.session.SessionManager
import app.folia.data.db.EmployeeDao
import app.folia.data.db.EmployeeEntity
import app.folia.data.db.FoliaDatabase
import app.folia.data.repository.ActivityLogger.Action
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EmployeeRepository @Inject constructor(
    private val db: FoliaDatabase,
    private val dao: EmployeeDao,
    private val session: SessionManager,
    private val log: ActivityLogger,
) {
    /** Active first, then inactive; each alphabetical. */
    fun observeAll(): Flow<List<Employee>> = dao.observeAll().map { list -> list.map { it.toModel() } }

    suspend fun create(name: String, role: String, colorIndex: Int): Long = db.withTransaction {
        val now = System.currentTimeMillis()
        val actor = session.currentEmployee?.id
        val id = dao.insert(
            EmployeeEntity(
                name = name.trim(),
                role = role.trim(),
                colorIndex = colorIndex,
                createdAt = now,
                updatedAt = now,
                createdBy = actor,
                updatedBy = actor,
            ),
        )
        log.log(Action.CREATE, ActivityLogger.Entity.EMPLOYEE, id)
        id
    }

    suspend fun update(id: Long, name: String, role: String, colorIndex: Int, active: Boolean) {
        db.withTransaction {
            val existing = dao.get(id) ?: return@withTransaction
            val updated = existing.copy(
                name = name.trim(),
                role = role.trim(),
                colorIndex = colorIndex,
                active = active,
                updatedAt = System.currentTimeMillis(),
                updatedBy = session.currentEmployee?.id,
            )
            dao.update(updated)
            val action = when {
                existing.active && !active -> Action.DEACTIVATE
                !existing.active && active -> Action.REACTIVATE
                else -> Action.UPDATE
            }
            log.log(action, ActivityLogger.Entity.EMPLOYEE, id)
            session.refreshEmployee(updated.toModel())
        }
        // Deactivating yourself ends your session.
        if (!active && session.currentEmployee?.id == id) {
            session.lock(app.folia.core.session.LockReason.MANUAL)
        }
    }
}

internal fun EmployeeEntity.toModel() = Employee(
    id = id,
    name = name,
    role = role,
    colorIndex = colorIndex,
    active = active,
    accessLevel = runCatching { AccessLevel.valueOf(accessLevel) }.getOrDefault(AccessLevel.STANDARD),
    hasPin = pinHash != null,
)
