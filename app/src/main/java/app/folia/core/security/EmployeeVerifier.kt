package app.folia.core.security

import app.folia.core.model.Employee
import javax.inject.Inject

/**
 * The step between "tapped my name in the picker" and "session started".
 *
 * Today every employee is let straight in ([NoVerification]). To add PINs later:
 * implement [EmployeeVerifier] (return [VerificationRequirement.Pin] for employees with
 * a PIN and check the hash in [verify]), then change the binding in SecurityModule.
 * The picker already handles [VerificationRequirement.Pin].
 */
interface EmployeeVerifier {
    fun requirementFor(employee: Employee): VerificationRequirement
    suspend fun verify(employee: Employee, input: VerificationInput): Boolean
}

sealed interface VerificationRequirement {
    data object None : VerificationRequirement
    data object Pin : VerificationRequirement
}

sealed interface VerificationInput {
    data object None : VerificationInput
    data class Pin(val pin: String) : VerificationInput
}

class NoVerification @Inject constructor() : EmployeeVerifier {
    override fun requirementFor(employee: Employee) = VerificationRequirement.None
    override suspend fun verify(employee: Employee, input: VerificationInput) = true
}
