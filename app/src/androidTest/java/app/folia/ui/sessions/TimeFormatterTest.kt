package app.folia.ui.sessions

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalTime
import java.util.Locale

/**
 * Shown times follow the device's 12/24-hour setting, like the time picker, whatever the UI
 * language. Needs the real Android ICU data, hence an instrumented test.
 */
@RunWith(AndroidJUnit4::class)
class TimeFormatterTest {

    private val evening = LocalTime.of(20, 41)

    private fun format(locale: Locale, is24Hour: Boolean): String =
        // ICU puts a (narrow) no-break space before the day period; compare with plain spaces.
        timeFormatter(locale, is24Hour).format(evening).replace(Regex("[\\s\\u00A0\\u202F]+"), " ")

    @Test
    fun twentyFourHour_inBothLanguages() {
        assertEquals("20:41", format(Locale.ENGLISH, is24Hour = true))
        assertEquals("20:41", format(Locale("es"), is24Hour = true))
    }

    @Test
    fun twelveHour_inBothLanguages() {
        assertEquals("8:41 PM", format(Locale.ENGLISH, is24Hour = false))
        val es = format(Locale("es"), is24Hour = false)
        assertFalse("12-hour Spanish time must not show 20: $es", es.contains("20"))
        assertEquals("8:41 p. m.", es)
    }
}
