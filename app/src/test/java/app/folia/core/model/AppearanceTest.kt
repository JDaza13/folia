package app.folia.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {
    @Test fun systemFollowsDevice() {
        assertTrue(Appearance.SYSTEM.isDark(systemDark = true))
        assertFalse(Appearance.SYSTEM.isDark(systemDark = false))
    }

    @Test fun explicitChoiceIgnoresDevice() {
        assertTrue(Appearance.DARK.isDark(systemDark = false))
        assertFalse(Appearance.LIGHT.isDark(systemDark = true))
    }

    @Test fun unknownIdFallsBackToSystem() = assertEquals(Appearance.SYSTEM, Appearance.fromId("sepia"))
}
