package app.folia.core.model

import java.text.Normalizer
import java.time.LocalDate
import java.time.Period

/** Stored by name in the database; never reorder-dependent. */
enum class Gender { FEMALE, MALE, OTHER }

/**
 * Identity document types. Stored as the [code] string so the list can become configurable
 * per business later without a migration; unknown codes are shown as-is.
 */
object IdTypes {
    const val CC = "CC"
    const val TI = "TI"
    const val CE = "CE"
    const val PASSPORT = "PASSPORT"
    val DEFAULT = listOf(CC, TI, CE, PASSPORT)
}

val BLOOD_TYPES = listOf("O+", "O-", "A+", "A-", "B+", "B-", "AB+", "AB-")

/**
 * Someone the business serves. Text fields hold exactly what staff typed (only trimmed).
 * Age is never stored: it is always computed from [birthDate].
 */
data class Person(
    val id: Long,
    val firstName: String,
    val lastName: String,
    val gender: Gender,
    val birthDate: LocalDate,
    val idType: String?,
    val idNumber: String,
    val phone: String?,
    val bloodType: String?,
    val allergies: List<String>,
    val emergencyName: String?,
    val emergencyPhone: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val createdBy: Long?,
    val updatedBy: Long?,
    /** Encrypted avatar photo, or null to show initials. */
    val photoFile: String? = null,
    /** One free-text line shown on top of the profile (e.g. "prefers afternoons"). */
    val pinnedRemark: String? = null,
) {
    val fullName: String get() = "$firstName $lastName".trim()

    val initials: String
        get() = listOf(firstName, lastName)
            .mapNotNull { part -> part.trim().firstOrNull { it.isLetterOrDigit() } }
            .joinToString("")
            .ifEmpty { "?" }
            .uppercase()

    fun ageOn(today: LocalDate): Int = ageOn(birthDate, today)
}

/** Whole years between [birth] and [today]; 0 for dates in the future. */
fun ageOn(birth: LocalDate, today: LocalDate): Int =
    if (birth.isAfter(today)) 0 else Period.between(birth, today).years

/** The fields of the new/edit form that can fail validation. */
enum class PersonField { FIRST_NAME, LAST_NAME, GENDER, BIRTH_DATE, ID_NUMBER }

/** Form state for creating or editing a [Person]. [id] = 0 means "new". */
data class PersonDraft(
    val id: Long = 0,
    val firstName: String = "",
    val lastName: String = "",
    val gender: Gender? = null,
    val birthDate: LocalDate? = null,
    val idType: String? = null,
    val idNumber: String = "",
    val phone: String = "",
    val bloodType: String? = null,
    val allergies: List<String> = emptyList(),
    val emergencyName: String = "",
    val emergencyPhone: String = "",
    val photoFile: String? = null,
    val pinnedRemark: String = "",
) {
    val isNew: Boolean get() = id == 0L

    /** Required: first and last name, gender, a birth date not in the future, ID number. */
    fun validate(today: LocalDate): Set<PersonField> = buildSet {
        if (firstName.isBlank()) add(PersonField.FIRST_NAME)
        if (lastName.isBlank()) add(PersonField.LAST_NAME)
        if (gender == null) add(PersonField.GENDER)
        if (birthDate == null || birthDate.isAfter(today)) add(PersonField.BIRTH_DATE)
        if (idNumber.isBlank()) add(PersonField.ID_NUMBER)
    }

    /** Adds an allergy unless it is blank or already listed (ignoring case and accents). */
    fun withAllergy(text: String): PersonDraft {
        val value = text.trim()
        if (value.isEmpty() || allergies.any { foldForSearch(it) == foldForSearch(value) }) return this
        return copy(allergies = allergies + value)
    }

    companion object {
        fun from(p: Person) = PersonDraft(
            id = p.id,
            firstName = p.firstName,
            lastName = p.lastName,
            gender = p.gender,
            birthDate = p.birthDate,
            idType = p.idType,
            idNumber = p.idNumber,
            phone = p.phone.orEmpty(),
            bloodType = p.bloodType,
            allergies = p.allergies,
            emergencyName = p.emergencyName.orEmpty(),
            emergencyPhone = p.emergencyPhone.orEmpty(),
            photoFile = p.photoFile,
            pinnedRemark = p.pinnedRemark.orEmpty(),
        )
    }
}

/** Lowercase, accents removed, whitespace collapsed: "  José  GÓMEZ " -> "jose gomez". */
fun foldForSearch(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .lowercase()
        .trim()
        .replace(WHITESPACE, " ")

/** ID numbers compare without separators or case: "1.029.384-5" == "10293845". */
fun normalizeIdNumber(text: String): String = text.filter { it.isLetterOrDigit() }.uppercase()

/**
 * People search: every word of [query] must appear in the name, or the query must appear in
 * the ID number (separators ignored). Case- and accent-insensitive. Blank query matches all.
 */
fun Person.matches(query: String): Boolean {
    val q = foldForSearch(query)
    if (q.isEmpty()) return true
    val name = foldForSearch(fullName)
    if (q.split(' ').all { it in name }) return true
    val id = normalizeIdNumber(query)
    return id.isNotEmpty() && id in normalizeIdNumber(idNumber)
}

private val COMBINING_MARKS = Regex("\\p{Mn}+")
private val WHITESPACE = Regex("\\s+")
