package app.folia.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteTest {
    @Test fun emptyNoteHasNoContent() = assertFalse(noteHasContent("  ", "\n", 0))
    @Test fun titleIsContent() = assertTrue(noteHasContent("Control", "", 0))
    @Test fun bodyIsContent() = assertTrue(noteHasContent("", "Sin novedades", 0))
    @Test fun photoIsContent() = assertTrue(noteHasContent("", "", 1))

    @Test fun smallImageNotUpscaled() = assertEquals(800 to 600, scaledSize(800, 600))
    @Test fun landscapeScaledToLongEdge() = assertEquals(2000 to 1500, scaledSize(4000, 3000))
    @Test fun portraitScaledToLongEdge() = assertEquals(1125 to 2000, scaledSize(2250, 4000))
    @Test fun exactLimitUnchanged() = assertEquals(2000 to 10, scaledSize(2000, 10))

    @Test fun sampleSizeKeepsAtLeastTarget() = assertEquals(2, sampleSizeFor(4000, 3000, 2000))
    @Test fun sampleSizeSmallImage() = assertEquals(1, sampleSizeFor(1000, 800, 2000))
    @Test fun sampleSizeThumbnail() = assertEquals(16, sampleSizeFor(4000, 3000, 200))
}
