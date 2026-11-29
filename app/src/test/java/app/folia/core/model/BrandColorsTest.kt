package app.folia.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandColorsTest {
    private val seeds = BrandSwatches.ALL + listOf(
        0xFFFFEB3B.toInt(), // very light yellow
        0xFF000000.toInt(), // black
        0xFFFFFFFF.toInt(), // white
        0xFF00FF00.toInt(), // neon green
        0xFF808080.toInt(), // grey
    )

    @Test fun everyPaletteIsReadable() {
        for (seed in seeds) for (dark in listOf(false, true)) {
            val p = brandPalette(seed, dark)
            val what = "${toHex(seed)} dark=$dark"
            assertTrue("text on primary $what", contrast(p.onPrimary, p.primary) >= 4.5)
            assertTrue("primary on ground $what", contrast(p.primary, p.ground) >= 4.5)
            assertTrue("text on container $what", contrast(p.onPrimaryContainer, p.primaryContainer) >= 4.5)
            assertTrue("ink on ground $what", contrast(p.ink, p.ground) >= 7.0)
            assertTrue("ink on cards $what", contrast(p.ink, p.surface) >= 7.0)
            assertTrue("muted on ground $what", contrast(p.muted, p.ground) >= 4.5)
        }
    }

    @Test fun keepsTheHue() {
        val (h, _, _) = toHsl(brandPalette(0xFF1D4ED8.toInt(), dark = false).primary)
        assertTrue(h in 215f..235f)
    }

    @Test fun hslRoundTrip() {
        for (c in BrandSwatches.ALL) {
            val (h, s, l) = toHsl(c)
            val back = hsl(h, s, l)
            for (shift in listOf(16, 8, 0)) {
                assertTrue(abs(((c shr shift) and 0xFF) - ((back shr shift) and 0xFF)) <= 1)
            }
        }
    }

    @Test fun hex() {
        assertEquals("#0F766E", toHex(BrandSwatches.TEAL))
        assertEquals(BrandSwatches.TEAL, parseHex("0f766e"))
        assertEquals(BrandSwatches.TEAL, parseHex(" #0F766E "))
        assertNull(parseHex("#0F766"))
        assertNull(parseHex("#GG766E"))
    }

    private fun abs(x: Int) = if (x < 0) -x else x
}
