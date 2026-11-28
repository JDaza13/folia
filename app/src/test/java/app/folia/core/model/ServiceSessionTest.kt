package app.folia.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ServiceSessionTest {
    private val facial = Service(1, "Limpieza facial", 0, true)
    private val laser = Service(2, "Láser", 1, true)
    private val catalog = listOf(facial, laser)

    @Test fun emptyDraftHasNoContent() = assertFalse(sessionHasContent(emptyList(), "  \n", 0))
    @Test fun serviceIsContent() = assertTrue(sessionHasContent(listOf(SessionService(1, "x")), "", 0))
    @Test fun observationsAreContent() = assertTrue(sessionHasContent(emptyList(), "Sin novedades", 0))
    @Test fun photoIsDraftContent() = assertTrue(sessionHasContent(emptyList(), "", 1))
    @Test fun photoAloneCannotBeSaved() = assertFalse(sessionCanBeSaved(emptyList(), " "))
    @Test fun serviceAloneCanBeSaved() = assertTrue(sessionCanBeSaved(listOf(SessionService(null, "Control")), ""))

    @Test fun toggleAddsThenRemoves() {
        val once = emptyList<SessionService>().toggle(facial)
        assertEquals(listOf(SessionService(1, "Limpieza facial")), once)
        assertEquals(emptyList<SessionService>(), once.toggle(facial))
    }

    @Test fun toggleKeepsSelectionOrder() =
        assertEquals(listOf("Láser", "Limpieza facial"), emptyList<SessionService>().toggle(laser).toggle(facial).map { it.name })

    @Test fun customNameIsTrimmed() =
        assertEquals(listOf(SessionService(null, "Control")), emptyList<SessionService>().withCustom("  Control ", catalog))

    @Test fun customMatchingCatalogUsesCatalogEntry() =
        assertEquals(listOf(SessionService(2, "Láser")), emptyList<SessionService>().withCustom("laser", catalog))

    @Test fun customDuplicateAndBlankIgnored() {
        val one = listOf(SessionService(null, "Control"))
        assertEquals(one, one.withCustom("CONTROL", catalog))
        assertEquals(one, one.withCustom("   ", catalog))
    }

    @Test fun followUpPresets() {
        val d = LocalDate.of(2026, 1, 31)
        assertEquals(LocalDate.of(2026, 2, 7), followUpDate(d, FollowUpPreset.ONE_WEEK))
        assertEquals(LocalDate.of(2026, 2, 15), followUpDate(d, FollowUpPreset.FIFTEEN_DAYS))
        assertEquals(LocalDate.of(2026, 2, 28), followUpDate(d, FollowUpPreset.ONE_MONTH))
        assertEquals(LocalDate.of(2026, 4, 30), followUpDate(d, FollowUpPreset.THREE_MONTHS))
    }

    @Test fun serviceNamesMustBeUnique() {
        assertFalse(validServiceName(" láser ", catalog))
        assertTrue(validServiceName("Láser", catalog, exceptId = 2))
        assertFalse(validServiceName("  ", catalog))
        assertTrue(validServiceName("Peeling", catalog))
    }

    @Test fun photoStageCycles() {
        assertEquals(PhotoStage.BEFORE, PhotoStage.NONE.next())
        assertEquals(PhotoStage.AFTER, PhotoStage.BEFORE.next())
        assertEquals(PhotoStage.NONE, PhotoStage.AFTER.next())
    }
}
