package app.folia.ui.theme

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringResource
import app.folia.R
import app.folia.core.model.Terminology

/**
 * The business's own words, in the current UI language. Screens must use these instead of
 * hard-coding "patient", so the same app fits a clinic, a gym or a school.
 */
data class Terms(val personOne: String, val personMany: String)

val LocalTerms = staticCompositionLocalOf { Terms("Patient", "Patients") }

@get:StringRes
val Terminology.oneRes: Int
    get() = when (this) {
        Terminology.PATIENT -> R.string.term_patient_one
        Terminology.CLIENT -> R.string.term_client_one
        Terminology.MEMBER -> R.string.term_member_one
        Terminology.STUDENT -> R.string.term_student_one
    }

@get:StringRes
val Terminology.manyRes: Int
    get() = when (this) {
        Terminology.PATIENT -> R.string.term_patient_many
        Terminology.CLIENT -> R.string.term_client_many
        Terminology.MEMBER -> R.string.term_member_many
        Terminology.STUDENT -> R.string.term_student_many
    }

@Composable
fun Terminology.resolve() = Terms(stringResource(oneRes), stringResource(manyRes))
