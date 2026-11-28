package app.folia.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PersonTest {
    private val today = LocalDate.of(2026, 11, 28)

    private fun person(first: String = "José", last: String = "Gómez Ruiz", id: String = "1.029.384") = Person(
        id = 1, firstName = first, lastName = last, gender = Gender.MALE,
        birthDate = LocalDate.of(1990, 5, 10), idType = IdTypes.CC, idNumber = id,
        phone = null, bloodType = null, allergies = emptyList(), emergencyName = null,
        emergencyPhone = null, createdAt = 0, updatedAt = 0, createdBy = null, updatedBy = null,
    )

    // Age
    @Test fun ageBeforeBirthday() = assertEquals(35, ageOn(LocalDate.of(1990, 12, 1), today))
    @Test fun ageOnBirthday() = assertEquals(36, ageOn(LocalDate.of(1990, 11, 28), today))
    @Test fun ageLeapDay() = assertEquals(26, ageOn(LocalDate.of(2000, 2, 29), LocalDate.of(2027, 2, 28)))
    @Test fun ageFutureIsZero() = assertEquals(0, ageOn(today.plusDays(1), today))

    // Initials
    @Test fun initialsFirstAndLast() = assertEquals("JG", person().initials)
    @Test fun initialsSkipPunctuation() = assertEquals("AO", person(first = "(Ana)", last = "o'Neil").initials)
    @Test fun initialsBlank() = assertEquals("?", person(first = " ", last = "").initials)

    // Search
    @Test fun searchIgnoresAccentsAndCase() = assertTrue(person().matches("jose GOMEZ"))
    @Test fun searchWordsInAnyOrder() = assertTrue(person().matches("ruiz jos"))
    @Test fun searchAllWordsMustMatch() = assertFalse(person().matches("jose perez"))
    @Test fun searchIdIgnoresSeparators() = assertTrue(person().matches("1029384"))
    @Test fun searchPartialId() = assertTrue(person().matches("029.3"))
    @Test fun searchBlankMatchesAll() = assertTrue(person().matches("   "))
    @Test fun searchNoMatch() = assertFalse(person().matches("5555"))

    // Validation
    @Test fun emptyDraftMissesAllRequired() =
        assertEquals(PersonField.entries.toSet(), PersonDraft().validate(today))

    @Test fun completeDraftIsValid() = assertEquals(
        emptySet<PersonField>(),
        PersonDraft(
            firstName = "Ana", lastName = "Gómez", gender = Gender.FEMALE,
            birthDate = LocalDate.of(1992, 1, 1), idNumber = "123",
        ).validate(today),
    )

    @Test fun blankNamesAreMissing() = assertTrue(
        PersonDraft(firstName = "  ", lastName = "\t").validate(today)
            .containsAll(listOf(PersonField.FIRST_NAME, PersonField.LAST_NAME)),
    )

    @Test fun futureBirthDateIsInvalid() =
        assertTrue(PersonField.BIRTH_DATE in PersonDraft(birthDate = today.plusDays(1)).validate(today))

    @Test fun birthDateTodayIsValid() =
        assertFalse(PersonField.BIRTH_DATE in PersonDraft(birthDate = today).validate(today))

    // Allergies
    @Test fun allergyAddedTrimmed() = assertEquals(listOf("Latex"), PersonDraft().withAllergy("  Latex ").allergies)
    @Test fun allergyBlankIgnored() = assertEquals(emptyList<String>(), PersonDraft().withAllergy("  ").allergies)
    @Test fun allergyDuplicateIgnored() = assertEquals(
        listOf("Penicilina"),
        PersonDraft().withAllergy("Penicilina").withAllergy("PENICILÍNA").allergies,
    )

    // ID normalization
    @Test fun idNumberNormalized() = assertEquals("10293845", normalizeIdNumber("1.029.384-5"))
    @Test fun passportUppercased() = assertEquals("AB12", normalizeIdNumber("ab 12"))
}
