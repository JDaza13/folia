package app.folia.core.model

/**
 * A person who uses the shared device. Employees are never hard-deleted: deactivating
 * hides them from the picker while every record they authored keeps their name.
 */
data class Employee(
    val id: Long,
    val name: String,
    val role: String,
    val colorIndex: Int,
    val active: Boolean,
    /** Reserved for future permission levels; see [app.folia.core.security.AccessPolicy]. */
    val accessLevel: AccessLevel = AccessLevel.STANDARD,
    /** True when a PIN has been set. The hash itself never leaves the data layer. */
    val hasPin: Boolean = false,
    /** Encrypted avatar photo, or null to show initials. */
    val photoFile: String? = null,
) {
    val initials: String
        get() = name.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() && it.first().isLetterOrDigit() }
            .let { parts ->
                when {
                    parts.isEmpty() -> "?"
                    parts.size == 1 -> parts[0].take(2)
                    // Skip titles like "Dr." so "Dr. Mateo Ruiz" -> "MR".
                    else -> parts.filterNot { it.endsWith('.') }
                        .ifEmpty { parts }
                        .let { "${it.first().first()}${it.last().first()}" }
                }
            }
            .uppercase()
}

/** Placeholder for role-based permissions. Everyone is STANDARD for now. */
enum class AccessLevel { STANDARD, ADMIN }
