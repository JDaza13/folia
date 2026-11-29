package app.folia.data.repository

import app.folia.core.session.SessionManager
import app.folia.data.db.ActivityLogDao
import app.folia.data.db.ActivityLogEntity
import javax.inject.Inject
import javax.inject.Singleton

/** Writes the who/what/when trail. The actor is always taken from the session. */
@Singleton
class ActivityLogger @Inject constructor(
    private val dao: ActivityLogDao,
    private val session: SessionManager,
) {
    suspend fun log(action: Action, entityType: String, entityId: Long?, details: String? = null) {
        dao.insert(
            ActivityLogEntity(
                timestamp = System.currentTimeMillis(),
                employeeId = session.currentEmployee?.id,
                action = action.name,
                entityType = entityType,
                entityId = entityId,
                details = details,
            ),
        )
    }

    enum class Action { CREATE, UPDATE, DEACTIVATE, REACTIVATE, DELETE, RESTORE, SESSION_START, EXPORT, IMPORT }

    object Entity {
        const val EMPLOYEE = "employee"
        const val BUSINESS_PROFILE = "business_profile"
        const val PERSON = "person"
        const val SESSION = "session"
        const val SERVICE = "service"
        const val BACKUP = "backup"
    }
}
