package app.folia.core.model

/**
 * Everything that makes one installation belong to one business: its name and look.
 * Lives in the encrypted database, so it is part of every backup.
 */
data class BusinessProfile(
    /** Blank means "show the app name". */
    val name: String = "",
    /** The main color (ARGB); the whole light and dark palette is derived from it. */
    val brandColor: Int = BrandSwatches.DEFAULT,
    val autoLockMinutes: Int = DEFAULT_AUTO_LOCK_MINUTES,
    val appearance: Appearance = Appearance.SYSTEM,
) {
    companion object {
        const val DEFAULT_AUTO_LOCK_MINUTES = 5
        val AUTO_LOCK_CHOICES = listOf(1, 3, 5, 10, 15)
    }
}

/** Light or dark mode. SYSTEM follows the device setting. Stored by [id]. */
enum class Appearance(val id: String) {
    SYSTEM("system"), LIGHT("light"), DARK("dark");

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun fromId(id: String?): Appearance = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

