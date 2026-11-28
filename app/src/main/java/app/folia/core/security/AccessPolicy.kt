package app.folia.core.security

import app.folia.core.model.Employee
import javax.inject.Inject

/** Things that may one day need permission. Check them through [AccessPolicy], never ad hoc. */
enum class Permission {
    MANAGE_EMPLOYEES,
    MANAGE_SETTINGS,
    CREATE_RECORDS,
    EDIT_RECORDS,
    DELETE_RECORDS,
}

/**
 * Decides what an actor may do. [actor] is null on the lock screen (nobody picked yet).
 *
 * Today everything is allowed ([AllowAllPolicy]). To restrict later, implement this using
 * [Employee.accessLevel] and swap the binding in SecurityModule; screens already ask.
 */
interface AccessPolicy {
    fun can(actor: Employee?, permission: Permission): Boolean
}

class AllowAllPolicy @Inject constructor() : AccessPolicy {
    override fun can(actor: Employee?, permission: Permission) = true
}
