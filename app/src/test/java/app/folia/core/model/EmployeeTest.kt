package app.folia.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class EmployeeTest {
    private fun initials(name: String) = Employee(1, name, "", 0, true).initials

    @Test fun firstAndLastName() = assertEquals("ML", initials("Mariana López"))
    @Test fun skipsTitles() = assertEquals("MR", initials("Dr. Mateo Ruiz"))
    @Test fun singleName() = assertEquals("AN", initials("Ana"))
    @Test fun extraSpaces() = assertEquals("LO", initials("  Laura   Ortiz "))
    @Test fun blank() = assertEquals("?", initials("   "))
}
