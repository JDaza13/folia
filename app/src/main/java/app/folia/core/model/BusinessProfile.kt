package app.folia.core.model

/**
 * Everything that makes one installation belong to one business: its name, look and words.
 * Lives in the encrypted database, so it is part of every backup.
 */
data class BusinessProfile(
    /** Blank means "show the app name". */
    val name: String = "",
    val theme: ThemePreset = ThemePreset.TEAL,
    val terminology: Terminology = Terminology.PATIENT,
    val autoLockMinutes: Int = DEFAULT_AUTO_LOCK_MINUTES,
    val appearance: Appearance = Appearance.SYSTEM,
) {
    companion object {
        const val DEFAULT_AUTO_LOCK_MINUTES = 5
        val AUTO_LOCK_CHOICES = listOf(1, 3, 5, 10, 15)
    }
}

/** Built-in looks. Stored by [id], so enum constants can be renamed safely. */
enum class ThemePreset(val id: String) {
    TEAL("teal"), ROSE("rose"), SLATE("slate"), FOREST("forest");

    companion object {
        fun fromId(id: String?): ThemePreset = entries.firstOrNull { it.id == id } ?: TEAL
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

/** What the business calls the people whose history it keeps. Stored by [id]. */
enum class Terminology(val id: String) {
    PATIENT("patient"), CLIENT("client"), MEMBER("member"), STUDENT("student");

    companion object {
        fun fromId(id: String?): Terminology = entries.firstOrNull { it.id == id } ?: PATIENT
    }
}
