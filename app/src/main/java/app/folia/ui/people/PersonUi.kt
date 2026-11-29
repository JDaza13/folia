package app.folia.ui.people

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import app.folia.R
import app.folia.core.model.Gender
import app.folia.core.model.IdTypes
import app.folia.core.model.Person
import app.folia.ui.common.InitialsAvatar
import app.folia.ui.theme.LocalDarkTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun PersonAvatar(person: Person, size: Dp, modifier: Modifier = Modifier) =
    // Color follows the id, so a person keeps the same color everywhere.
    InitialsAvatar(person.initials, person.id.toInt(), size, modifier, person.photoFile)

@Composable
fun genderLabel(gender: Gender): String = stringResource(
    when (gender) {
        Gender.FEMALE -> R.string.gender_female
        Gender.MALE -> R.string.gender_male
        Gender.OTHER -> R.string.gender_other
    },
)

@Composable
fun genderShort(gender: Gender): String = stringResource(
    when (gender) {
        Gender.FEMALE -> R.string.gender_female_short
        Gender.MALE -> R.string.gender_male_short
        Gender.OTHER -> R.string.gender_other_short
    },
)

/** Known codes get a label; codes added later by a business are shown as typed. */
@Composable
fun idTypeLabel(code: String): String = when (code) {
    IdTypes.CC -> stringResource(R.string.id_type_cc)
    IdTypes.TI -> stringResource(R.string.id_type_ti)
    IdTypes.CE -> stringResource(R.string.id_type_ce)
    IdTypes.PASSPORT -> stringResource(R.string.id_type_passport)
    else -> code
}

/** "CC 1.029.384" or "ID 1029" when no type was chosen. */
@Composable
fun idLabel(person: Person): String =
    person.idType?.let { "${idTypeLabel(it)} ${person.idNumber}" }
        ?: stringResource(R.string.person_id_generic, person.idNumber)

/** The one-line summary from the mockups: "F · 34 y · CC 1029". */
@Composable
fun personSummary(person: Person, today: LocalDate = LocalDate.now()): String = listOf(
    genderShort(person.gender),
    stringResource(R.string.person_age_short, person.ageOn(today)),
    idLabel(person),
).joinToString(" · ")

/** Medium date in the current UI language (follows the in-app language switch). */
@Composable
fun rememberDateFormatter(): DateTimeFormatter {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
}

fun Long.toLocalDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()

/** "today" or a medium date. */
@Composable
fun relativeDay(epochMillis: Long): String {
    val date = epochMillis.toLocalDate()
    return if (date == LocalDate.now()) stringResource(R.string.date_today) else rememberDateFormatter().format(date)
}

/** Allergy chips use a fixed warning red across themes (from the mockups), toned for dark mode. */
val AllergyChipBackground: Color
    @Composable @ReadOnlyComposable get() = if (LocalDarkTheme.current) Color(0xFF4D1F1C) else Color(0xFFFDECEA)
val AllergyChipText: Color
    @Composable @ReadOnlyComposable get() = if (LocalDarkTheme.current) Color(0xFFFFB4AB) else Color(0xFF9B1C1C)
